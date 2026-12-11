package com.avio.player.ui.live

import com.avio.player.ui.tr
import com.avio.player.data.displayLogo
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.avio.player.data.FavoriteItem
import com.avio.player.data.FavoritesRepository
import com.avio.player.data.LiveCatalog
import com.avio.player.data.LiveChannel
import com.avio.player.data.LiveGroup
import com.avio.player.data.NowNext
import com.avio.player.data.RecentChannels
import com.avio.player.ui.Az
import com.avio.player.ui.FocusRow
import com.avio.player.ui.focusItem
import com.avio.player.ui.NetImage
import com.avio.player.ui.overlayPanel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private class AudioOption(val label: String, val group: Tracks.Group, val trackIndex: Int, val selected: Boolean)

private val ResizeLabels = listOf("Original", "Zoom", "Strecken")

/**
 * Live TV player that behaves like a set-top box.
 *
 * Remote: up/down zaps, OK shows the info bar, left/right reaches the buttons at
 * the top right (audio track, aspect ratio, favorite). Back opens the channel
 * list; left inside the list opens the groups and moving over a group shows its
 * channels at once. Back with the list open leaves the player.
 * Touch: tap for the info bar, swipe up/down to zap.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun LivePlayerScreen(
    catalog: LiveCatalog,
    groups: List<LiveGroup>,
    initialChannels: List<LiveChannel>,
    initialIndex: Int,
    initialGroupId: String?,
    /** Player of the Live TV preview: keeps running when this screen closes. */
    sharedPlayer: androidx.media3.exoplayer.ExoPlayer? = null,
    onChannelChange: (LiveChannel) -> Unit = {},
    /** Started from Home (sport, recent channels): Back closes right away instead of opening the list. */
    backCloses: Boolean = false,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = remember { sharedPlayer ?: com.avio.player.playback.PlayerFactory.create(context, live = true) }
    val favorites = remember { FavoritesRepository(context.applicationContext) }
    var statsOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    com.avio.player.playback.AutoFrameRate(player, live = true)
    com.avio.player.playback.StopInBackground(player, live = true)
    val resizeModes = remember {
        listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            AspectRatioFrameLayout.RESIZE_MODE_FILL
        )
    }

    // What is playing.
    var channels by remember { mutableStateOf(initialChannels) }
    var index by remember { mutableIntStateOf(initialIndex.coerceIn(0, (initialChannels.size - 1).coerceAtLeast(0))) }
    var playGroupId by remember { mutableStateOf(initialGroupId) }
    var videoSize by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var resizeIndex by remember { mutableIntStateOf(0) }
    var audioOptions by remember { mutableStateOf<List<AudioOption>>(emptyList()) }
    var nowNext by remember { mutableStateOf<NowNext?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    // Live streams sometimes send a broken block (e.g. 4K Dolby audio);
    // instead of giving up, the channel is restarted a few times.
    var retries by remember { mutableIntStateOf(0) }
    var retryTick by remember { mutableIntStateOf(0) }
    var favoriteKeys by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Overlays.
    var infoVisible by remember { mutableStateOf(true) }
    var infoTick by remember { mutableIntStateOf(0) }
    var buttonFocused by remember { mutableStateOf(false) }
    var buttonFocusTick by remember { mutableIntStateOf(0) }
    var audioOpen by remember { mutableStateOf(false) }
    var listOpen by remember { mutableStateOf(false) }
    var groupsOpen by remember { mutableStateOf(false) }
    var focusInGroups by remember { mutableStateOf(false) }
    var listGroupId by remember { mutableStateOf(initialGroupId) }
    var listChannels by remember { mutableStateOf(initialChannels) }

    val rootFocus = remember { FocusRequester() }
    val firstButtonFocus = remember { FocusRequester() }
    val listTargetFocus = remember { FocusRequester() }
    val firstChannelFocus = remember { FocusRequester() }
    val groupTargetFocus = remember { FocusRequester() }
    val audioTargetFocus = remember { FocusRequester() }
    val channelListState = rememberLazyListState()
    val groupListState = rememberLazyListState()

    val current = channels.getOrNull(index)
    val allGroups = remember(groups) { listOf<LiveGroup?>(null) + groups }

    fun showInfo() {
        infoVisible = true
        infoTick++
    }
    if (sleepOpen) com.avio.player.ui.player.SleepTimerDialog { sleepOpen = false; showInfo() }

    // Number keys of the remote: type the channel number (position in the list), jumps after a short pause.
    var numberInput by remember { mutableStateOf("") }
    var numberMissing by remember { mutableStateOf<String?>(null) }
    fun jumpToNumber() {
        val n = numberInput.toIntOrNull()
        numberInput = ""
        if (n == null) return
        if (n in 1..channels.size) {
            index = n - 1
            showInfo()
        } else numberMissing = n.toString()
    }
    LaunchedEffect(numberInput) {
        if (numberInput.isEmpty()) return@LaunchedEffect
        delay(if (numberInput.length >= 4) 0 else 1600)
        jumpToNumber()
    }
    LaunchedEffect(numberMissing) {
        if (numberMissing == null) return@LaunchedEffect
        delay(1800)
        numberMissing = null
    }

    fun zap(delta: Int) {
        val n = channels.size
        if (n >= 2) index = ((index + delta) % n + n) % n
        showInfo()
    }

    // Channel wheel: up/down only turn it, OK switches; right shows the groups.
    var wheelOpen by remember { mutableStateOf(false) }
    var wheelGroups by remember { mutableStateOf(false) }
    var wheelChannels by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var wheelGroupId by remember { mutableStateOf<String?>(null) }
    var wheelCursor by remember { mutableIntStateOf(0) }
    var wheelGroupCursor by remember { mutableIntStateOf(0) }
    var wheelTick by remember { mutableIntStateOf(0) }
    fun wrap(i: Int, n: Int) = if (n <= 0) 0 else ((i % n) + n) % n
    fun openWheel(delta: Int) {
        if (channels.isEmpty()) return
        wheelChannels = channels
        wheelGroupId = playGroupId
        wheelGroups = false
        wheelCursor = wrap(index + delta, channels.size)
        wheelOpen = true
        wheelTick++
        showInfo()
    }
    fun wheelMove(delta: Int) {
        if (wheelGroups) wheelGroupCursor = wrap(wheelGroupCursor + delta, allGroups.size)
        else wheelCursor = wrap(wheelCursor + delta, wheelChannels.size)
        wheelTick++
        showInfo()
    }
    fun wheelShowGroups() {
        wheelGroups = true
        wheelGroupCursor = allGroups.indexOfFirst { it?.id == wheelGroupId }.coerceAtLeast(0)
        wheelTick++
    }
    fun wheelOpenGroup() {
        val id = allGroups.getOrNull(wheelGroupCursor)?.id
        if (id == wheelGroupId) {
            wheelGroups = false
            wheelTick++
            return
        }
        scope.launch {
            val loaded = runCatching { catalog.channels(id) }.getOrDefault(emptyList())
            if (loaded.isNotEmpty()) {
                wheelChannels = loaded
                wheelGroupId = id
                wheelCursor = 0
                wheelGroups = false
            }
            wheelTick++
        }
    }
    fun wheelSelect() {
        if (wheelGroups) {
            wheelOpenGroup()
            return
        }
        if (wheelChannels.getOrNull(wheelCursor) == null) return
        if (wheelChannels !== channels) {
            channels = wheelChannels
            playGroupId = wheelGroupId
        }
        index = wheelCursor
        wheelOpen = false
        showInfo()
    }
    fun wheelToggleGroups() {
        if (wheelGroups) {
            wheelGroups = false
            wheelTick++
        } else wheelShowGroups()
    }

    fun openList() {
        wheelOpen = false
        listChannels = channels
        listGroupId = playGroupId
        groupsOpen = false
        focusInGroups = false
        infoVisible = false
        listOpen = true
    }

    fun closeList() {
        listOpen = false
        groupsOpen = false
        focusInGroups = false
    }

    fun browseGroup(groupId: String?) {
        if (groupId == listGroupId) return
        listGroupId = groupId
        scope.launch {
            val loaded = runCatching { catalog.channels(groupId) }.getOrDefault(emptyList())
            if (listGroupId == groupId) listChannels = loaded
        }
    }

    fun handleKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        if (audioOpen) return false
        if (listOpen) {
            // Left from the channel list always lands on the group being shown.
            if (event.key == Key.DirectionLeft && !focusInGroups) {
                groupsOpen = true
                val target = allGroups.indexOfFirst { it?.id == listGroupId }.coerceAtLeast(0)
                scope.launch { groupListState.focusItem(target, groupTargetFocus) }
                return true
            }
            // Right from the groups always lands on the first channel.
            if (event.key == Key.DirectionRight && focusInGroups) {
                if (listGroupId == playGroupId) {
                    scope.launch { channelListState.focusItem(index, listTargetFocus) }
                } else {
                    scope.launch { channelListState.focusItem(0, firstChannelFocus) }
                }
                return true
            }
            return false
        }
        if (wheelOpen) {
            when (event.key) {
                Key.DirectionUp -> { wheelMove(-1); return true }
                Key.DirectionDown -> { wheelMove(1); return true }
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { wheelSelect(); return true }
                Key.DirectionRight -> { if (wheelGroups) wheelOpenGroup() else wheelShowGroups(); return true }
                Key.DirectionLeft -> {
                    if (wheelGroups) { wheelGroups = false; wheelTick++ } else wheelOpen = false
                    return true
                }
                else -> {}
            }
        }
        val digit = when (event.key) {
            Key.Zero, Key.NumPad0 -> '0'; Key.One, Key.NumPad1 -> '1'; Key.Two, Key.NumPad2 -> '2'
            Key.Three, Key.NumPad3 -> '3'; Key.Four, Key.NumPad4 -> '4'; Key.Five, Key.NumPad5 -> '5'
            Key.Six, Key.NumPad6 -> '6'; Key.Seven, Key.NumPad7 -> '7'; Key.Eight, Key.NumPad8 -> '8'
            Key.Nine, Key.NumPad9 -> '9'; else -> null
        }
        if (digit != null) {
            if (numberInput.length < 4 && !(numberInput.isEmpty() && digit == '0')) numberInput += digit
            numberMissing = null
            return true
        }
        if (numberInput.isNotEmpty() && (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)) {
            jumpToNumber()
            return true
        }
        when (event.key) {
            // P+/P- switch right away; the arrows only turn the channel wheel.
            Key.ChannelDown -> {
                zap(-1)
                return true
            }
            Key.ChannelUp -> {
                zap(1)
                return true
            }
            Key.DirectionUp -> {
                openWheel(-1)
                return true
            }
            Key.DirectionDown -> {
                openWheel(1)
                return true
            }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (buttonFocused) return false
                if (infoVisible) infoVisible = false else showInfo()
                return true
            }
            Key.DirectionLeft, Key.DirectionRight -> {
                if (buttonFocused) return false
                showInfo()
                buttonFocusTick++
                return true
            }
            else -> return false
        }
    }

    // ---- player lifecycle ----
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                videoSize = if (size.width > 0 && size.height > 0) size.width to size.height else null
            }

            override fun onTracksChanged(tracks: Tracks) {
                val options = ArrayList<AudioOption>()
                tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.forEach { group ->
                    for (i in 0 until group.length) {
                        val format = group.getTrackFormat(i)
                        val parts = listOfNotNull(
                            format.label?.takeIf { it.isNotBlank() },
                            format.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase(Locale.ROOT)
                        )
                        val label = if (parts.isEmpty()) "Spur ${options.size + 1}" else parts.joinToString(" · ")
                        options.add(AudioOption(label, group, i, group.isTrackSelected(i)))
                    }
                }
                audioOptions = options
            }

            override fun onPlayerError(error: PlaybackException) {
                com.avio.player.data.AppLog.e("LivePlayer", "${error.errorCodeName} · ${channels.getOrNull(index)?.name} · ${channels.getOrNull(index)?.streamUrl} · Versuch ${retries + 1}", error)
                if (com.avio.player.playback.PlayerFactory.recoverFromAudioError(context, player, error)) return
                // .ts not readable: try the HLS variant of the same channel once instead of repeating.
                val playing = player.currentMediaItem?.localConfiguration?.uri?.toString()
                val alt = playing?.let { com.avio.player.playback.PlayerFactory.alternativeLiveUrl(it) }
                if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED && alt != null) {
                    com.avio.player.data.AppLog.i("LivePlayer", "Versuche HLS statt TS · ${channels.getOrNull(index)?.name}")
                    player.setMediaItem(com.avio.player.playback.PlayerFactory.liveItem(alt))
                    player.prepare()
                    player.playWhenReady = true
                    return
                }
                if (retries < 3) {
                    retries++
                    retryTick++
                } else {
                    errorText = tr("Dieser Sender lässt sich gerade nicht abspielen.")
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            if (sharedPlayer == null) player.release()
        }
    }

    LaunchedEffect(retryTick) {
        if (retryTick == 0) return@LaunchedEffect
        delay(800)
        player.prepare()
        player.playWhenReady = true
    }
    LaunchedEffect(current?.streamUrl) {
        val channel = current ?: return@LaunchedEffect
        // Zapping into a locked group asks for the parental PIN; without it the player closes.
        com.avio.player.data.ParentalControl.channelReason(catalog.playlist.id, channel.groupId)?.let { reason ->
            player.pause()
            if (!com.avio.player.data.PinPrompt.askSuspend(reason)) { onClose(); return@LaunchedEffect }
        }
        errorText = null
        retries = 0
        nowNext = null
        onChannelChange(channel)
        val playingUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
        val alreadyPlaying = playingUri == channel.streamUrl ||
            (playingUri != null && playingUri == com.avio.player.playback.PlayerFactory.alternativeLiveUrl(channel.streamUrl))
        if (alreadyPlaying) {
            // Coming from the preview: same channel keeps running; lift the
            // preview resolution cap, then only reattach when tunneling needs it.
            videoSize = player.videoSize.takeIf { it.width > 0 && it.height > 0 }?.let { it.width to it.height }
            player.playWhenReady = true
            if (sharedPlayer != null) {
                com.avio.player.playback.PlayerFactory.applyViewport(context, player, preview = false)
                delay(150)
                com.avio.player.playback.PlayerFactory.reattach(player)
            }
        } else {
            videoSize = null
            player.setMediaItem(com.avio.player.playback.PlayerFactory.liveItem(channel.streamUrl))
            player.prepare()
            player.playWhenReady = true
        }
        runCatching { RecentChannels.add(context.applicationContext, catalog.playlist.id, channel) }
        nowNext = catalog.nowNext(channel)
    }

    LaunchedEffect(Unit) {
        favoriteKeys = runCatching { favorites.all().map { it.key }.toSet() }.getOrDefault(emptySet())
        runCatching { rootFocus.requestFocus() }
    }

    // Info bar hides itself after a few seconds.
    LaunchedEffect(infoTick, infoVisible, audioOpen) {
        if (infoVisible && !audioOpen) {
            delay(6000)
            infoVisible = false
        }
    }
    // Whenever no overlay holds focus, the video itself must have it so keys keep working.
    LaunchedEffect(infoVisible, listOpen, audioOpen) {
        if (!infoVisible && !listOpen && !audioOpen) runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(buttonFocusTick) {
        if (buttonFocusTick > 0) {
            withFrameNanos { }
            runCatching { firstButtonFocus.requestFocus() }
        }
    }
    LaunchedEffect(listOpen) {
        if (listOpen) {
            runCatching { channelListState.scrollToItem((index - 3).coerceAtLeast(0)) }
            withFrameNanos { }
            runCatching { listTargetFocus.requestFocus() }
        }
    }
    LaunchedEffect(groupsOpen) {
        if (groupsOpen) {
            val selected = allGroups.indexOfFirst { it?.id == listGroupId }.coerceAtLeast(0)
            runCatching { groupListState.scrollToItem((selected - 3).coerceAtLeast(0)) }
            withFrameNanos { }
            runCatching { groupTargetFocus.requestFocus() }
        }
    }
    LaunchedEffect(audioOpen) {
        if (audioOpen) {
            withFrameNanos { }
            runCatching { audioTargetFocus.requestFocus() }
        }
    }

    LaunchedEffect(wheelTick, wheelOpen) {
        if (wheelOpen) {
            delay(8000)
            wheelOpen = false
        }
    }

    BackHandler {
        when {
            audioOpen -> audioOpen = false
            wheelOpen && wheelGroups -> { wheelGroups = false; wheelTick++ }
            wheelOpen -> wheelOpen = false
            // Opened from the Live TV overview: Back returns there (the channel keeps playing).
            sharedPlayer != null && listOpen -> closeList()
            sharedPlayer != null -> onClose()
            backCloses && listOpen -> closeList()
            backCloses -> onClose()
            listOpen -> onClose()
            else -> openList()
        }
    }

    var dragTotal by remember { mutableStateOf(0f) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { handleKey(it) }
            .focusRequester(rootFocus)
            .focusable()
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    when {
                        listOpen -> closeList()
                        wheelOpen -> { wheelOpen = false; infoVisible = false }
                        // One tap shows the info bar and the channel wheel.
                        else -> openWheel(0)
                    }
                })
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onVerticalDrag = { _, amount -> dragTotal += amount },
                    onDragEnd = {
                        if (!listOpen) {
                            val step = when {
                                dragTotal < -120f -> 1
                                dragTotal > 120f -> -1
                                else -> 0
                            }
                            if (step != 0) { if (wheelOpen) wheelMove(step) else openWheel(step) }
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                // Swipe right: groups; swipe left: back to the channels.
                var dragX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragX = 0f },
                    onHorizontalDrag = { _, amount -> dragX += amount },
                    onDragEnd = {
                        if (wheelOpen && !listOpen) {
                            if (dragX > 120f) { if (wheelGroups) wheelOpenGroup() else wheelShowGroups() }
                            if (dragX < -120f && wheelGroups) { wheelGroups = false; wheelTick++ }
                        }
                    }
                )
            }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    useController = false
                    this.player = player
                    keepScreenOn = true
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                }
            },
            update = { view -> view.resizeMode = resizeModes[resizeIndex] },
            onRelease = { it.player = null }
        )

        // Stream info (Info button): refreshed every second while shown.
        if (statsOpen) {
            var lines by remember { mutableStateOf(com.avio.player.playback.PlaybackDiagnostics.lines(player)) }
            LaunchedEffect(Unit) {
                while (true) { lines = com.avio.player.playback.PlaybackDiagnostics.lines(player); delay(1000) }
            }
            Column(
                Modifier.align(Alignment.TopEnd).padding(24.dp)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(tr("STREAM-INFO"), color = Az.Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
                lines.forEach { Text(it, color = Color.White, fontSize = 12.sp) }
            }
        }

        // Channel number being typed, with the channel it leads to.
        if (wheelOpen && !listOpen && !com.avio.player.playback.PlaybackLifecycle.inPip) {
            fun channelEntry(i: Int): WheelEntry? = wheelChannels.getOrNull(i)?.let { WheelEntry("${i + 1}", it.name, it.displayLogo) }
            fun groupEntry(i: Int): WheelEntry? =
                if (i !in allGroups.indices) null else WheelEntry(null, allGroups[i]?.name ?: tr("Alle Sender"), null)
            val n = if (wheelGroups) allGroups.size else wheelChannels.size
            val entry: (Int) -> WheelEntry? = if (wheelGroups) ::groupEntry else ::channelEntry
            val cursor = if (wheelGroups) wheelGroupCursor else wheelCursor
            ChannelWheel(
                header = if (wheelGroups) tr("Gruppen")
                    else allGroups.firstOrNull { it?.id == wheelGroupId }?.name ?: tr("Alle Sender"),
                prev = if (n >= 2) entry(wrap(cursor - 1, n)) else null,
                current = entry(cursor),
                next = if (n >= 3) entry(wrap(cursor + 1, n)) else null,
                groupsMode = wheelGroups,
                onUp = { wheelMove(-1) },
                onDown = { wheelMove(1) },
                onSelect = { wheelSelect() },
                onToggleGroups = { wheelToggleGroups() },
                modifier = Modifier.align(Alignment.CenterEnd)
                    .padding(com.avio.player.ui.ScreenFit.insets())
                    .padding(end = 24.dp, bottom = 110.dp)
            )
        }

        if (numberInput.isNotEmpty() || numberMissing != null) {
            val typed = numberInput.toIntOrNull()
            val target = typed?.let { channels.getOrNull(it - 1) }
            Column(
                Modifier.align(Alignment.TopEnd).padding(28.dp)
                    .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(numberMissing ?: numberInput, color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                val sub = when {
                    numberMissing != null -> tr("Kein Sender mit dieser Nummer")
                    target != null -> target.name
                    else -> null
                }
                if (sub != null) Text(sub, color = Az.Cyan, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(260.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }

        val message = errorText
        if (message != null) {
            Text(
                message,
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            )
        }

        if (infoVisible && !listOpen && current != null && !com.avio.player.playback.PlaybackLifecycle.inPip) {
            val favoriteKey = FavoritesRepository.key(catalog.playlist.id, current.key)
            val isFavorite = favoriteKey in favoriteKeys
            InfoBar(
                channel = current,
                number = index + 1,
                nowNext = nowNext,
                hasEpg = catalog.hasEpg,
                quality = videoSize?.let(::qualityLabel),
                modifier = Modifier.align(Alignment.BottomCenter).padding(com.avio.player.ui.ScreenFit.insets())
            ) {
                // Same icons as the movie player; left/right reaches them.
                Row(
                    Modifier.onFocusChanged { buttonFocused = it.hasFocus },
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.focusRequester(firstButtonFocus)) {
                        com.avio.player.ui.player.CircleIcon(com.avio.player.ui.player.PlayerIcons.Episodes) { openList() }
                    }
                    com.avio.player.ui.player.CircleIcon(com.avio.player.ui.player.PlayerIcons.Audio) { audioOpen = true }
                    com.avio.player.ui.player.CircleIcon(com.avio.player.ui.player.PlayerIcons.Info) { statsOpen = !statsOpen; showInfo() }
                    com.avio.player.ui.player.CircleIcon(
                        com.avio.player.ui.player.PlayerIcons.Timer,
                        tint = if (com.avio.player.playback.SleepTimer.endsAt > 0L) Az.Cyan else Color.White
                    ) {
                        sleepOpen = true
                    }
                    com.avio.player.ui.player.CircleIcon(com.avio.player.ui.player.PlayerIcons.Aspect) {
                        resizeIndex = (resizeIndex + 1) % resizeModes.size
                        showInfo()
                    }
                    com.avio.player.ui.player.CircleIcon(
                        if (isFavorite) com.avio.player.ui.player.PlayerIcons.Star else com.avio.player.ui.player.PlayerIcons.StarOutline,
                        tint = if (isFavorite) Az.Cyan else Color.White
                    ) {
                        val item = FavoriteItem(favoriteKey, catalog.playlist.id, current.name, "Live TV", current.streamUrl)
                        scope.launch {
                            runCatching { favorites.setFavorite(item, !isFavorite) }.onSuccess {
                                favoriteKeys = if (isFavorite) favoriteKeys - favoriteKey else favoriteKeys + favoriteKey
                            }
                        }
                        showInfo()
                    }
                }
            }
        }

        if (audioOpen) {
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(340.dp)
                    .fillMaxHeight()
                    .overlayPanel()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(tr("Tonspur"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(8.dp))
                if (audioOptions.isEmpty()) {
                    FocusRow(onClick = { audioOpen = false }, modifier = Modifier.focusRequester(audioTargetFocus)) {
                        Text(tr("Keine weiteren Tonspuren"), color = Az.Muted)
                    }
                }
                val target = audioOptions.indexOfFirst { it.selected }.coerceAtLeast(0)
                audioOptions.forEachIndexed { i, option ->
                    FocusRow(
                        onClick = {
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                .setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, option.trackIndex))
                                .build()
                            audioOpen = false
                            showInfo()
                        },
                        modifier = if (i == target) Modifier.focusRequester(audioTargetFocus) else Modifier,
                        selected = option.selected
                    ) {
                        Text(tr(option.label), color = Color.White, modifier = Modifier.weight(1f))
                        if (option.selected) Text("✓", color = Az.Cyan)
                    }
                }
            }
        }

        if (listOpen) BoxWithConstraints(Modifier.fillMaxSize()) {
            val listFocusIndex = if (listGroupId == playGroupId) index else 0
            // 50 % black panels side by side; widths and edge margin from Settings → Darstellung.
            val fit = com.avio.player.ui.ScreenFit
            val groupWidth = maxWidth * fit.groupFraction
            val channelWidth = maxWidth * fit.channelFraction
            Row(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .padding(com.avio.player.ui.ScreenFit.insets())
            ) {
                if (groupsOpen) {
                    LazyColumn(
                        state = groupListState,
                        modifier = Modifier.width(groupWidth).fillMaxHeight()
                            .overlayPanel().padding(6.dp)
                            .onFocusChanged { focusInGroups = it.hasFocus },
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(allGroups) { _, group ->
                            val id = group?.id
                            val isSelected = id == listGroupId
                            FocusRow(
                                onClick = { browseGroup(id) },
                                modifier = if (isSelected) Modifier.focusRequester(groupTargetFocus) else Modifier,
                                selected = isSelected,
                                onFocused = { browseGroup(id) }
                            ) {
                                Text(group?.name ?: tr("Alle Sender"), color = Color.White, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Column(
                    Modifier
                        .width(channelWidth).fillMaxHeight()
                        .overlayPanel().padding(6.dp)
                ) {
                    Text(
                        allGroups.firstOrNull { it?.id == listGroupId }?.name ?: tr("Alle Sender"),
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                    if (!groupsOpen) {
                        Text(tr("◀ Gruppen"), color = Az.Muted, fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp).clickable { groupsOpen = true })
                    }
                    Spacer(Modifier.height(4.dp))
                    LazyColumn(
                        state = channelListState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(listChannels) { i, channel ->
                            val playing = listGroupId == playGroupId && i == index
                            FocusRow(
                                onClick = {
                                    channels = listChannels
                                    index = i
                                    playGroupId = listGroupId
                                    closeList()
                                    showInfo()
                                },
                                modifier = Modifier
                                    .then(if (i == listFocusIndex) Modifier.focusRequester(listTargetFocus) else Modifier)
                                    .then(if (i == 0) Modifier.focusRequester(firstChannelFocus) else Modifier),
                                selected = playing
                            ) {
                                Text("${i + 1}", color = Az.Muted, fontSize = 12.sp, modifier = Modifier.width(30.dp))
                                NetImage(channel.displayLogo, Modifier.size(28.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(channel.name, color = Color.White, fontSize = 14.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (playing) Text("▶", color = Az.Cyan)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun qualityLabel(size: Pair<Int, Int>): String {
    val (width, height) = size
    val tier = when {
        height >= 2160 -> "4K"
        height >= 1080 -> "FHD"
        height >= 720 -> "HD"
        else -> "SD"
    }
    return "$tier · $width×$height"
}

private fun clock(timeMs: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timeMs))

@Composable
private fun TopAction(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Text(tr(label),
        color = Color.White,
        fontSize = 12.sp,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) Az.Violet else Color.White.copy(alpha = 0.12f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

/** Slim info bar: logo, number, name, quality, now with progress, the next programme, clock and actions. */
@Composable
private fun InfoBar(
    channel: LiveChannel,
    number: Int,
    nowNext: NowNext?,
    hasEpg: Boolean,
    quality: String?,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {}
) {
    // Expressive: the info bar floats as a rounded card above the picture.
    Column(modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0xFF0B1220).copy(alpha = 0.78f), RoundedCornerShape(com.avio.player.ui.Expressive.Card))
                .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(58.dp).background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp)).padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                NetImage(channel.displayLogo, Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$number", color = Az.Cyan, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(10.dp))
                    Text(channel.name, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (quality != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(quality, color = Az.Cyan, fontSize = 9.sp,
                            modifier = Modifier.background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(50))
                                .padding(horizontal = 7.dp, vertical = 1.dp))
                    }
                }
                val now = nowNext?.now
                val next = nowNext?.next
                when {
                    !hasEpg || (now == null && next == null) ->
                        Text(tr("Keine Programminfo"), color = Az.Muted, fontSize = 13.sp)
                    else -> {
                        if (now != null) {
                            val total = (now.endMs - now.startMs).coerceAtLeast(1L)
                            val fraction = ((System.currentTimeMillis() - now.startMs).toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${clock(now.startMs)} – ${clock(now.endMs)}", color = Az.Cyan, fontSize = 12.sp,
                                    modifier = Modifier.width(98.dp))
                                Text(now.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(10.dp))
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier.width(120.dp).height(3.dp),
                                    color = Az.Cyan,
                                    trackColor = Color.White.copy(alpha = 0.18f)
                                )
                            }
                        }
                        if (next != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(clock(next.startMs), color = Az.Muted, fontSize = 12.sp, modifier = Modifier.width(98.dp))
                                Text(next.title, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(clock(System.currentTimeMillis()), color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp)
                Row(
                    Modifier.background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(50)).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) { actions() }
            }
        }
    }
}
