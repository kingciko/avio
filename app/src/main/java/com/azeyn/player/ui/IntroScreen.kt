package com.azeyn.player.ui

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
import androidx.compose.ui.draw.alpha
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
import com.azeyn.player.R
import kotlinx.coroutines.delay

/** Edge colour of the intro film, so bars on non-16:9 screens are invisible. */
private val IntroBackground = Color(0xFF060B0F)

/**
 * AVIO intro at app start: a short film (res/raw/intro.mp4) in which light
 * strands draw the play mark, followed by wordmark and claim. It is shown
 * centred and in full on every screen shape. Any key, a tap or Back skips
 * it; if the film cannot be played, the intro ends at once. The app loads
 * underneath in the meantime.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun IntroScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    var ending by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (ending) 0f else 1f, tween(350), label = "intro",
        finishedListener = { if (ending) onFinished() })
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
        // Safety net: never keep the app behind the intro.
        delay(9000)
        ending = true
    }
    LaunchedEffect(ending) { if (ending) runCatching { player.volume = 0f; player.pause() } }
    BackHandler { ending = true }

    Box(
        Modifier
            .fillMaxSize()
            .alpha(alpha)
            .background(IntroBackground)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) ending = true
                true
            }
            .pointerInput(Unit) { detectTapGestures { ending = true } }
    ) {
        // The video surface cannot fade, so it is removed before the fade-out.
        if (!ending) AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(0xFF060B0F.toInt())
                    setBackgroundColor(0xFF060B0F.toInt())
                    isFocusable = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    this.player = player
                }
            },
            onRelease = { it.player = null }
        )
    }
}
