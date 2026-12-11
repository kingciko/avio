package com.avio.player.ui.player

import com.avio.player.ui.tr
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.avio.player.data.FavoriteItem
import com.avio.player.data.FavoritesRepository
import com.avio.player.data.PlaybackHistoryRepository
import com.avio.player.playback.PlaybackItem
import com.avio.player.ui.Az
import com.avio.player.ui.FocusRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One playable title. [title] is the movie or series name, [subtitle] the
 * small line under it ("S02E09 · Episode 9"), [meta] the line on the pause
 * screen ("Staffel 2 · Folge 9") and [episodeTitle] the episode name.
 */
data class PlayerEntry(
    val title: String,
    val subtitle: String?,
    val streamUrl: String,
    val favoriteKey: String,
    val meta: String? = null,
    val episodeTitle: String? = null,
    /** For intro/recap/credits timestamps from TheIntroDB. */
    val tmdbId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    /** False for catch-up: not saved in "Weiterschauen". */
    val keepHistory: Boolean = true,
    /** For the title logo on the pause screen (TMDB). */
    val year: String? = null,
    val isSeries: Boolean = false,
    val logoTmdbId: String? = null,
    /** Jellyfin/Emby/Plex: where the server says playback stopped (used when the device has nothing). */
    val startMs: Long = 0L,
    /** Jellyfin/Emby/Plex item ("KIND:id"): the position is reported back to the server. */
    val serverKey: String? = null,
    /** "Von vorne": ignore the saved position this time. */
    val fromStart: Boolean = false,
    /** Story of the movie or the episode, shown on the pause screen. */
    val plot: String? = null
)

private class TrackOption(val label: String, val group: Tracks.Group?, val trackIndex: Int, val selected: Boolean)

private enum class Sheet { AUDIO, SUBTITLES, ONLINE_SUBS, SPEED, EPISODES, INFO }

/** Marker index of the "search online" entry in the subtitle sheet. */
private const val ONLINE_SEARCH = -2

private enum class Area { NONE, PROGRESS, BUTTONS }

private val FitLabels = listOf("Original", "Zoom", "Strecken")
private val Speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
/** Indicator after a double tap; [tick] makes repeated taps restart it. */
private data class TapSeek(val forward: Boolean, val tick: Int)

private const val FORWARD_MS = 30_000L
private const val BACK_MS = 10_000L
private const val PAUSE_SCREEN_MS = 5_000L

/** Single title (movie, or an episode opened from "Weiterschauen"). */
@Composable
fun VodPlayerScreen(
    title: String,
    subtitle: String?,
    streamUrl: String,
    playlistId: String,
    favoriteKey: String,
    onClose: () -> Unit
) = VodPlayerScreen(
    queue = listOf(PlayerEntry(title, subtitle, streamUrl, favoriteKey, meta = subtitle)),
    startIndex = 0,
    playlistId = playlistId,
    onClose = onClose
)

