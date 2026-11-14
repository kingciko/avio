package com.azeyn.player.ui.live

import androidx.compose.foundation.layout.Arrangement
import com.azeyn.player.ui.neonGlow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.azeyn.player.data.LiveCatalog
import com.azeyn.player.data.LiveChannel
import com.azeyn.player.data.LiveGroup
import com.azeyn.player.data.NowNext
import com.azeyn.player.data.PlaylistConfig
import com.azeyn.player.data.PlaylistRepository
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.FocusRow
import com.azeyn.player.ui.glass
import com.azeyn.player.ui.NetImage
import com.azeyn.player.ui.SectionSearchField
import com.azeyn.player.ui.searchKey
import com.azeyn.player.ui.focusItem
import com.azeyn.player.ui.stopAtBottom
import com.azeyn.player.ui.LocalContentEntry
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.launch

/** Survives leaving the screen for the full-screen player, so group and search stay. */
class LiveTvState {
    var groupId by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    /** Set when the player opens, so focus returns afterwards. */
    var returnFocus = false

    /** Player of the small preview; the full-screen view uses the same one. */
    var player by mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null)
        private set
    var previewChannel by mutableStateOf<LiveChannel?>(null)
    /** The full-screen player just closed: the preview has to pick the picture up again. */
    var needsReattach = false
    /** Stream address in use (the HLS variant after a .ts read error). */
    private var playingUrl: String? = null

    /** Starts [channel] in the preview window. */
    fun play(context: android.content.Context, playlistId: String, channel: LiveChannel) {
        val p = player ?: com.azeyn.player.playback.PlayerFactory.create(context, live = true).also { created ->
            created.addListener(object : androidx.media3.common.Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    com.azeyn.player.data.AppLog.e("LivePreview", "${error.errorCodeName} · ${previewChannel?.name}", error)
                    if (com.azeyn.player.playback.PlayerFactory.recoverFromAudioError(context, created, error)) return
                    // .ts not readable: try the HLS variant of the same channel once.
                    val alt = playingUrl?.let { com.azeyn.player.playback.PlayerFactory.alternativeLiveUrl(it) }
                    if (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED && alt != null) {
                        com.azeyn.player.data.AppLog.i("LivePreview", "Versuche HLS statt TS · ${previewChannel?.name}")
                        playingUrl = alt
                        created.setMediaItem(com.azeyn.player.playback.PlayerFactory.liveItem(alt))
                        created.prepare()
                        created.playWhenReady = true
                    }
                }
            })
            player = created
        }
        playingUrl = channel.streamUrl
        p.setMediaItem(com.azeyn.player.playback.PlayerFactory.liveItem(channel.streamUrl))
        p.prepare()
        p.playWhenReady = true
        previewChannel = channel
        runCatching { com.azeyn.player.data.RecentChannels.add(context.applicationContext, playlistId, channel) }
    }

    /** Stops the channel when Live TV is left. */
    fun release() {
        player?.release()
        player = null
        previewChannel = null
    }
}

/**
 * Live TV browser: groups on the left, a search field and the channel list on
 * the right. Moving onto a group shows its channels; right from a group jumps
 * to the first channel; left from a channel returns to the selected group.
 * Typing in the search field searches all channels of the playlist.
 */
