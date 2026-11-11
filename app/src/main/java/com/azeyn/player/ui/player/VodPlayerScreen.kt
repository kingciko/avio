package com.azeyn.player.ui.player

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.azeyn.player.data.FavoriteItem
import com.azeyn.player.data.FavoritesRepository
import com.azeyn.player.data.PlaybackHistoryRepository
import com.azeyn.player.playback.PlaybackItem
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.FocusRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private class TrackOption(val label: String, val group: Tracks.Group?, val trackIndex: Int, val selected: Boolean)

private enum class Sheet { AUDIO, SUBTITLES, SPEED }

private val FitLabels = listOf("Original", "Zoom", "Strecken")
private val Speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private const val FORWARD_MS = 30_000L
private const val BACK_MS = 10_000L

/**
 * Player for movies and episodes.
 *
 * Remote: right jumps 30 s forward, left 10 s back (hold to keep jumping), OK
 * plays/pauses, up moves to the icons at the top right (audio, subtitles,
 * aspect ratio, speed, favorite), down returns to the video. Touch: tap shows
 * the controls, drag the seek bar. The position is saved and resumed.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun VodPlayerScreen(
    title: String,
    subtitle: String?,
    streamUrl: String,
    playlistId: String,
    favoriteKey: String,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = remember { ExoPlayer.Builder(context.applicationContext).build() }
    val history = remember { PlaybackHistoryRepository(context.applicationContext) }
    val favorites = remember { FavoritesRepository(context.applicationContext) }
    val resizeModes = remember {
        listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            AspectRatioFrameLayout.RESIZE_MODE_FILL
        )
    }

    var controls by remember { mutableStateOf(true) }
    var controlsTick by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var dragValue by remember { mutableStateOf<Float?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    var hintTick by remember { mutableIntStateOf(0) }
    var resizeIndex by remember { mutableIntStateOf(0) }
    var speed by remember { mutableFloatStateOf(1f) }
    var audioOptions by remember { mutableStateOf<List<TrackOption>>(emptyList()) }
    var textOptions by remember { mutableStateOf<List<TrackOption>>(emptyList()) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var iconsFocused by remember { mutableStateOf(false) }
    var focusIconsTick by remember { mutableIntStateOf(0) }
    var isFavorite by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val rootFocus = remember { FocusRequester() }
    val firstIconFocus = remember { FocusRequester() }
    val sheetFocus = remember { FocusRequester() }

    fun showControls() {
        controls = true
        controlsTick++
    }

    fun flash(text: String) {
        hint = text
        hintTick++
    }

    fun seekBy(deltaMs: Long) {
        val max = if (duration > 0) duration else Long.MAX_VALUE
        val target = (player.currentPosition + deltaMs).coerceIn(0L, max)
        player.seekTo(target)
        position = target
        flash(if (deltaMs > 0) "+${deltaMs / 1000} s" else "${deltaMs / 1000} s")
        showControls()
    }

    fun saveProgress() {
        val pos = player.currentPosition
        val ended = player.playbackState == Player.STATE_ENDED
        scope.launch {
            runCatching {
                if (ended) history.clearProgress(streamUrl)
                else if (pos > 0L) history.updateProgress(streamUrl, pos)
            }
        }
    }

    fun handleKey(event: KeyEvent): Boolean {
        if (sheet != null) return false
        val down = event.type == KeyEventType.KeyDown
        if (!down) return false
        if (iconsFocused) {
            if (event.key == Key.DirectionDown) {
                runCatching { rootFocus.requestFocus() }
                showControls()
                return true
            }
            return false
        }
        when (event.key) {
            Key.DirectionRight, Key.MediaFastForward -> {
                seekBy(FORWARD_MS)
                return true
            }
            Key.DirectionLeft, Key.MediaRewind -> {
                seekBy(-BACK_MS)
                return true
            }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.Spacebar -> {
                if (event.nativeKeyEvent.repeatCount > 0) return true
                if (player.isPlaying) player.pause() else player.play()
                showControls()
                return true
            }
            Key.DirectionUp -> {
                showControls()
                focusIconsTick++
                return true
            }
            Key.DirectionDown -> {
                if (controls) controls = false else showControls()
                return true
            }
            else -> return false
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) duration = player.duration.coerceAtLeast(0L)
            }

            override fun onTracksChanged(tracks: Tracks) {
                audioOptions = trackOptions(tracks, C.TRACK_TYPE_AUDIO, "Spur")
                val text = trackOptions(tracks, C.TRACK_TYPE_TEXT, "Untertitel")
                val noneSelected = text.none { it.selected }
                textOptions = listOf(TrackOption("Aus", null, -1, noneSelected)) + text
            }

            override fun onPlayerError(error: PlaybackException) {
                errorText = "Dieser Titel lässt sich gerade nicht abspielen."
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            val pos = player.currentPosition
            val ended = player.playbackState == Player.STATE_ENDED
            player.release()
            // Final position is written after the screen is gone.
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    if (ended) history.clearProgress(streamUrl)
                    else if (pos > 0L) history.updateProgress(streamUrl, pos)
                }
            }
        }
    }

    LaunchedEffect(streamUrl) {
        val resumeAt = runCatching { history.all().firstOrNull { it.url == streamUrl }?.positionMs ?: 0L }
            .getOrDefault(0L)
        runCatching { history.record(PlaybackItem(title, streamUrl, subtitle, resumeAt, playlistId)) }
        isFavorite = runCatching { favorites.all().any { it.key == favoriteKey } }.getOrDefault(false)
        player.setMediaItem(MediaItem.fromUri(streamUrl))
        player.prepare()
        if (resumeAt > 0L) {
            player.seekTo(resumeAt)
            flash("Weiter bei ${formatTime(resumeAt)}")
        }
        player.playWhenReady = true
        runCatching { rootFocus.requestFocus() }
    }

    // Position ticker and periodic save.
    LaunchedEffect(Unit) {
        var sinceSave = 0
        while (true) {
            delay(500)
            position = player.currentPosition.coerceAtLeast(0L)
            if (player.duration > 0) duration = player.duration
            sinceSave++
            if (sinceSave >= 10) {
                sinceSave = 0
                saveProgress()
            }
        }
    }
    LaunchedEffect(controlsTick, controls, sheet, playing) {
        if (controls && sheet == null && playing) {
            delay(5000)
            controls = false
        }
    }
    LaunchedEffect(controls, sheet) {
        if (!controls && sheet == null) runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(hintTick) {
        if (hint != null) {
            delay(1200)
            hint = null
        }
    }
    LaunchedEffect(focusIconsTick) {
        if (focusIconsTick > 0) {
            withFrameNanos { }
            runCatching { firstIconFocus.requestFocus() }
        }
    }
    LaunchedEffect(sheet) {
        if (sheet != null) {
            withFrameNanos { }
            runCatching { sheetFocus.requestFocus() }
        } else {
            runCatching { rootFocus.requestFocus() }
        }
    }

    BackHandler {
        if (sheet != null) {
            sheet = null
        } else {
            saveProgress()
            onClose()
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
                detectTapGestures(onTap = { if (controls) controls = false else showControls() })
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
            update = { view -> view.resizeMode = resizeModes[resizeIndex] }
        )

        if (buffering && errorText == null) {
            CircularProgressIndicator(color = Az.Cyan, modifier = Modifier.align(Alignment.Center))
        }
        errorText?.let { message ->
            Text(
                message, color = Color.White,
                modifier = Modifier.align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            )
        }

        if (controls) {
            // Top bar: title on the left, icons on the right.
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .onFocusChanged { iconsFocused = it.hasFocus },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconAction("←", onClick = { saveProgress(); onClose() })
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    subtitle?.let { Text(it, color = Az.Muted, fontSize = 13.sp, maxLines = 1) }
                }
                IconAction("♪", modifier = Modifier.focusRequester(firstIconFocus), onClick = { sheet = Sheet.AUDIO })
                IconAction("CC", onClick = { sheet = Sheet.SUBTITLES })
                IconAction("▭", onClick = {
                    resizeIndex = (resizeIndex + 1) % resizeModes.size
                    flash(FitLabels[resizeIndex])
                    showControls()
                })
                IconAction("${formatSpeed(speed)}×", onClick = { sheet = Sheet.SPEED })
                IconAction(
                    if (isFavorite) "★" else "☆",
                    tint = if (isFavorite) Az.Error else Color.White,
                    onClick = {
                        val next = !isFavorite
                        scope.launch {
                            runCatching {
                                favorites.setFavorite(FavoriteItem(favoriteKey, playlistId, title, subtitle, streamUrl), next)
                            }.onSuccess { isFavorite = next }
                        }
                        showControls()
                    }
                )
            }

            // Touch transport in the middle; the remote uses the D-pad directly.
            Row(
                Modifier.align(Alignment.Center).focusProperties { canFocus = false },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                RoundButton("↺10", 54) { seekBy(-BACK_MS) }
                RoundButton(if (playing) "❚❚" else "▶", 70) {
                    if (player.isPlaying) player.pause() else player.play()
                    showControls()
                }
                RoundButton("30↻", 54) { seekBy(FORWARD_MS) }
            }

            // Seek bar.
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                    .padding(start = 24.dp, end = 24.dp, top = 30.dp, bottom = 16.dp)
            ) {
                val max = if (duration > 0) duration.toFloat() else 1f
                Slider(
                    value = (dragValue ?: position.toFloat()).coerceIn(0f, max),
                    onValueChange = { dragValue = it },
                    onValueChangeFinished = {
                        dragValue?.let { player.seekTo(it.toLong()) }
                        dragValue = null
                        showControls()
                    },
                    valueRange = 0f..max,
                    colors = SliderDefaults.colors(
                        thumbColor = Az.Cyan,
                        activeTrackColor = Az.Cyan,
                        inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier.fillMaxWidth().focusProperties { canFocus = false }
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(formatTime(position), color = Color.White, fontSize = 14.sp)
                    Spacer(Modifier.weight(1f))
                    Text("◀ 10 s      30 s ▶", color = Az.Muted, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    Text(formatTime(duration), color = Az.Muted, fontSize = 14.sp)
                }
            }
        }

        hint?.let { text ->
            Text(
                text, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 110.dp)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }

        sheet?.let { open ->
            val options: List<TrackOption> = when (open) {
                Sheet.AUDIO -> audioOptions
                Sheet.SUBTITLES -> textOptions
                Sheet.SPEED -> Speeds.map { TrackOption("${formatSpeed(it)}×", null, -1, it == speed) }
            }
            val heading = when (open) {
                Sheet.AUDIO -> "Tonspur"
                Sheet.SUBTITLES -> "Untertitel"
                Sheet.SPEED -> "Geschwindigkeit"
            }
            Column(
                Modifier.align(Alignment.CenterEnd).width(340.dp).fillMaxHeight()
                    .background(Az.Bg.copy(alpha = 0.95f)).padding(12.dp)
            ) {
                Text(heading, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(8.dp))
                if (options.isEmpty()) {
                    FocusRow(onClick = { sheet = null }, modifier = Modifier.focusRequester(sheetFocus)) {
                        Text("Keine weiteren Spuren", color = Az.Muted)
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
                                    Sheet.AUDIO, Sheet.SUBTITLES -> applyTrack(player, open, option)
                                }
                                sheet = null
                                showControls()
                            },
                            modifier = if (i == target) Modifier.focusRequester(sheetFocus) else Modifier,
                            selected = option.selected
                        ) {
                            Text(option.label, color = Color.White, modifier = Modifier.weight(1f))
                            if (option.selected) Text("✓", color = Az.Cyan)
                        }
                    }
                }
            }
        }
    }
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

@Composable
private fun IconAction(label: String, modifier: Modifier = Modifier, tint: Color = Color.White, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(if (focused) Az.Violet else Color.Black.copy(alpha = 0.35f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = tint, fontSize = if (label.length > 2) 12.sp else 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun RoundButton(label: String, size: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = if (size > 60) 24.sp else 14.sp, fontWeight = FontWeight.Bold)
    }
}