/**
 * Player for movies and episodes.
 *
 * Hidden controls: left 10 s back, right 30 s forward, OK play/pause, up/down
 * show the controls. In the controls the progress bar (left/right seek) sits
 * above the button row (play, previous/next episode and the icons on the
 * right). Back hides the controls, a second Back closes. After five seconds
 * of pause a title screen appears; any key returns. At the end of an episode
 * the next one starts.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun VodPlayerScreen(
    queue: List<PlayerEntry>,
    startIndex: Int,
    playlistId: String,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = remember { com.avio.player.playback.PlayerFactory.create(context, live = false) }
    var sleepOpen by remember { mutableStateOf(false) }
    if (sleepOpen) SleepTimerDialog { sleepOpen = false }
    com.avio.player.playback.AutoFrameRate(player, live = false)
    com.avio.player.playback.StopInBackground(player, live = false)
    val history = remember { PlaybackHistoryRepository(context.applicationContext) }
    val favorites = remember { FavoritesRepository(context.applicationContext) }
    val resizeModes = remember {
        listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            AspectRatioFrameLayout.RESIZE_MODE_FILL
        )
    }

    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))) }
    val entry = queue[index]
    val currentUrl by rememberUpdatedState(entry.streamUrl)
    val currentServerKey by rememberUpdatedState(entry.serverKey)

    var controls by remember { mutableStateOf(true) }
    var controlsTick by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var buffered by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var hint by remember { mutableStateOf<String?>(null) }
    var hintTick by remember { mutableIntStateOf(0) }
    var resizeIndex by remember { mutableIntStateOf(0) }
    var speed by remember { mutableFloatStateOf(1f) }
    var audioOptions by remember { mutableStateOf<List<TrackOption>>(emptyList()) }
    var textOptions by remember {
        mutableStateOf(listOf(TrackOption("Aus", null, -1, true), TrackOption("🔎 Online suchen (OpenSubtitles)", null, ONLINE_SEARCH, false)))
    }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    // Subtitles loaded from OpenSubtitles for the current title.
    var onlineResults by remember(entry.streamUrl) { mutableStateOf<List<com.avio.player.data.OnlineSubtitle>?>(null) }
    var onlineStatus by remember(entry.streamUrl) { mutableStateOf<String?>(null) }
    val sideSubtitles = remember(entry.streamUrl) { mutableListOf<MediaItem.SubtitleConfiguration>() }
    val onlineAvailable = remember { com.avio.player.data.OpenSubtitlesClient.available(context) }
    var area by remember { mutableStateOf(Area.NONE) }
    var isFavorite by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var pauseScreen by remember { mutableStateOf(false) }
    // Intro skip: episodes only, during the first minutes.
    var skippedAt by remember { mutableLongStateOf(-1L) }
    var endedTick by remember { mutableIntStateOf(0) }
    var focusTarget by remember { mutableStateOf<Area?>(null) }
    var focusTick by remember { mutableIntStateOf(0) }

    val rootFocus = remember { FocusRequester() }
    val progressFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val sheetFocus = remember { FocusRequester() }

    fun showControls() {
        controls = true
        controlsTick++
    }

    fun focus(target: Area) {
        showControls()
        focusTarget = target
        focusTick++
    }

    fun flash(text: String) {
        hint = tr(text)
        hintTick++
    }

    fun togglePlay() {
        if (player.isPlaying) player.pause() else player.play()
    }

    val isEpisode = entry.episodeTitle != null
    val knownIntroEnd = remember(entry.title) { com.avio.player.data.IntroStore.introEnd(context, entry.title) }

    // Exact segments from TheIntroDB when the episode is known there.
    var segments by remember(entry.streamUrl) { mutableStateOf<com.avio.player.data.EpisodeSegments?>(null) }
    LaunchedEffect(entry.streamUrl, duration > 0L) {
        val id = entry.tmdbId ?: return@LaunchedEffect
        val s = entry.season ?: return@LaunchedEffect
        val e = entry.episode ?: return@LaunchedEffect
        if (segments != null || duration <= 0L) return@LaunchedEffect
        segments = com.avio.player.data.IntroDbClient.episode(id, s, e, duration)
        com.avio.player.data.AppLog.i("IntroDB", "tmdb $id S${s}E$e: " + (segments?.let { "intro ${it.intro.size}, recap ${it.recap.size}, credits ${it.credits.size}" } ?: "keine Daten"))
    }

    /** Label and target of the skip button right now; target -1 = next episode. */
    val skip: Pair<String, Long>? = run {
        if (!isEpisode || errorText != null) return@run null
        val seg = segments
        if (seg != null) {
            fun active(s: com.avio.player.data.Segment) =
                s.endMs != null && position >= (s.startMs ?: 0L) && position < s.endMs - 1_000L
            seg.recap.firstOrNull(::active)?.let { return@run "Rückblick überspringen" to it.endMs!! }
            seg.intro.firstOrNull(::active)?.let { return@run "Intro überspringen" to it.endMs!! }
            if (index < queue.size - 1) {
                seg.credits.firstOrNull { c -> c.startMs != null && position >= c.startMs && (c.endMs == null || position < c.endMs) }
                    ?.let { return@run "Nächste Folge" to -1L }
            }
            return@run null
        }
        // Not in TheIntroDB: the old rule (first minutes, learned per series).
        if (skippedAt >= 0 || position !in 1_000L until com.avio.player.data.IntroStore.WINDOW_MS) return@run null
        if (knownIntroEnd != null && position >= knownIntroEnd - 2_000L) return@run null
        "Intro überspringen" to (knownIntroEnd?.takeIf { it > position }
            ?: (position + com.avio.player.data.IntroStore.DEFAULT_SKIP_MS))
    }
    val canSkipIntro = skip != null

    var tapSeek by remember { mutableStateOf<TapSeek?>(null) }
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    var tapSeekTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tapSeekTick) {
        if (tapSeekTick > 0) { delay(700); tapSeek = null }
    }

    fun seekBy(deltaMs: Long) {
        val max = if (duration > 0) duration else Long.MAX_VALUE
        val target = (player.currentPosition + deltaMs).coerceIn(0L, max)
        player.seekTo(target)
        position = target
    }

    fun saveProgress(forceServer: Boolean = false) {
        val pos = player.currentPosition
        val ended = player.playbackState == Player.STATE_ENDED
        val url = entry.streamUrl
        com.avio.player.data.ServerProgress.report(context, entry.serverKey, pos, player.duration.coerceAtLeast(0L), ended, force = forceServer || !player.isPlaying)
        scope.launch {
            runCatching {
                if (ended) history.clearProgress(url)
                else if (pos > 0L) history.updateProgress(url, pos)
            }
        }
    }

    fun playIndex(target: Int) {
        if (target !in queue.indices || target == index) return
        saveProgress(forceServer = true)
        index = target
        showControls()
    }

    fun skipIntro() {
        val (label, target) = skip ?: return
        if (target < 0) {
            playIndex(index + 1)
            return
        }
        player.seekTo(target)
        position = target
        if (segments == null) skippedAt = System.currentTimeMillis()
        flash(if (label.startsWith("Rückblick")) "Rückblick übersprungen" else "Intro übersprungen")
    }

    fun handleKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        if (sheet != null) return false
        val key = event.key
        val isOk = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
        if (pauseScreen) {
            pauseScreen = false
            if (key == Key.MediaPlayPause || key == Key.MediaPlay) player.play()
            focus(Area.BUTTONS)
            return true
        }
        when (key) {
            Key.MediaFastForward -> { seekBy(FORWARD_MS); focus(Area.PROGRESS); return true }
            Key.MediaRewind -> { seekBy(-BACK_MS); focus(Area.PROGRESS); return true }
            Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.Spacebar -> {
                togglePlay(); showControls(); return true
            }
        }
        when (area) {
            Area.NONE -> when {
                key == Key.DirectionRight -> { seekBy(FORWARD_MS); focus(Area.PROGRESS) }
                key == Key.DirectionLeft -> { seekBy(-BACK_MS); focus(Area.PROGRESS) }
                isOk && canSkipIntro -> skipIntro()
                isOk -> {
                    if (event.nativeKeyEvent.repeatCount == 0) togglePlay()
                    focus(Area.BUTTONS)
                }
                key == Key.DirectionUp || key == Key.DirectionDown -> focus(Area.BUTTONS)
                else -> return false
            }
            Area.PROGRESS -> when {
                key == Key.DirectionRight -> { seekBy(FORWARD_MS); showControls() }
                key == Key.DirectionLeft -> { seekBy(-BACK_MS); showControls() }
                key == Key.DirectionDown -> focus(Area.BUTTONS)
                key == Key.DirectionUp -> showControls()
                isOk -> { if (event.nativeKeyEvent.repeatCount == 0) togglePlay(); showControls() }
                else -> return false
            }
            Area.BUTTONS -> when (key) {
                Key.DirectionUp -> focus(Area.PROGRESS)
                Key.DirectionDown -> showControls()
                else -> { showControls(); return false }
            }
        }
        return true
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) duration = player.duration.coerceAtLeast(0L)
                if (state == Player.STATE_ENDED) endedTick++
            }

            override fun onTracksChanged(tracks: Tracks) {
                audioOptions = trackOptions(tracks, C.TRACK_TYPE_AUDIO, tr("Spur"))
                val text = trackOptions(tracks, C.TRACK_TYPE_TEXT, "Untertitel")
                val noneSelected = text.none { it.selected }
                // The online search is always offered; without an API key it explains where to enter one.
                textOptions = listOf(TrackOption("Aus", null, -1, noneSelected)) + text +
                    TrackOption("🔎 Online suchen (OpenSubtitles)", null, ONLINE_SEARCH, false)
            }

            override fun onPlayerError(error: PlaybackException) {
                com.avio.player.data.AppLog.e("VodPlayer", "${error.errorCodeName} · $currentUrl", error)
                if (com.avio.player.playback.PlayerFactory.recoverFromAudioError(context, player, error)) return
                errorText = tr("Dieser Titel lässt sich gerade nicht abspielen.")
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            val pos = player.currentPosition
            val ended = player.playbackState == Player.STATE_ENDED
            val url = currentUrl
            com.avio.player.data.ServerProgress.report(context, currentServerKey, pos, player.duration.coerceAtLeast(0L), ended, force = true)
            player.release()
            // Final position is written after the screen is gone.
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    if (ended) history.clearProgress(url)
                    else if (pos > 0L) history.updateProgress(url, pos)
                }
            }
        }
    }

    LaunchedEffect(entry.streamUrl) {
        errorText = null
        position = 0L
        duration = 0L
        val resumeAt = runCatching { history.all().firstOrNull { it.url == entry.streamUrl }?.positionMs ?: 0L }
            .getOrDefault(0L).takeIf { it > 0L && !entry.fromStart } ?: (if (entry.fromStart) 0L else entry.startMs)
        if (entry.keepHistory) runCatching { history.record(PlaybackItem(entry.title, entry.streamUrl, entry.subtitle, resumeAt, playlistId)) }
        isFavorite = runCatching { favorites.all().any { it.key == entry.favoriteKey } }.getOrDefault(false)
        player.setMediaItem(MediaItem.fromUri(entry.streamUrl))
        player.prepare()
        if (resumeAt > 0L) {
            player.seekTo(resumeAt)
            flash("Weiter bei ${formatTime(resumeAt)}")
        }
        player.playWhenReady = true
        focus(Area.BUTTONS)
    }

    // A correction right after skipping (seeking within 30 s) teaches the
    // real end of this series' intro for the next episodes.
    LaunchedEffect(skippedAt) {
        if (skippedAt < 0) return@LaunchedEffect
        val after = player.currentPosition
        delay(30_000)
        val now = player.currentPosition
        if (kotlin.math.abs(now - after - 30_000L) > 5_000L) {
            com.avio.player.data.IntroStore.remember(context, entry.title, now - 30_000L)
        }
    }
    LaunchedEffect(entry.streamUrl) { skippedAt = -1L }

    LaunchedEffect(entry.streamUrl, duration > 0L) {
        if (duration > 0L) com.avio.player.data.DurationStore.put(context, entry.streamUrl, duration)
    }

    // End of a title: next episode, or stay with the controls open.
    LaunchedEffect(endedTick) {
        if (endedTick == 0) return@LaunchedEffect
        val url = entry.streamUrl
        runCatching { history.clearProgress(url) }
        com.avio.player.data.ServerProgress.report(context, entry.serverKey, player.currentPosition, player.duration.coerceAtLeast(0L), finished = true, force = true)
        if (index < queue.size - 1) index++ else focus(Area.BUTTONS)
    }

    // Position ticker and periodic save.
    LaunchedEffect(Unit) {
        var sinceSave = 0
        while (true) {
            delay(500)
            position = player.currentPosition.coerceAtLeast(0L)
            buffered = player.bufferedPosition.coerceAtLeast(0L)
            if (player.duration > 0) duration = player.duration
            now = System.currentTimeMillis()
            sinceSave++
            if (sinceSave >= 10) {
                sinceSave = 0
                saveProgress()
            }
        }
    }
    LaunchedEffect(controlsTick, controls, sheet, playing) {
        if (controls && sheet == null && playing && !com.avio.player.playback.PlaybackLifecycle.inPip) {
            delay(5000)
            controls = false
        }
    }
    // Paused for a while: show the title screen.
    LaunchedEffect(playing, buffering, sheet, errorText, controlsTick) {
        pauseScreen = false
        if (!playing && !buffering && sheet == null && errorText == null) {
            delay(PAUSE_SCREEN_MS)
            pauseScreen = true
            controls = false
        }
    }
    LaunchedEffect(controls, sheet, pauseScreen) {
        if ((!controls || pauseScreen) && sheet == null) {
            area = Area.NONE
            runCatching { rootFocus.requestFocus() }
        }
    }
    LaunchedEffect(hintTick) {
        if (hint != null) {
            delay(1500)
            hint = null
        }
    }
    LaunchedEffect(focusTick) {
        val target = focusTarget ?: return@LaunchedEffect
        withFrameNanos { }
        runCatching {
            when (target) {
                Area.PROGRESS -> progressFocus.requestFocus()
                Area.BUTTONS -> playFocus.requestFocus()
                Area.NONE -> rootFocus.requestFocus()
            }
        }
    }
    // Results replace the "searching" line: keep the focus in the list.
    LaunchedEffect(onlineResults, onlineStatus) {
        if (sheet == Sheet.ONLINE_SUBS) {
            withFrameNanos { }
            runCatching { sheetFocus.requestFocus() }
        }
    }
    LaunchedEffect(sheet) {
        if (sheet != null) {
            withFrameNanos { }
            runCatching { sheetFocus.requestFocus() }
        } else if (focusTick > 0) {
            focus(Area.BUTTONS)
        }
    }

    BackHandler {
        when {
            sheet != null -> sheet = null
            pauseScreen -> { pauseScreen = false; focus(Area.BUTTONS) }
            controls -> controls = false
            else -> {
                saveProgress()
                onClose()
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { handleKey(it) }
            .focusRequester(rootFocus)
            .focusable()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        when {
                            pauseScreen -> { pauseScreen = false; showControls() }
                            controls -> controls = false
                            else -> showControls()
                        }
                    },
                    // Double tap: left third 10 s back, right third 30 s forward
                    // (respecting RTL), middle play/pause.
                    onDoubleTap = { offset ->
                        val third = size.width / 3f
                        val rtl = isRtl
                        val leftSide = offset.x < third
                        val rightSide = offset.x > size.width - third
                        val forward = if (rtl) leftSide else rightSide
                        val back = if (rtl) rightSide else leftSide
                        pauseScreen = false
                        when {
                            forward -> { seekBy(FORWARD_MS); tapSeek = TapSeek(true, tapSeekTick + 1) }
                            back -> { seekBy(-BACK_MS); tapSeek = TapSeek(false, tapSeekTick + 1) }
                            else -> { if (player.isPlaying) player.pause() else player.play(); showControls() }
                        }
                        if (forward || back) tapSeekTick++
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

        tapSeek?.let { seek ->
            Box(
                Modifier
                    .align(if (seek.forward) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 48.dp)
                    .size(120.dp)
                    .background(Color.Black.copy(alpha = 0.45f), androidx.compose.foundation.shape.CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (seek.forward) "» +${FORWARD_MS / 1000} s" else "« −${BACK_MS / 1000} s",
                    color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (buffering && errorText == null) {
            com.avio.player.ui.ExpressiveLoading(color = Az.Cyan, modifier = Modifier.align(Alignment.Center))
        }
        errorText?.let { message ->
            Text(
                message, color = Color.White,
                modifier = Modifier.align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            )
        }

        AnimatedVisibility(pauseScreen, enter = fadeIn(tween(900)), exit = fadeOut(tween(300))) {
            PauseScreen(entry)
        }

        if (controls && !pauseScreen && !com.avio.player.playback.PlaybackLifecycle.inPip) {
            // Top: back, title, clock.
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)))
                    .padding(start = 28.dp, end = 32.dp, top = 22.dp, bottom = 40.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(PlayerIcons.Back, null, tint = Color.White,
                    modifier = Modifier.padding(top = 6.dp).size(30.dp)
                        .clickable { saveProgress(); onClose() })
                Spacer(Modifier.width(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    entry.subtitle?.let {
                        Text(it, color = Color.White.copy(alpha = 0.92f), fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(clock(now), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 30.dp))
            }

            // Bottom: times, progress bar, buttons.
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.9f))))
                    .padding(start = 28.dp, end = 32.dp, top = 60.dp, bottom = 20.dp)
            ) {
                val remaining = (duration - position).coerceAtLeast(0L)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Text(
                        if (duration > 0) "-${formatTime(remaining)} / ${formatTime(duration)}" else formatTime(position),
                        color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.weight(1f))
                    if (duration > 0) {
                        val endsAt = now + (remaining / speed.coerceAtLeast(0.25f)).toLong()
                        Text("Endet um ${clock(endsAt)}", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                ProgressBar(
                    position = position,
                    buffered = buffered,
                    duration = duration,
                    focused = area == Area.PROGRESS,
                    modifier = Modifier
                        .focusRequester(progressFocus)
                        .onFocusChanged { if (it.isFocused) area = Area.PROGRESS }
                        .focusable(),
                    onSeek = { fraction ->
                        if (duration > 0) player.seekTo((duration * fraction).toLong())
                        showControls()
                    }
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) area = Area.BUTTONS },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PlayButton(playing, Modifier.focusRequester(playFocus)) { togglePlay(); showControls() }
                    if (queue.size > 1) {
                        CircleIcon(PlayerIcons.Previous, enabled = index > 0) { playIndex(index - 1) }
                        CircleIcon(PlayerIcons.Next, enabled = index < queue.size - 1) { playIndex(index + 1) }
                    }
                    if (canSkipIntro) {
                        SkipIntroButton(skip?.first ?: "Intro überspringen") { skipIntro(); showControls() }
                    }
                    Spacer(Modifier.weight(1f))
                    if (queue.size > 1) CircleIcon(PlayerIcons.Episodes) { sheet = Sheet.EPISODES }
                    CircleIcon(PlayerIcons.Audio) { sheet = Sheet.AUDIO }
                    CircleIcon(PlayerIcons.Subtitles) { sheet = Sheet.SUBTITLES }
                    CircleIcon(PlayerIcons.Speed) { sheet = Sheet.SPEED }
                    CircleIcon(PlayerIcons.Aspect) {
                        resizeIndex = (resizeIndex + 1) % resizeModes.size
                        flash(FitLabels[resizeIndex])
                        showControls()
                    }
                    CircleIcon(if (isFavorite) PlayerIcons.Star else PlayerIcons.StarOutline,
                        tint = if (isFavorite) Az.Cyan else Color.White) {
                        val next = !isFavorite
                        val current = entry
                        scope.launch {
                            runCatching {
                                favorites.setFavorite(
                                    FavoriteItem(current.favoriteKey, playlistId, current.title, current.subtitle, current.streamUrl),
                                    next
                                )
                            }.onSuccess { isFavorite = next }
                        }
                        flash(if (next) "Zu Favoriten hinzugefügt" else "Aus Favoriten entfernt")
                        showControls()
                    }
                    CircleIcon(PlayerIcons.Info) { sheet = Sheet.INFO }
                    CircleIcon(PlayerIcons.Timer, tint = if (com.avio.player.playback.SleepTimer.endsAt > 0L) com.avio.player.ui.Az.Cyan else Color.White) {
                        sleepOpen = true
                    }
                }
            }
        }

        // With the controls hidden, a small hint: OK skips the intro.
        if (canSkipIntro && !controls && !pauseScreen && sheet == null) {
            Text(
                (skip?.first ?: tr("Intro überspringen")) + tr("  ·  OK"),
                color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 40.dp, bottom = 48.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }

        hint?.let { text ->
            Text(
                text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 110.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }

        sheet?.let { open ->
            val heading = when (open) {
                Sheet.AUDIO -> "Tonspur"
                Sheet.SUBTITLES -> "Untertitel"
                Sheet.ONLINE_SUBS -> "Online-Untertitel"
                Sheet.SPEED -> "Geschwindigkeit"
                Sheet.EPISODES -> "Folgen"
                Sheet.INFO -> "Informationen"
            }
            val options: List<TrackOption> = when (open) {
                Sheet.AUDIO -> audioOptions
                Sheet.SUBTITLES -> textOptions
                Sheet.ONLINE_SUBS -> onlineResults?.map { sub ->
                    TrackOption(
                        listOfNotNull(
                            sub.language.uppercase(Locale.ROOT),
                            sub.release.take(60),
                            "⬇ " + sub.downloads,
                            if (sub.hearingImpaired) "HI" else null,
                            if (sub.machineTranslated) "KI" else null
                        ).joinToString(" · "),
                        null, -1, false
                    )
                } ?: listOf(TrackOption(onlineStatus ?: "Suche läuft …", null, -1, false))
                Sheet.SPEED -> Speeds.map { TrackOption("${formatSpeed(it)}×", null, -1, it == speed) }
                Sheet.EPISODES -> queue.mapIndexed { i, e ->
                    TrackOption(listOfNotNull(e.meta, e.episodeTitle).joinToString(" · ").ifBlank { e.title }, null, -1, i == index)
                }
                Sheet.INFO -> com.avio.player.playback.PlaybackDiagnostics.lines(player).map { TrackOption(it, null, -1, false) }
            }
            Column(
                Modifier.align(Alignment.CenterEnd).width(380.dp).fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(Color.Transparent, Az.Bg.copy(alpha = 0.92f), Az.Bg.copy(alpha = 0.97f))))
                    .padding(start = 40.dp, end = 16.dp, top = 24.dp, bottom = 16.dp)
            ) {
                Text(tr(heading), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(8.dp))
                if (options.isEmpty()) {
                    FocusRow(onClick = { sheet = null }, modifier = Modifier.focusRequester(sheetFocus)) {
                        Text(tr("Keine weiteren Spuren"), color = Az.Muted)
                    }
                }
                val target = options.indexOfFirst { it.selected }.coerceAtLeast(0)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(options) { i, option ->
                        FocusRow(
                            onClick = {
                                when (open) {
                                    Sheet.SPEED -> {
                                        speed = Speeds[i]
                                        player.setPlaybackSpeed(speed)
                                    }
                                    Sheet.SUBTITLES -> if (option.trackIndex == ONLINE_SEARCH && !onlineAvailable) {
                                        onlineResults = null
                                        onlineStatus = "Kein OpenSubtitles-Schlüssel – unter Einstellungen → Untertitel → Online-Untertitel eintragen."
                                    } else if (option.trackIndex == ONLINE_SEARCH) {
                                        onlineResults = null
                                        onlineStatus = null
                                        scope.launch {
                                            com.avio.player.data.OpenSubtitlesClient.search(
                                                context, entry.title, entry.tmdbId, entry.season, entry.episode,
                                                com.avio.player.data.OpenSubtitlesClient.languages(context)
                                            ).onSuccess { list ->
                                                onlineResults = list.takeIf { it.isNotEmpty() }
                                                if (list.isEmpty()) onlineStatus = "Keine Untertitel gefunden."
                                            }.onFailure { onlineStatus = "OpenSubtitles nicht erreichbar." }
                                        }
                                    } else applyTrack(player, open, option)
                                    Sheet.ONLINE_SUBS -> onlineResults?.getOrNull(i)?.let { sub ->
                                        flash("Untertitel wird geladen …")
                                        scope.launch {
                                            com.avio.player.data.OpenSubtitlesClient.download(context, sub).onSuccess { file ->
                                                val config = MediaItem.SubtitleConfiguration.Builder(android.net.Uri.fromFile(file))
                                                    .setMimeType(androidx.media3.common.MimeTypes.APPLICATION_SUBRIP)
                                                    .setLanguage(sub.language)
                                                    .setLabel("OpenSubtitles · " + sub.language.uppercase(Locale.ROOT))
                                                    .setId("os_" + sub.fileId)
                                                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                                    .build()
                                                sideSubtitles.removeAll { it.id == config.id }
                                                sideSubtitles.add(config)
                                                val pos = player.currentPosition
                                                player.setMediaItem(
                                                    MediaItem.Builder().setUri(currentUrl).setSubtitleConfigurations(sideSubtitles.toList()).build(),
                                                    pos
                                                )
                                                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                                    .setPreferredTextLanguage(sub.language)
                                                    .build()
                                                player.prepare()
                                                player.playWhenReady = true
                                                flash("Untertitel geladen")
                                            }.onFailure {
                                                flash(if (it.message == "LIMIT") "Tageslimit von OpenSubtitles erreicht" else "Untertitel konnte nicht geladen werden")
                                            }
                                        }
                                    }
                                    Sheet.AUDIO -> applyTrack(player, open, option)
                                    Sheet.EPISODES -> playIndex(i)
                                    Sheet.INFO -> Unit
                                }
                                sheet = if (open == Sheet.SUBTITLES && option.trackIndex == ONLINE_SEARCH) Sheet.ONLINE_SUBS else null
                            },
                            modifier = if (i == target) Modifier.focusRequester(sheetFocus) else Modifier,
                            selected = option.selected
                        ) {
                            Text(tr(option.label), color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f),
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (option.selected) Text("✓", color = Az.Cyan)
                        }
                    }
                }
            }
        }
    }
}

