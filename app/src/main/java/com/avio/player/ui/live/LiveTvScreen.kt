package com.avio.player.ui.live

import com.avio.player.ui.enterOnChange
import com.avio.player.ui.accentGlass
import com.avio.player.ui.glassSurface
import com.avio.player.ui.tr
import com.avio.player.data.displayLogo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import com.avio.player.R
import com.avio.player.data.EpgProgram
import com.avio.player.data.FavoriteItem
import com.avio.player.data.FavoritesRepository
import com.avio.player.data.LiveCatalog
import com.avio.player.data.LiveChannel
import com.avio.player.data.LiveGroup
import com.avio.player.data.NowNext
import com.avio.player.data.PlaylistConfig
import com.avio.player.data.PlaylistRepository
import com.avio.player.ui.Az
import com.avio.player.ui.AzCategoryItem
import com.avio.player.ui.AzChannelRow
import com.avio.player.ui.AzRadii
import com.avio.player.ui.AzSpace
import com.avio.player.ui.FocusRow
import com.avio.player.ui.LocalContentEntry
import com.avio.player.ui.NetImage
import com.avio.player.ui.SectionSearchField
import com.avio.player.ui.focusItem
import com.avio.player.ui.player.PlayerEntry
import com.avio.player.ui.player.VodPlayerScreen
import com.avio.player.ui.searchKey
import com.avio.player.ui.stopAtBottom
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val LIVE_PREFS = "live_tv"

/** One row of the group column: a playlist header or a group (null = all channels). */
private data class GroupEntry(val playlist: PlaylistConfig, val group: LiveGroup?, val header: Boolean = false)

/** Survives leaving the screen for the full-screen player, so group and search stay. */
class LiveTvState {
    /** Playlist whose group is selected (several playlists are shown one below the other). */
    var playlistId by mutableStateOf<String?>(null)
    /** Playlists whose groups are folded out (only matters with more than one playlist). */
    val expanded = androidx.compose.runtime.mutableStateListOf<String>()
    var groupId by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    /** Set when the player closes or the tab is left, so focus returns once. */
    var returnFocus by mutableStateOf(false)
    /** First key after a restore aborts the pending focus request. */
    var cancelFocusRestore = false

    /** Channel to start full screen when the tab opens (from "Zuletzt geschaute Sender" on Home): playlist id and channel. */
    var pendingPlay by mutableStateOf<Pair<String, LiveChannel>?>(null)

    /** Player of the small preview; the full-screen view uses the same one. */
    var player by mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null)
        private set
    var previewChannel by mutableStateOf<LiveChannel?>(null)
    /** Group the running channel was zapped in (fullscreen), null: unknown. */
    var previewGroupId: String? = null
    /** Channel the remote is on in the list: its programme is shown on the right. */
    var focusedChannel by mutableStateOf<LiveChannel?>(null)
    /** The full-screen player just closed: the preview has to pick the picture up again. */
    var needsReattach by mutableStateOf(false)
    /** Stream address in use (the HLS variant after a .ts read error). */
    private var playingUrl: String? = null

    /** Starts [channel] in the preview window. Explicit action only — never on mere focus. */
    fun play(context: android.content.Context, playlistId: String, channel: LiveChannel) {
        val p = player ?: com.avio.player.playback.PlayerFactory.create(context, live = true, preview = true).also { created ->
            created.addListener(object : androidx.media3.common.Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    com.avio.player.data.AppLog.e("LivePreview", "${error.errorCodeName} · ${previewChannel?.name}", error)
                    if (com.avio.player.playback.PlayerFactory.recoverFromAudioError(context, created, error)) return
                    val alt = playingUrl?.let { com.avio.player.playback.PlayerFactory.alternativeLiveUrl(it) }
                    if (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED && alt != null) {
                        com.avio.player.data.AppLog.i("LivePreview", "Versuche HLS statt TS · ${previewChannel?.name}")
                        playingUrl = alt
                        created.setMediaItem(com.avio.player.playback.PlayerFactory.liveItem(alt))
                        created.prepare()
                        created.playWhenReady = true
                    }
                }
            })
            player = created
        }
        playingUrl = channel.streamUrl
        p.setMediaItem(com.avio.player.playback.PlayerFactory.liveItem(channel.streamUrl))
        p.prepare()
        p.playWhenReady = true
        previewChannel = channel
        runCatching { com.avio.player.data.RecentChannels.add(context.applicationContext, playlistId, channel) }
    }

    fun stopPreview() {
        player?.playWhenReady = false
        player?.stop()
        previewChannel = null
        playingUrl = null
    }

    /** Stops the channel when Live TV is left. */
    fun release() {
        player?.release()
        player = null
        previewChannel = null
    }
}

