package com.azeyn.player.ui.live

import com.azeyn.player.ui.tr
import com.azeyn.player.data.displayLogo
import androidx.compose.foundation.layout.Arrangement
import com.azeyn.player.ui.neonGlow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import com.azeyn.player.ui.neonFocus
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
import androidx.compose.foundation.verticalScroll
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
import com.azeyn.player.data.EpgProgram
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
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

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
    /** Set when the player opens, so focus returns afterwards. */
    var returnFocus = false

    /** Player of the small preview; the full-screen view uses the same one. */
    var player by mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null)
        private set
    var previewChannel by mutableStateOf<LiveChannel?>(null)
    /** Channel the remote is on in the list: its programme is shown on the right. */
    var focusedChannel by mutableStateOf<LiveChannel?>(null)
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
    var playlists by remember { mutableStateOf<List<PlaylistConfig>>(emptyList()) }
    var playlistsLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        playlists = runCatching { repository.all() }.getOrDefault(emptyList())
            .filter { it.kind != "JELLYFIN" && it.kind != "EMBY" && it.kind != "PLEX" }
        playlistsLoaded = true
        if (playlists.none { it.id == state.playlistId }) state.playlistId = playlists.firstOrNull()?.id
        state.playlistId?.let { if (it !in state.expanded) state.expanded.add(it) }
    }

    val source = playlists.firstOrNull { it.id == state.playlistId } ?: playlists.firstOrNull()
    if (source == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (playlistsLoaded) Text(tr("Füge zuerst in den Einstellungen eine Playlist hinzu."), color = Az.Muted)
            else CircularProgressIndicator(color = Az.Cyan)
        }
        return
    }

    val catalog = remember(source.id) { com.azeyn.player.data.Catalogs.live(context, source) }
    // Groups of every playlist, loaded together so switching between them is instant.
    var groupsByPlaylist by remember { mutableStateOf<Map<String, List<LiveGroup>>>(emptyMap()) }
    val groups = groupsByPlaylist[source.id] ?: emptyList()
    var channels by remember(source.id) { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(playlists) {
        loading = true
        error = null
        val loaded = LinkedHashMap<String, List<LiveGroup>>()
        val failures = ArrayList<String>()
        playlists.map { p ->
            p to async { runCatching { com.azeyn.player.data.Catalogs.live(context, p).groups() } }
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
        channels = runCatching {
            if (q.length >= 2) catalog.channels(null).filter { searchKey(it.name).contains(q) }
            else catalog.channels(state.groupId)
        }.getOrDefault(emptyList())
    }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = Az.Cyan)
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
    val channelListState = rememberLazyListState()
    val groupListState = rememberLazyListState()
    // Rows of the group column: with several playlists each one gets a header
    // that folds its groups in and out.
    val multi = playlists.size > 1
    val entries = remember(groupsByPlaylist, multi, state.expanded.toList()) {
        playlists.flatMap { p ->
            val header = if (multi) listOf(GroupEntry(p, null, header = true)) else emptyList()
            val open = !multi || p.id in state.expanded
            header + if (open) (listOf<LiveGroup?>(null) + (groupsByPlaylist[p.id] ?: emptyList())).map { GroupEntry(p, it) } else emptyList()
        }
    }

    fun focusFirstChannel() {
        if (channels.isEmpty()) return
        scope.launch { channelListState.focusItem(0, firstChannelFocus) }
    }

    fun focusSelectedGroup() {
        val target = entries.indexOfFirst { !it.header && it.playlist.id == source.id && it.group?.id == state.groupId }.coerceAtLeast(0)
        scope.launch { groupListState.focusItem(target, selectedGroupFocus) }
    }

    // From the side menu, focus enters at the remembered group (first time: "Alle Sender").
    val entry = LocalContentEntry.current
    DisposableEffect(entry, entries) {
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
                onChannelChange = { state.previewChannel = it },
                onClose = { openFullscreen(null) }
            )
        }
    }

    // Glass design on an upright phone: groups in a pop-up above the channel list.
    // Measured page size (reliable on every phone): upright → groups in a pop-up.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val portrait = Az.glassDesign && maxHeight > maxWidth
    guideCellWidth = if (portrait) 150.dp else 190.dp
    Row(Modifier.fillMaxSize()) {
        if (!portrait) LazyColumn(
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
            itemsIndexed(entries) { _, row ->
                if (row.header) {
                    val open = row.playlist.id in state.expanded
                    FocusRow(onClick = {
                        if (open) state.expanded.remove(row.playlist.id) else state.expanded.add(row.playlist.id)
                    }) {
                        Text(if (open) "▾" else "▸", color = Az.Cyan, modifier = Modifier.width(18.dp))
                        Text(row.playlist.name.uppercase(), color = Az.Cyan, fontSize = 12.sp, letterSpacing = 1.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    return@itemsIndexed
                }
                val group = row.group
                val id = group?.id
                val isSelected = row.playlist.id == source.id && id == state.groupId && !searching
                FocusRow(
                    onClick = { state.playlistId = row.playlist.id; state.groupId = id; state.query = "" },
                    modifier = (if (isSelected) Modifier.focusRequester(selectedGroupFocus) else Modifier)
                        .padding(start = if (multi) 10.dp else 0.dp),
                    selected = isSelected,
                    onFocused = { if (!searching) { state.playlistId = row.playlist.id; state.groupId = id } }
                ) {
                    Text(
                        group?.name ?: tr("Alle Sender"),
                        color = if (isSelected) Az.Cyan else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        // Back from the guide (or search) steps to the groups; from there the menu takes over.
        var channelsFocused by remember { mutableStateOf(false) }
        androidx.activity.compose.BackHandler(enabled = channelsFocused) { focusSelectedGroup() }

        fun playLive(index: Int) {
            val channel = channels.getOrNull(index) ?: return
            // Locked groups need the parental PIN first.
            com.azeyn.player.data.PinPrompt.ask(
                com.azeyn.player.data.ParentalControl.channelReason(source.id, channel.groupId)
            ) {
                state.previewChannel = channel
                runCatching { com.azeyn.player.data.RecentChannels.add(context.applicationContext, source.id, channel) }
                openFull(channels, index)
            }
        }

        fun playCatchup(channel: LiveChannel, program: EpgProgram) {
            // Catch-up plays like a recording (pause, seek) and is not kept in "Weiterschauen".
            scope.launch {
                val url = catalog.catchupUrl(channel, program) ?: return@launch
                com.azeyn.player.data.AppLog.i("Catchup", "${channel.name} · ${program.title}")
                com.azeyn.player.data.PinPrompt.ask(
                    com.azeyn.player.data.ParentalControl.channelReason(source.id, channel.groupId)
                ) {
                    openFullscreen {
                        com.azeyn.player.ui.player.VodPlayerScreen(
                            queue = listOf(
                                com.azeyn.player.ui.player.PlayerEntry(
                                    title = program.title,
                                    subtitle = channel.name + " · " + java.text.SimpleDateFormat("EE dd.MM. HH:mm", java.util.Locale.getDefault())
                                        .format(java.util.Date(program.startMs)),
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

        // What the remote is on: channel and (optionally) one programme, shown above the guide.
        var focusedInfo by remember { mutableStateOf<Pair<LiveChannel, EpgProgram?>?>(null) }
        val nowMs by produceState(System.currentTimeMillis()) {
            while (true) { kotlinx.coroutines.delay(30_000); value = System.currentTimeMillis() }
        }

        Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 6.dp, vertical = 8.dp)
            .onFocusChanged { channelsFocused = it.hasFocus }) {
            if (portrait) {
                val options = playlists.flatMap { p -> (listOf<LiveGroup?>(null) + (groupsByPlaylist[p.id] ?: emptyList())).map { GroupEntry(p, it) } }
                val current = options.firstOrNull { it.playlist.id == source.id && it.group?.id == state.groupId } ?: options.firstOrNull()
                if (current != null) com.azeyn.player.ui.settings.SelectSetting(
                    "Gruppe", options, current,
                    { (if (multi) it.playlist.name + " · " else "") + (it.group?.name ?: tr("Alle Sender")) }
                ) { state.playlistId = it.playlist.id; state.groupId = it.group?.id; state.query = "" }
                Spacer(Modifier.height(6.dp))
            }
            SectionSearchField(
                query = state.query,
                onQueryChange = { state.query = it },
                placeholder = tr("Sender suchen")
            )
            Spacer(Modifier.height(6.dp))
            GuideInfo(focusedInfo, nowMs)
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                // Timeline: from the last half hour, 3 hours wide (2 hours on small screens).
                val stripWidth = maxWidth - GUIDE_CELL - 4.dp
                val windowMinutes = if (stripWidth < 420.dp) 120 else 180
                val windowStart = nowMs - nowMs % (30 * 60_000L)
                val windowEnd = windowStart + windowMinutes * 60_000L
                val dpPerMin = stripWidth.value / windowMinutes
                Column(Modifier.fillMaxSize()) {
                    TimeHeader(windowStart, windowMinutes, dpPerMin)
                    Box(Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = channelListState,
                            modifier = Modifier.fillMaxSize().stopAtBottom(),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            if (channels.isEmpty()) {
                                item {
                                    Text(
                                        if (searching) tr("Keine Sender gefunden.") else tr("Keine Sender in dieser Gruppe."),
                                        color = Az.Muted, modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                            itemsIndexed(channels, key = { _, c -> c.key }) { index, channel ->
                                val isPlaying = channel.key == state.previewChannel?.key
                                GuideRow(
                                    channel = channel,
                                    number = index + 1,
                                    catalog = catalog,
                                    playing = isPlaying,
                                    windowStart = windowStart,
                                    windowEnd = windowEnd,
                                    nowMs = nowMs,
                                    dpPerMin = dpPerMin,
                                    cellModifier = (if (index == 0) Modifier.focusRequester(firstChannelFocus) else Modifier)
                                        .then(if (isPlaying) Modifier.focusRequester(previewFocus) else Modifier),
                                    onLeft = { if (!searching) focusSelectedGroup() },
                                    onFocusChannel = { state.focusedChannel = channel; focusedInfo = channel to null },
                                    onFocusProgram = { p -> focusedInfo = channel to p },
                                    onPlay = { playLive(index) },
                                    onProgram = { p ->
                                        val now = System.currentTimeMillis()
                                        when {
                                            p.startMs <= now && now < p.endMs -> playLive(index)
                                            p.startMs > now -> {
                                                val set = com.azeyn.player.data.Reminders.toggle(
                                                    com.azeyn.player.data.Reminder(source.id, channel.key, channel.name, p.title, p.startMs)
                                                )
                                                android.widget.Toast.makeText(
                                                    context, if (set) "Erinnerung gesetzt: ${p.title}" else tr("Erinnerung entfernt"),
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            channel.archiveDays > 0 -> playCatchup(channel, p)
                                            else -> android.widget.Toast.makeText(
                                                context, tr("Für diesen Sender gibt es keine Aufzeichnungen."), android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                )
                            }
                        }
                        // Accent line at the current time across all rows.
                        val nowX = GUIDE_CELL + 4.dp + ((nowMs - windowStart) / 60_000f * dpPerMin).dp
                        Box(Modifier.offset(x = nowX).width(2.dp).fillMaxHeight().background(Az.Cyan.copy(alpha = 0.8f)))
                    }
                }
            }
        }
    }
    }
}

/** Width of the channel column; narrower on an upright phone so some programme guide stays visible. */
private var guideCellWidth = 190.dp
private val GUIDE_CELL get() = guideCellWidth
private val GUIDE_ROW = 56.dp

/** Above the guide: the programme (or channel) the remote is on, with what OK does. */
@Composable
private fun GuideInfo(info: Pair<LiveChannel, EpgProgram?>?, nowMs: Long) {
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
    // Fixed height (so the guide does not jump), with room for two lines of description.
    Column(Modifier.fillMaxWidth().height(88.dp).padding(horizontal = 4.dp, vertical = 2.dp)) {
        val (channel, program) = info ?: return@Column
        if (program == null) {
            Text(channel.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                tr("OK: Live ansehen") + if (channel.archiveDays > 0) " · Catch-up ${channel.archiveDays} Tag(e)" else "",
                color = Az.Muted, fontSize = 12.sp
            )
            return@Column
        }
        val hint = when {
            program.startMs <= nowMs && nowMs < program.endMs -> "OK: Live ansehen"
            program.startMs > nowMs -> "OK: Erinnerung an/aus"
            channel.archiveDays > 0 -> "OK: Aufzeichnung ansehen"
            else -> "Vorbei"
        }
        Text(program.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            channel.name + " · " + clock.format(java.util.Date(program.startMs)) + " – " + clock.format(java.util.Date(program.endMs)) + " · " + hint,
            color = Az.Cyan, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        program.description?.let {
            Text(it, color = Az.Muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Time marks every half hour above the programme rows. */
@Composable
private fun TimeHeader(windowStart: Long, windowMinutes: Int, dpPerMin: Float) {
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
    Box(Modifier.fillMaxWidth().height(22.dp)) {
        for (m in 0 until windowMinutes step 30) {
            Text(
                clock.format(java.util.Date(windowStart + m * 60_000L)),
                color = Az.Muted, fontSize = 12.sp,
                modifier = Modifier.offset(x = GUIDE_CELL + 4.dp + (m * dpPerMin).dp)
            )
        }
    }
}

/**
 * One channel of the guide: number, logo and name, then its programmes as
 * blocks on the timeline. OK on the channel plays it live; Left goes back to
 * the groups.
 */
@Composable
private fun GuideRow(
    channel: LiveChannel,
    number: Int,
    catalog: LiveCatalog,
    playing: Boolean,
    windowStart: Long,
    windowEnd: Long,
    nowMs: Long,
    dpPerMin: Float,
    cellModifier: Modifier,
    onLeft: () -> Unit,
    onFocusChannel: () -> Unit,
    onFocusProgram: (EpgProgram) -> Unit,
    onPlay: () -> Unit,
    onProgram: (EpgProgram) -> Unit
) {
    // Reloads when the extra guide (Germany/Turkey) has new data.
    val info by produceState<NowNext?>(initialValue = null, channel.key, com.azeyn.player.data.ExtraEpg.version) {
        // Fast scrolling passes rows by without loading anything.
        kotlinx.coroutines.delay(250)
        value = if (catalog.hasEpg) catalog.nowNext(channel) else null
    }
    // Past programmes (catch-up) only once the row is used.
    var wantArchive by remember(channel.key) { mutableStateOf(false) }
    val past by produceState<List<EpgProgram>>(initialValue = emptyList(), channel.key, wantArchive) {
        if (wantArchive && channel.archiveDays > 0) value = catalog.archive(channel).filter { it.endMs > windowStart }
    }
    Row(Modifier.fillMaxWidth().height(GUIDE_ROW), verticalAlignment = Alignment.CenterVertically) {
        var cellFocused by remember { mutableStateOf(false) }
        Row(
            cellModifier.width(GUIDE_CELL).fillMaxHeight()
                .neonFocus(cellFocused, playing)
                .onFocusChanged {
                    cellFocused = it.isFocused
                    if (it.isFocused) { onFocusChannel(); wantArchive = true }
                }
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) { onLeft(); true } else false
                }
                .clickable(onClick = onPlay)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("$number", color = Az.Muted, fontSize = 12.sp, modifier = Modifier.width(28.dp))
            NetImage(channel.displayLogo, Modifier.size(34.dp))
            Spacer(Modifier.width(8.dp))
            Text(channel.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp, modifier = Modifier.weight(1f))
        }
        Box(Modifier.weight(1f).fillMaxHeight().padding(start = 4.dp)) {
            val programs = (past + listOfNotNull(info?.now, info?.next) + (info?.later ?: emptyList()))
                .filter { it.endMs > windowStart && it.startMs < windowEnd }
                .distinctBy { it.startMs }
                .sortedBy { it.startMs }
            if (programs.isEmpty()) {
                Box(
                    Modifier.fillMaxSize().background(Az.Elevated.copy(alpha = 0.45f), androidx.compose.foundation.shape.RoundedCornerShape(3.dp))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) { Text(tr("Keine Infos"), color = Az.Muted, fontSize = 12.sp) }
            }
            programs.forEach { p ->
                val start = maxOf(p.startMs, windowStart)
                val end = minOf(p.endMs, windowEnd)
                val x = ((start - windowStart) / 60_000f * dpPerMin).dp
                val w = (((end - start) / 60_000f * dpPerMin) - 3f).coerceAtLeast(6f).dp
                ProgramBlock(
                    program = p,
                    nowMs = nowMs,
                    reminded = com.azeyn.player.data.Reminders.items.any {
                        it.playlistId == catalog.playlist.id && it.channelKey == channel.key && it.startMs == p.startMs
                    },
                    modifier = Modifier.offset(x = x).width(w).fillMaxHeight(),
                    onFocus = { onFocusProgram(p); wantArchive = true },
                    onClick = { onProgram(p) }
                )
            }
        }
    }
}

/** A programme on the timeline: running ones tinted with the accent, past ones dimmed. */
@Composable
private fun ProgramBlock(program: EpgProgram, nowMs: Long, reminded: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val running = program.startMs <= nowMs && nowMs < program.endMs
    val past = program.endMs <= nowMs
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
    Box(
        modifier
            .then(
                if (focused) Modifier.neonFocus(true)
                else Modifier.background(
                    when {
                        running -> Az.AccentSoft.copy(alpha = 0.16f)
                        past -> Color.White.copy(alpha = 0.04f)
                        else -> Az.Elevated.copy(alpha = 0.7f)
                    },
                    androidx.compose.foundation.shape.RoundedCornerShape(3.dp)
                )
            )
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Column {
            Text(
                (if (reminded) "🔔 " else "") + program.title,
                color = if (past) Color.White.copy(alpha = 0.55f) else Color.White,
                fontSize = 13.sp, fontWeight = if (running) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(clock.format(java.util.Date(program.startMs)), color = Az.Muted, fontSize = 11.sp, maxLines = 1)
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
        Text(tr("Keine Programminfo"), color = Az.Muted, fontSize = 12.sp, maxLines = 1)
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