/** Title screen while paused: dimmed picture, big title on the left. */
@Composable
private fun PauseScreen(entry: PlayerEntry) {
    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .background(
                Brush.horizontalGradient(
                    0f to Color(0xE6050A14), 0.45f to Color(0x99101C33), 1f to Color.Transparent
                )
            )
            .background(Brush.radialGradient(listOf(Color(0x406E8FD0), Color.Transparent), radius = 900f))
    ) {
        // Official title logo from TMDB; the plain title while it loads or when there is none.
        val logo by androidx.compose.runtime.produceState<String?>(null, entry.title, entry.logoTmdbId) {
            value = runCatching {
                com.avio.player.data.TmdbClient.titleLogo(entry.logoTmdbId, entry.title, entry.year, entry.isSeries)
            }.getOrNull()
        }
        Column(
            Modifier.align(Alignment.CenterStart).padding(start = 96.dp, end = 48.dp).widthIn(max = 640.dp)
        ) {
            val url = logo
            if (url != null) {
                coil3.compose.AsyncImage(
                    model = url,
                    contentDescription = entry.title,
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    modifier = Modifier.widthIn(max = 520.dp).heightIn(max = 200.dp)
                )
            } else Text(
                entry.title.uppercase(Locale.getDefault()), color = Color.White, fontSize = 54.sp,
                fontWeight = FontWeight.Black, lineHeight = 58.sp, maxLines = 3, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(36.dp))
            (entry.meta ?: entry.subtitle)?.let {
                Text(it, color = Color.White.copy(alpha = 0.92f), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            }
            entry.episodeTitle?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            entry.plot?.let {
                Spacer(Modifier.height(14.dp))
                Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, lineHeight = 22.sp,
                    maxLines = 6, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ProgressBar(
    position: Long,
    buffered: Long,
    duration: Long,
    focused: Boolean,
    modifier: Modifier,
    onSeek: (Float) -> Unit
) {
    val total = duration.coerceAtLeast(1L).toFloat()
    val played = (position / total).coerceIn(0f, 1f)
    val loaded = (buffered / total).coerceIn(0f, 1f)
    val barHeight = if (focused) 6.dp else 4.dp
    BoxWithConstraints(
        modifier.fillMaxWidth().height(18.dp)
            .pointerInput(duration) {
                detectTapGestures { offset -> onSeek((offset.x / size.width).coerceIn(0f, 1f)) }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val width = maxWidth
        Box(Modifier.fillMaxWidth().height(barHeight).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.22f)))
        Box(Modifier.width(width * loaded).height(barHeight).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.38f)))
        Box(Modifier.width(width * played).height(barHeight).clip(RoundedCornerShape(3.dp))
            .background(if (focused) Color.White else Az.Cyan))
        if (focused) {
            Box(Modifier.offset(x = width * played - 8.dp).size(16.dp).clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
private fun SkipIntroButton(label: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(24.dp)
    Text(tr(label),
        color = if (focused) Color(0xFF0B1220) else Color.White,
        fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(shape)
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.6f), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

@Composable
private fun PlayButton(playing: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .size(58.dp)
            .clip(CircleShape)
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.14f))
            .border(2.dp, Color.White.copy(alpha = if (focused) 1f else 0.6f), CircleShape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(if (playing) PlayerIcons.Pause else PlayerIcons.Play, null,
            tint = if (focused) Color(0xFF0B1220) else Color.White, modifier = Modifier.size(30.dp))
    }
}

@Composable
internal fun CircleIcon(
    icon: ImageVector,
    enabled: Boolean = true,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    // Expressive: circle morphs into a squircle when focused.
    val shape = RoundedCornerShape(com.avio.player.ui.expressiveCorner(focused, 24.dp, 14.dp))
    Box(
        Modifier
            .size(48.dp)
            .clip(shape)
            .background(if (focused) Color.White else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, null,
            tint = when {
                focused -> Color(0xFF0B1220)
                !enabled -> Color.White.copy(alpha = 0.3f)
                else -> tint
            },
            modifier = Modifier.size(28.dp)
        )
    }
}

private fun clock(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun streamInfo(player: ExoPlayer): List<String> {
    val lines = ArrayList<String>()
    player.videoFormat?.let { f ->
        if (f.width > 0) lines += "Auflösung: ${f.width} × ${f.height}"
        f.sampleMimeType?.let { lines += tr("Video") + ": " + it.substringAfter('/') }
        if (f.frameRate > 0) lines += "Bildrate: ${"%.2f".format(Locale.ROOT, f.frameRate)} fps"
        if (f.bitrate > 0) lines += "Bitrate: ${f.bitrate / 1000} kbit/s"
    }
    player.audioFormat?.let { f ->
        f.sampleMimeType?.let { lines += tr("Audio") + ": " + it.substringAfter('/') }
        if (f.channelCount > 0) lines += "Kanäle: ${f.channelCount}"
        f.language?.takeIf { it != "und" }?.let { lines += tr("Sprache") + ": " + it.uppercase(Locale.ROOT) }
    }
    if (lines.isEmpty()) lines += "Keine Informationen verfügbar"
    return lines
}

private fun trackOptions(tracks: Tracks, type: Int, fallback: String): List<TrackOption> {
    val result = ArrayList<TrackOption>()
    tracks.groups.filter { it.type == type }.forEach { group ->
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val parts = listOfNotNull(
                format.label?.takeIf { it.isNotBlank() },
                format.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase(Locale.ROOT)
            )
            val label = if (parts.isEmpty()) "$fallback ${result.size + 1}" else parts.joinToString(" · ")
            result.add(TrackOption(label, group, i, group.isTrackSelected(i)))
        }
    }
    return result
}

private fun applyTrack(player: ExoPlayer, sheet: Sheet, option: TrackOption) {
    val type = if (sheet == Sheet.AUDIO) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT
    val group = option.group
    val builder = player.trackSelectionParameters.buildUpon()
    if (group == null) {
        builder.setTrackTypeDisabled(type, true)
    } else {
        builder.setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
    }
    player.trackSelectionParameters = builder.build()
}

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.ROOT, "%02d:%02d", m, s)
}

private fun formatSpeed(value: Float): String =
    if (value == value.toInt().toFloat()) value.toInt().toString() else value.toString()