/**
 * Live TV: three columns — categories | channel list | preview + info.
 * Focus alone never starts playback. First OK on a channel starts the small
 * preview; a second OK on the same channel opens the full-screen player.
 */
@Composable
fun LiveTvScreen(
    repository: PlaylistRepository,
    state: LiveTvState,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    // Preview playback has no full-screen lifecycle of its own. Leaving the app
    // (Home on a TV, or a phone that cannot open picture-in-picture) stops it.
    state.player?.let { com.avio.player.playback.StopInBackground(it, live = true, foreground = false) }
    var playlists by remember { mutableStateOf<List<PlaylistConfig>>(emptyList()) }
    var playlistsLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        playlists = runCatching { repository.all() }.getOrDefault(emptyList())
            .filter { it.kind != "JELLYFIN" && it.kind != "EMBY" && it.kind != "PLEX" }
        playlistsLoaded = true
        if (playlists.none { it.id == state.playlistId }) {
            // Last playlist chosen in Live TV, else the first one.
            val saved = context.getSharedPreferences(LIVE_PREFS, android.content.Context.MODE_PRIVATE).getString("playlist", null)
            state.playlistId = (playlists.firstOrNull { it.id == saved } ?: playlists.firstOrNull())?.id
        }
        state.playlistId?.let { if (it !in state.expanded) state.expanded.add(it) }
    }

    val source = playlists.firstOrNull { it.id == state.playlistId } ?: playlists.firstOrNull()
    if (source == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (playlistsLoaded) Text(tr("Füge zuerst in den Einstellungen eine Playlist hinzu."), color = Az.Muted)
            else com.avio.player.ui.ExpressiveLoading(color = Az.Accent)
        }
        return
    }

    val catalog = remember(source.id) { com.avio.player.data.Catalogs.live(context, source) }
    var groupsByPlaylist by remember { mutableStateOf<Map<String, List<LiveGroup>>>(emptyMap()) }
    val groups = groupsByPlaylist[source.id] ?: emptyList()
    var channels by remember(source.id) { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val favoritesRepo = remember(context) { FavoritesRepository(context.applicationContext) }
    var favoriteKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(Unit) {
        favoriteKeys = runCatching { favoritesRepo.all().map { it.key }.toSet() }.getOrDefault(emptySet())
    }

    LaunchedEffect(playlists) {
        loading = true
        error = null
        val loaded = LinkedHashMap<String, List<LiveGroup>>()
        val failures = ArrayList<String>()
        playlists.map { p ->
            p to async { runCatching { com.avio.player.data.Catalogs.live(context, p).groups() } }
        }.forEach { (p, job) ->
            job.await().onSuccess { loaded[p.id] = it }.onFailure {
                loaded[p.id] = emptyList(); failures += "${p.name}: ${it.message ?: "nicht ladbar"}"
            }
        }
        groupsByPlaylist = loaded
        if (failures.size == playlists.size) error = failures.joinToString("\n")
        loading = false
    }
    val searching = searchKey(state.query).length >= 2
    LaunchedEffect(source.id, state.groupId, state.query, loading, groupsByPlaylist) {
        if (loading || error != null) return@LaunchedEffect
        val q = searchKey(state.query)
        val groupId = state.groupId
        val loaded = try {
            if (q.length >= 2) catalog.channels(null).filter { searchKey(it.name).contains(q) }
            else catalog.channels(groupId)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
        if (!isActive) return@LaunchedEffect
        // A cancelled load must not wipe a list that already arrived.
        if (loaded.isEmpty() && groupId == null && channels.isNotEmpty() && q.length < 2) return@LaunchedEffect
        channels = loaded
    }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                com.avio.player.ui.ExpressiveLoading(color = Az.Accent)
                Text(tr("Sender werden geladen …"), color = Az.Muted)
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
    val playingFocus = remember { FocusRequester() }
    var surfaceEpoch by remember { mutableIntStateOf(0) }
    val channelListState = rememberLazyListState()
    val groupListState = rememberLazyListState()
    val multi = playlists.size > 1
    // Phone in portrait: one column (group picker on top of the channels), no preview pane.
    val phone = remember { com.avio.player.ui.isPhone(context) }
    var groupPicker by remember { mutableStateOf(false) }
    var playlistPicker by remember { mutableStateOf(false) }
    var menuChannel by remember { mutableStateOf<LiveChannel?>(null) }
    // Only the groups of the chosen playlist; the playlist itself is picked above them.
    val entries = remember(groupsByPlaylist, source.id) {
        (listOf<LiveGroup?>(null) + (groupsByPlaylist[source.id] ?: emptyList())).map { GroupEntry(source, it) }
    }
    fun choosePlaylist(p: PlaylistConfig) {
        if (p.id == source.id) return
        state.playlistId = p.id; state.groupId = null; state.query = ""
        context.getSharedPreferences(LIVE_PREFS, android.content.Context.MODE_PRIVATE).edit().putString("playlist", p.id).apply()
    }

    fun focusFirstChannel() {
        if (channels.isEmpty()) return
        // The running (or last chosen) channel is in this group: go straight to it.
        val key = state.previewChannel?.key ?: state.focusedChannel?.key
        val index = LiveTvFocus.channelIndex(channels.map { it.key }, key)
        if (index >= 0) scope.launch { channelListState.focusItem(index, playingFocus) }
        else scope.launch { channelListState.focusItem(0, firstChannelFocus) }
    }

    fun focusSelectedGroup() {
        val entryIndex = entries.indexOfFirst { !it.header && it.playlist.id == source.id && it.group?.id == state.groupId }
        if (entryIndex < 0) return
        // LazyColumn item 0 is the "Kategorien" heading, so groups start at 1.
        scope.launch { groupListState.focusItem(entryIndex + 1, selectedGroupFocus) }
    }

    val entry = LocalContentEntry.current
    DisposableEffect(entry, entries) {
        entry.focus = { focusSelectedGroup() }
        onDispose { entry.focus = null }
    }
    // Leaving the Live TV tab (not the fullscreen overlay) should restore this row next time.
    DisposableEffect(Unit) {
        onDispose {
            if (state.previewChannel != null || state.focusedChannel != null) state.returnFocus = true
        }
    }
    // One shot after the player closes or Live TV is opened again. Cleared before
    // the wait, and aborted by the first key, so it cannot pull focus back or
    // block the nav and the category column.
    LaunchedEffect(surfaceEpoch) {
        if (surfaceEpoch == 0) return@LaunchedEffect
        // Two frames: the fullscreen PlayerView must have detached and cleared
        // its surface before the preview takes the picture back.
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        state.needsReattach = true
    }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { state.returnFocus }.collect { restore ->
            if (!restore) return@collect
            state.returnFocus = false
            state.cancelFocusRestore = false
            // Let the fullscreen overlay go first; while it is up it blocks focus.
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            val last = state.previewChannel ?: state.focusedChannel
            val key = last?.key
            // Live TV may just have been rebuilt: give the list of the current group time to load
            // before deciding the channel is not in it.
            var index = if (key == null) -1 else kotlinx.coroutines.withTimeoutOrNull(2500) {
                androidx.compose.runtime.snapshotFlow { LiveTvFocus.channelIndex(channels.map { it.key }, key) }
                    .first { it >= 0 }
            } ?: -1
            // Zapped into another group in fullscreen: open that group (the one picked in the player,
            // which may be a smart group), then wait for its list.
            val zappedGroup = state.previewGroupId
            if (index < 0 && last != null && searchKey(state.query).length < 2 && zappedGroup != null && zappedGroup != state.groupId) {
                state.groupId = zappedGroup
                index = kotlinx.coroutines.withTimeoutOrNull(4000) {
                    androidx.compose.runtime.snapshotFlow { LiveTvFocus.channelIndex(channels.map { it.key }, key) }
                        .first { it >= 0 }
                } ?: -1
            }
            if (index < 0 || state.cancelFocusRestore) return@collect
            state.focusedChannel = channels[index]
            channelListState.scrollToItem(index)
            repeat(30) {
                if (state.cancelFocusRestore) return@collect
                androidx.compose.runtime.withFrameNanos { }
                val laidOut = channelListState.layoutInfo.visibleItemsInfo.any { it.index == index }
                if (laidOut) {
                    runCatching { playingFocus.requestFocus() }
                    return@collect
                }
            }
        }
    }

    fun openFull(list: List<LiveChannel>, index: Int) {
        val groupId = if (searching) null else state.groupId
        // Same player as the preview when the channel already streams there —
        // avoids a second decoder and an unnecessary surface recreate.
        val channel = list.getOrNull(index)
        if (channel != null) state.focusedChannel = channel
        val share = state.player?.takeIf { state.previewChannel?.key == channel?.key }
        openFullscreen {
            LivePlayerScreen(
                catalog = catalog,
                groups = groups,
                initialChannels = list,
                initialIndex = index,
                initialGroupId = groupId,
                sharedPlayer = share,
                onChannelChange = { ch, group -> state.previewChannel = ch; state.previewGroupId = group },
                onClose = {
                    // Back to the small pane: tighten the resolution cap again.
                    share?.let {
                        com.avio.player.playback.PlayerFactory.applyViewport(context, it, preview = true)
                        it.playWhenReady = true
                        if (it.playbackState == androidx.media3.common.Player.STATE_IDLE && it.currentMediaItem != null) {
                            it.prepare()
                        }
                    }
                    // The fullscreen PlayerView clears the surface as it leaves.
                    // Rebind one frame later, after that detach has run.
                    surfaceEpoch++
                    state.returnFocus = true
                    openFullscreen(null)
                }
            )
        }
    }

    fun playLive(index: Int) {
        val channel = channels.getOrNull(index) ?: return
        com.avio.player.data.PinPrompt.ask(
            com.avio.player.data.ParentalControl.channelReason(source.id, channel.groupId)
        ) {
            runCatching { com.avio.player.data.RecentChannels.add(context.applicationContext, source.id, channel) }
            openFull(channels, index)
        }
    }

    // Opened from Home: go into the channel's group, then play it full screen. Back then
    // behaves as in Live TV (list, that group, focus on the running channel).
    LaunchedEffect(state.pendingPlay, source.id) {
        val (pid, wanted) = state.pendingPlay ?: return@LaunchedEffect
        if (pid != source.id) return@LaunchedEffect
        state.query = ""
        state.groupId = wanted.groupId
        val index = kotlinx.coroutines.withTimeoutOrNull(6000) {
            androidx.compose.runtime.snapshotFlow {
                val i = channels.indexOfFirst { it.key == wanted.key }
                if (i >= 0 && (wanted.groupId == null || channels.first().groupId == wanted.groupId)) i else -1
            }.first { it >= 0 }
        }
        // Cleared only now: clearing it first would restart (cancel) this effect.
        state.pendingPlay = null
        if (index == null) return@LaunchedEffect
        state.focusedChannel = channels[index]
        playLive(index)
    }

    /** First OK → preview pane; second OK on the same channel → fullscreen. */
    fun onChannelOk(index: Int) {
        val channel = channels.getOrNull(index) ?: return
        if (phone || state.previewChannel?.key == channel.key) {
            playLive(index)
            return
        }
        com.avio.player.data.PinPrompt.ask(
            com.avio.player.data.ParentalControl.channelReason(source.id, channel.groupId)
        ) {
            state.play(context, source.id, channel)
        }
    }

    fun toggleFavorite(channel: LiveChannel) {
        val key = FavoritesRepository.key(source.id, channel.key)
        val item = FavoriteItem(key, source.id, channel.name, "Live TV", channel.streamUrl)
        val on = key !in favoriteKeys
        scope.launch {
            runCatching { favoritesRepo.setFavorite(item, on) }.onSuccess {
                favoriteKeys = if (on) favoriteKeys + key else favoriteKeys - key
            }
        }
    }

    fun playCatchup(channel: LiveChannel, program: EpgProgram) {
        scope.launch {
            val url = catalog.catchupUrl(channel, program) ?: return@launch
            com.avio.player.data.AppLog.i("Catchup", "${channel.name} · ${program.title}")
            com.avio.player.data.PinPrompt.ask(
                com.avio.player.data.ParentalControl.channelReason(source.id, channel.groupId)
            ) {
                openFullscreen {
                    VodPlayerScreen(
                        queue = listOf(
                            PlayerEntry(
                                title = program.title,
                                subtitle = channel.name + " · " + SimpleDateFormat("EE dd.MM. HH:mm", Locale.getDefault())
                                    .format(Date(program.startMs)),
                                streamUrl = url,
                                favoriteKey = "catchup:" + channel.key,
                                meta = channel.name,
                                keepHistory = false
                            )
                        ),
                        startIndex = 0,
                        playlistId = source.id,
                        onClose = { openFullscreen(null) }
                    )
                }
            }
        }
    }

    val infoChannel = state.focusedChannel ?: state.previewChannel ?: channels.firstOrNull()
    val nowNext by produceState<NowNext?>(null, infoChannel?.key, catalog) {
        value = null
        val ch = infoChannel ?: return@produceState
        kotlinx.coroutines.delay(200)
        value = if (catalog.hasEpg) catalog.nowNext(ch) else null
    }
    val catchupPrograms by produceState<List<EpgProgram>>(emptyList(), infoChannel?.key, catalog) {
        value = emptyList()
        val ch = infoChannel ?: return@produceState
        if (ch.archiveDays <= 0) return@produceState
        kotlinx.coroutines.delay(250)
        value = runCatching { catalog.archive(ch).takeLast(12).asReversed() }.getOrDefault(emptyList())
    }

    menuChannel?.let { ch ->
        val groupName = groups.firstOrNull { it.id == state.groupId }?.name
        ChannelMenu(
            channel = ch,
            playlistId = source.id,
            favorite = FavoritesRepository.key(source.id, ch.key) in favoriteKeys,
            groupName = groupName,
            onFavorite = { toggleFavorite(ch) },
            onGroupFavorites = { on ->
                val list = channels
                scope.launch {
                    var keys = favoriteKeys
                    list.forEach { c ->
                        val key = FavoritesRepository.key(source.id, c.key)
                        if ((key in keys) == on) return@forEach
                        runCatching { favoritesRepo.setFavorite(FavoriteItem(key, source.id, c.name, "Live TV", c.streamUrl), on) }
                            .onSuccess { keys = if (on) keys + key else keys - key }
                    }
                    favoriteKeys = keys
                }
            },
            onPlayBackup = { b ->
                state.player?.playWhenReady = false
                openFullscreen {
                    LivePlayerScreen(
                        catalog = com.avio.player.data.Catalogs.live(context, b.playlist),
                        groups = emptyList(),
                        initialChannels = listOf(b.channel),
                        initialIndex = 0,
                        initialGroupId = null,
                        backCloses = true,
                        onClose = { openFullscreen(null); state.player?.playWhenReady = true }
                    )
                }
            },
            onDismiss = { menuChannel = null }
        )
    }
    if (playlistPicker) {
        com.avio.player.ui.settings.ChoiceDialog(
            title = tr("Playlist"), options = playlists,
            selected = { it.id == source.id },
            label = { it.name },
            onDismiss = { playlistPicker = false }
        ) { choosePlaylist(it) }
    }
    if (groupPicker) {
        com.avio.player.ui.settings.ChoiceDialog(
            title = tr("Kategorien"), options = entries,
            selected = { it.playlist.id == source.id && it.group?.id == state.groupId },
            label = { e -> e.group?.name ?: tr("Alle Sender") },
            onDismiss = { groupPicker = false }
        ) { e -> state.playlistId = e.playlist.id; state.groupId = e.group?.id; state.query = "" }
    }
    Row(Modifier.fillMaxSize().padding(horizontal = if (phone) AzSpace.sm else AzSpace.md, vertical = AzSpace.sm)) {
        if (!phone) {
        // Column 1: categories
        LazyColumn(
            state = groupListState,
            modifier = Modifier
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                        focusFirstChannel(); true
                    } else false
                }
                .stopAtBottom()
                .width(220.dp)
                .fillMaxHeight()
                .glassSurface(RoundedCornerShape(AzRadii.card))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item {
                Column {
                    if (multi) {
                        com.avio.player.ui.PickerButton(tr("Playlist"), source.name) { playlistPicker = true }
                        Spacer(Modifier.height(6.dp))
                    }
                    Text(tr("Kategorien"), color = Az.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                }
            }
            itemsIndexed(entries) { _, row ->
                if (row.header) {
                    val open = row.playlist.id in state.expanded
                    FocusRow(onClick = {
                        if (open) state.expanded.remove(row.playlist.id) else state.expanded.add(row.playlist.id)
                    }) {
                        Text(if (open) "▾" else "▸", color = Az.AccentText, modifier = Modifier.width(18.dp))
                        Text(row.playlist.name.uppercase(), color = Az.AccentText, fontSize = 12.sp, letterSpacing = 1.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    return@itemsIndexed
                }
                val group = row.group
                val id = group?.id
                val isSelected = row.playlist.id == source.id && id == state.groupId && !searching
                AzCategoryItem(
                    label = group?.name ?: tr("Alle Sender"),
                    selected = isSelected,
                    modifier = (if (isSelected) Modifier.focusRequester(selectedGroupFocus) else Modifier)
                        ,
                    onFocused = { if (!searching) { state.playlistId = row.playlist.id; state.groupId = id } },
                    onClick = { state.playlistId = row.playlist.id; state.groupId = id; state.query = "" }
                )
            }
        }

        Spacer(Modifier.width(AzSpace.sm))
        }

        // Column 2: channel list
        var channelsFocused by remember { mutableStateOf(false) }
        androidx.activity.compose.BackHandler(enabled = channelsFocused) { focusSelectedGroup() }
        Column(
            Modifier
                .weight(1.15f)
                .fillMaxHeight()
                .glassSurface(RoundedCornerShape(AzRadii.card))
                .padding(12.dp)
                .onFocusChanged { channelsFocused = it.hasFocus }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) state.cancelFocusRestore = true
                    false
                }
        ) {
            if (phone) {
                val current = groupsByPlaylist[source.id]?.firstOrNull { it.id == state.groupId }?.name ?: tr("Alle Sender")
                if (multi) {
                    com.avio.player.ui.PickerButton(tr("Playlist"), source.name) { playlistPicker = true }
                    Spacer(Modifier.height(8.dp))
                }
                com.avio.player.ui.PickerButton(tr("Kategorie"), current) { groupPicker = true }
                Spacer(Modifier.height(10.dp))
            }
            SectionSearchField(query = state.query, onQueryChange = { state.query = it }, placeholder = tr("Sender suchen"))
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Sender"), color = Az.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                // Programme guide as a grid for the channels of this list.
                if (catalog.hasEpg && channels.isNotEmpty()) FocusRow(onClick = {
                    val list = channels
                    val start = list.indexOfFirst { it.key == state.previewChannel?.key }.coerceAtLeast(0)
                    openFullscreen {
                        EpgGridScreen(
                            catalog = catalog,
                            channels = list,
                            startIndex = start,
                            onPlay = { i -> openFullscreen(null); playLive(i) },
                            onCatchup = { channel, program -> playCatchup(channel, program) },
                            onClose = { openFullscreen(null) }
                        )
                    }
                }, modifier = Modifier.width(150.dp)) {
                    Text("▦  " + tr("TV-Programm"), color = Az.AccentText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            Spacer(Modifier.height(6.dp))
            LazyColumn(
                state = channelListState,
                modifier = Modifier.fillMaxSize().stopAtBottom().enterOnChange(source.id to state.groupId, durationMs = 260),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (channels.isEmpty()) {
                    item {
                        Text(
                            if (searching) tr("Keine Sender gefunden.") else tr("Keine Sender in dieser Gruppe."),
                            color = Az.Muted, modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                itemsIndexed(channels, key = { i, c -> "${c.key}#$i" }) { index, channel ->
                    val favKey = FavoritesRepository.key(source.id, channel.key)
                    val selected = channel.key == state.focusedChannel?.key || channel.key == state.previewChannel?.key
                    val restoreKey = state.previewChannel?.key ?: state.focusedChannel?.key
                    ChannelListRow(
                        channel = channel,
                        catalog = catalog,
                        favorite = favKey in favoriteKeys,
                        selected = selected,
                        modifier = when {
                            channel.key == restoreKey -> Modifier.focusRequester(playingFocus)
                            index == 0 -> Modifier.focusRequester(firstChannelFocus)
                            else -> Modifier
                        },
                        onLeft = { if (!searching) focusSelectedGroup() },
                        onFocused = { state.focusedChannel = channel },
                        onClick = { onChannelOk(index) },
                        onFavorite = { toggleFavorite(channel) },
                        onMenu = { menuChannel = channel }
                    )
                }
            }
        }

        if (!phone) {
        Spacer(Modifier.width(AzSpace.sm))

        // Column 3: preview + EPG (start via remote OK only — never on focus)
        val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
        fun formatSpan(program: EpgProgram): String =
            clock.format(Date(program.startMs)) + " – " + clock.format(Date(program.endMs))
        val upcoming = buildList {
            nowNext?.next?.let { add(it) }
            nowNext?.later?.let { addAll(it) }
        }.distinctBy { it.startMs } // provider EPG + extra EPG can list the same slot twice
        Column(
            Modifier
                .weight(0.95f)
                .fillMaxHeight()
                .glassSurface(RoundedCornerShape(AzRadii.card))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(tr("Vorschau"), color = Az.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(com.avio.player.ui.Expressive.Panel))
                    .background(Az.Secondary)
            ) {
                val preview = state.previewChannel
                val player = state.player
                if (preview != null && player != null) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                // SurfaceView keeps decoder hand-off cheap vs TextureView.
                                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                                this.player = player
                            }
                        },
                        update = { view ->
                            // Fullscreen took the surface. Bind again only after it detached,
                            // otherwise the picture stays black while the sound may continue.
                            if (state.needsReattach || view.player !== player) {
                                view.player = null
                                view.player = player
                                if (player.playbackState == androidx.media3.common.Player.STATE_IDLE &&
                                    player.currentMediaItem != null
                                ) {
                                    player.prepare()
                                    player.playWhenReady = true
                                }
                                state.needsReattach = false
                            }
                        },
                        onRelease = { it.player = null }
                    )
                } else {
                    // Idle: the RLIM wordmark in the middle of the preview pane.
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(R.drawable.rlim_logo),
                            contentDescription = "rlim",
                            contentScale = ContentScale.Fit,
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Az.Text.copy(alpha = 0.85f)),
                            modifier = Modifier.fillMaxWidth(0.4f)
                        )
                    }
                }
            }
            Text(
                infoChannel?.name ?: tr("Kein Sender gewählt"),
                color = Az.Text,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val now = nowNext?.now
                if (now != null) {
                    item(key = "now-${now.startMs}") {
                        // Expressive: tinted "now" card with a pill badge.
                        Column(
                            Modifier.fillMaxWidth()
                                .background(Az.Accent.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                tr("Jetzt"), color = androidx.compose.ui.graphics.Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.accentGlass(RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 2.dp)
                            )
                            Text(formatSpan(now), color = Az.Muted, fontSize = 12.sp)
                            Text(now.title, color = Az.AccentText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            now.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                Text(desc, color = Az.Muted, fontSize = 12.sp, maxLines = 8, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else {
                    item(key = "no-epg") {
                        Text(tr("Keine Programminfo"), color = Az.Muted, fontSize = 13.sp)
                    }
                }
                if (upcoming.isNotEmpty()) {
                    item(key = "upcoming-header") {
                        Text(tr("Als Nächstes"), color = Az.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                    itemsIndexed(upcoming, key = { i, p -> "up-${p.startMs}#$i" }) { _, program ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(formatSpan(program), color = Az.Muted, fontSize = 11.sp)
                            Text(program.title, color = Az.Text, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            program.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                Text(desc, color = Az.Muted, fontSize = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (infoChannel != null && infoChannel.archiveDays > 0) {
                    item(key = "catchup-header") {
                        Text(
                            tr("Catch-up") + " · ${infoChannel.archiveDays} " + tr("Tag(e)"),
                            color = Az.Text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    if (catchupPrograms.isEmpty()) {
                        item(key = "catchup-empty") {
                            Text(tr("Keine Aufzeichnungen geladen."), color = Az.Muted, fontSize = 12.sp)
                        }
                    } else {
                        itemsIndexed(catchupPrograms, key = { i, p -> "cu-${p.startMs}#$i" }) { _, program ->
                            FocusRow(onClick = { playCatchup(infoChannel, program) }) {
                                Column(Modifier.weight(1f)) {
                                    Text(program.title, color = Az.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(formatSpan(program), color = Az.Muted, fontSize = 11.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
            }
    }
}

@Composable
private fun ChannelListRow(
    channel: LiveChannel,
    catalog: LiveCatalog,
    favorite: Boolean,
    selected: Boolean,
    modifier: Modifier,
    onLeft: () -> Unit,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onMenu: () -> Unit = {}
) {
    val info by produceState<NowNext?>(null, channel.key) {
        kotlinx.coroutines.delay(220)
        value = if (catalog.hasEpg) catalog.nowNext(channel) else null
    }
    val now = info?.now
    val progress = now?.let {
        val total = (it.endMs - it.startMs).coerceAtLeast(1L)
        ((System.currentTimeMillis() - it.startMs).toFloat() / total).coerceIn(0f, 1f)
    }
    AzChannelRow(
        name = channel.name,
        logoUrl = channel.displayLogo,
        tint = com.avio.player.ui.Az.channelTint(channel.key),
        nowTitle = now?.title,
        progress = progress,
        favorite = favorite,
        selected = selected,
        onClick = onClick,
        onFavorite = onFavorite,
        onFocused = onFocused,
        onLongClick = onMenu,
        modifier = modifier.onPreviewKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) { onLeft(); true } else false
        }
    )
}

/** Which channel row should receive focus after the player closes. -1 = none. */
internal object LiveTvFocus {
    fun channelIndex(keys: List<String>, playingOrFocusedKey: String?): Int {
        if (playingOrFocusedKey == null) return -1
        return keys.indexOf(playingOrFocusedKey)
    }
}