@Composable
fun LiveTvScreen(
    repository: PlaylistRepository,
    state: LiveTvState,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    var playlist by remember { mutableStateOf<PlaylistConfig?>(null) }
    var playlistsLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        playlist = runCatching { repository.all().firstOrNull() }.getOrNull()
        playlistsLoaded = true
    }

    val source = playlist
    if (source == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (playlistsLoaded) Text("Füge zuerst in den Einstellungen eine Playlist hinzu.", color = Az.Muted)
            else CircularProgressIndicator(color = Az.Cyan)
        }
        return
    }

    val catalog = remember(source.id) { com.azeyn.player.data.Catalogs.live(context, source) }
    var groups by remember(source.id) { mutableStateOf<List<LiveGroup>>(emptyList()) }
    var channels by remember(source.id) { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var loading by remember(source.id) { mutableStateOf(true) }
    var error by remember(source.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(source.id) {
        loading = true
        error = null
        try {
            groups = catalog.groups()
        } catch (e: Exception) {
            error = e.message ?: "Sender konnten nicht geladen werden."
        }
        loading = false
    }
    val searching = searchKey(state.query).length >= 2
    LaunchedEffect(source.id, state.groupId, state.query, loading) {
        if (loading || error != null) return@LaunchedEffect
        val q = searchKey(state.query)
        channels = runCatching {
            if (q.length >= 2) catalog.channels(null).filter { searchKey(it.name).contains(q) }
            else catalog.channels(state.groupId)
        }.getOrDefault(emptyList())
    }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = Az.Cyan)
                Text("Sender werden geladen …", color = Az.Muted)
            }
        }
        return
    }
    error?.let { message ->
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Text(message, color = Az.Error) }
        return
    }

    val selectedGroupFocus = remember { FocusRequester() }
    val firstChannelFocus = remember { FocusRequester() }
    val channelListState = rememberLazyListState()
    val groupListState = rememberLazyListState()
    val allGroups = remember(groups) { listOf<LiveGroup?>(null) + groups }

    fun focusFirstChannel() {
        if (channels.isEmpty()) return
        scope.launch { channelListState.focusItem(0, firstChannelFocus) }
    }

    fun focusSelectedGroup() {
        val target = allGroups.indexOfFirst { it?.id == state.groupId }.coerceAtLeast(0)
        scope.launch { groupListState.focusItem(target, selectedGroupFocus) }
    }

    // From the side menu, focus enters at the remembered group (first time: "Alle Sender").
    val entry = LocalContentEntry.current
    DisposableEffect(entry, allGroups) {
        entry.focus = { focusSelectedGroup() }
        onDispose { entry.focus = null }
    }
    val previewFocus = remember { FocusRequester() }
    LaunchedEffect(channels) {
        if (state.returnFocus && channels.isNotEmpty()) {
            state.returnFocus = false
            // Back from full screen: focus the channel that is playing.
            val playing = channels.indexOfFirst { it.key == state.previewChannel?.key }
            if (playing >= 0) channelListState.focusItem(playing, previewFocus) else focusSelectedGroup()
        }
    }

    fun openFull(list: List<LiveChannel>, index: Int) {
        val groupId = if (searching) null else state.groupId
        state.returnFocus = true
        openFullscreen {
            LivePlayerScreen(
                catalog = catalog,
                groups = groups,
                initialChannels = list,
                initialIndex = index,
                initialGroupId = groupId,
                sharedPlayer = state.player,
                onChannelChange = { state.previewChannel = it },
                onClose = { state.needsReattach = true; openFullscreen(null) }
            )
        }
    }

    Row(Modifier.fillMaxSize()) {
        LazyColumn(
            state = groupListState,
            modifier = Modifier
                // Right from any group always lands on the first channel.
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                        focusFirstChannel(); true
                    } else false
                }
                .stopAtBottom()
                .width(220.dp).fillMaxHeight().padding(top = 12.dp, bottom = 12.dp, end = 8.dp).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(allGroups) { _, group ->
                val id = group?.id
                val isSelected = id == state.groupId && !searching
                FocusRow(
                    onClick = { state.groupId = id; state.query = "" },
                    modifier = if (isSelected) Modifier.focusRequester(selectedGroupFocus) else Modifier,
                    selected = isSelected,
                    onFocused = { if (!searching) state.groupId = id }
                ) {
                    Text(
                        group?.name ?: "Alle Sender",
                        color = if (isSelected) Az.Cyan else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        // Back from the channel list (or search) steps to the groups; from there the menu takes over.
        var channelsFocused by remember { mutableStateOf(false) }
        androidx.activity.compose.BackHandler(enabled = channelsFocused) { focusSelectedGroup() }
        Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 6.dp, vertical = 8.dp)
            .onFocusChanged { channelsFocused = it.hasFocus }) {
            SectionSearchField(
                query = state.query,
                onQueryChange = { state.query = it },
                placeholder = "Sender suchen"
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                state = channelListState,
                // Left from any channel returns to the group it belongs to.
                modifier = Modifier.fillMaxSize().stopAtBottom().onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft && !searching) {
                        focusSelectedGroup(); true
                    } else false
                },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (channels.isEmpty()) {
                    item {
                        Text(
                            if (searching) "Keine Sender gefunden." else "Keine Sender in dieser Gruppe.",
                            color = Az.Muted, modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                itemsIndexed(channels, key = { _, c -> c.key }) { index, channel ->
                    val isPlaying = channel.key == state.previewChannel?.key
                    FocusRow(
                        // First OK: plays in the preview window; OK on the playing channel: full screen.
                        onClick = {
                            if (isPlaying && state.player != null) openFull(channels, index)
                            else state.play(context, source.id, channel)
                        },
                        selected = isPlaying,
                        modifier = (if (index == 0) Modifier.focusRequester(firstChannelFocus) else Modifier)
                            .then(if (isPlaying) Modifier.focusRequester(previewFocus) else Modifier)
                    ) {
                        Text("${index + 1}", color = Az.Muted, fontSize = 13.sp, modifier = Modifier.width(44.dp))
                        NetImage(channel.logoUrl, Modifier.size(46.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(channel.name, color = Color.White, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (catalog.hasEpg) NowLine(catalog, channel)
                        }
                        if (isPlaying) Text("▶", color = Az.Cyan, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        PreviewPanel(state, catalog)
    }
}

/** Top right: the running channel in a small window, its programme below. */
@Composable
private fun PreviewPanel(state: LiveTvState, catalog: LiveCatalog) {
    Column(Modifier.width(380.dp).fillMaxHeight().padding(start = 6.dp, top = 12.dp, end = 12.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .neonGlow(androidx.compose.foundation.shape.RoundedCornerShape(4.dp), false)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val player = state.player
            if (player != null) {
                androidx.compose.ui.viewinterop.AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        androidx.media3.ui.PlayerView(ctx).apply {
                            useController = false
                            isFocusable = false
                            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        }
                    },
                    update = { view -> view.player = player },
                    onRelease = { view -> view.player = null }
                )
                // Back from full screen: restart on the preview surface (black picture otherwise).
                LaunchedEffect(player) {
                    if (state.needsReattach) {
                        state.needsReattach = false
                        kotlinx.coroutines.delay(150)
                        com.azeyn.player.playback.PlayerFactory.reattach(player)
                    }
                }
            } else {
                Text("Sender mit OK starten", color = Az.Muted, fontSize = 14.sp)
            }
        }
        val channel = state.previewChannel
        if (channel != null) {
            Spacer(Modifier.height(12.dp))
            Text(channel.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("OK auf den Sender: Vollbild", color = Az.Muted, fontSize = 12.sp)
            if (catalog.hasEpg) {
                val info by produceState<NowNext?>(initialValue = null, channel.key) { value = catalog.nowNext(channel) }
                val programs = listOfNotNull(info?.now, info?.next) + (info?.later ?: emptyList())
                val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                programs.take(5).forEachIndexed { i, p ->
                    Spacer(Modifier.height(if (i == 0) 12.dp else 6.dp))
                    Row {
                        Text(clock.format(java.util.Date(p.startMs)), color = if (i == 0) Az.Cyan else Az.Muted,
                            fontSize = 13.sp, modifier = Modifier.width(52.dp))
                        Text(p.title, color = if (i == 0) Color.White else Color.White.copy(alpha = 0.75f),
                            fontSize = 14.sp, fontWeight = if (i == 0) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** "On now" title with a thin progress bar for one channel row. */
@Composable
private fun NowLine(catalog: LiveCatalog, channel: LiveChannel) {
    val info by produceState<NowNext?>(initialValue = null, channel.key) {
        // Fast scrolling passes rows by without loading anything.
        kotlinx.coroutines.delay(300)
        value = catalog.nowNext(channel)
    }
    val now = info?.now
    if (now == null) {
        Text("Keine Programminfo", color = Az.Muted, fontSize = 12.sp, maxLines = 1)
        return
    }
    val total = (now.endMs - now.startMs).coerceAtLeast(1L)
    val fraction = ((System.currentTimeMillis() - now.startMs).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    Text(now.title, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    info?.next?.let { next ->
        Text(
            java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(next.startMs)) + "  " + next.title,
            color = Az.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
    Spacer(Modifier.height(4.dp))
    LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier.fillMaxWidth().height(3.dp),
        color = Az.Cyan,
        trackColor = Az.Elevated
    )
}
