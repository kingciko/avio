package com.avio.player.ui

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.RawResourceDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.avio.player.R
import kotlinx.coroutines.delay

/** Edge colour of the intro film, so bars on non-16:9 screens are invisible. */
private val IntroBackground = Color(0xFF2B2A2D)

/**
 * rlim splash at app start: short logo film (res/raw/intro.mp4, ~3s, 16:9),
 * drawn over the already composed app. At the end the video surface (which
 * cannot fade) is swapped for its last frame, which then dissolves softly
 * while zooming in slightly, revealing the app. Any key, tap or Back skips it.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun IntroScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    var ending by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (ending) 0f else 1f, tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "intro",
        finishedListener = { if (ending) onFinished() })
    val zoom by animateFloatAsState(if (ending) 1.12f else 1f, tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "introZoom")
    val focus = remember { FocusRequester() }
    val player = remember {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            setMediaItem(MediaItem.fromUri(RawResourceDataSource.buildRawResourceUri(R.raw.intro)))
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) ending = true
            }
            override fun onPlayerError(error: PlaybackException) {
                ending = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); player.release() }
    }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        // Safety net: the film is ~3s; never keep the app behind it.
        delay(5500)
        ending = true
    }
    LaunchedEffect(ending) { if (ending) runCatching { player.volume = 0f; player.pause() } }
    BackHandler { ending = true }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha }
            .background(IntroBackground)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) ending = true
                true
            }
            .pointerInput(Unit) { detectTapGestures { ending = true } }
    ) {
        // The video surface cannot fade: during the fade-out its last frame
        // (same framing, RESIZE_MODE_FIT ≙ ContentScale.Fit) dissolves instead.
        if (ending) androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.intro_last),
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom }
        )
        if (!ending) AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(0xFF2B2A2D.toInt())
                    setBackgroundColor(0xFF2B2A2D.toInt())
                    isFocusable = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    this.player = player
                }
            },
            onRelease = { it.player = null }
        )
    }
}
