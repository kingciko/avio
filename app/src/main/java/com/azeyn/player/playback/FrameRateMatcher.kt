package com.azeyn.player.playback

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.azeyn.player.data.AppLog
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Auto frame rate (AFR): switches the TV to the refresh rate that matches the
 * stream (e.g. 50 Hz for 25/50 fps), so the picture runs evenly instead of
 * stuttering on 60 Hz. Same resolution only; restored when the player closes.
 */
object FrameRateMatcher {
    private var switched = false
    private var lastFps = 0f

    fun match(activity: Activity, fps: Float) {
        if (fps <= 1f || Build.VERSION.SDK_INT < 23 || abs(fps - lastFps) < 0.01f) return
        val display: Display = (if (Build.VERSION.SDK_INT >= 30) activity.display else
            @Suppress("DEPRECATION") activity.windowManager.defaultDisplay) ?: return
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight && it.refreshRate >= 47f }
            .mapNotNull { mode ->
                val ratio = mode.refreshRate / fps
                val n = ratio.roundToInt()
                if (n < 1 || abs(ratio - n) > 0.006f * n) null else mode to (abs(mode.refreshRate - fps * n) + n * 0.001f)
            }
            .minByOrNull { it.second }?.first
        lastFps = fps
        if (best == null) {
            AppLog.i("AFR", "Keine passende Bildwiederholrate für %.3f fps".format(java.util.Locale.ROOT, fps))
            return
        }
        if (best.modeId == current.modeId) return
        AppLog.i("AFR", "%.3f fps → %.2f Hz".format(java.util.Locale.ROOT, fps, best.refreshRate))
        activity.window.attributes = activity.window.attributes.apply { preferredDisplayModeId = best.modeId }
        switched = true
    }

    fun reset(activity: Activity) {
        lastFps = 0f
        if (!switched) return
        switched = false
        activity.window.attributes = activity.window.attributes.apply { preferredDisplayModeId = 0 }
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Applies AFR to [player] while this is shown, if switched on for live TV or movies. */
@Composable
fun AutoFrameRate(player: Player, live: Boolean) {
    val context = LocalContext.current
    DisposableEffect(player, live) {
        val activity = context.findActivity()
        val enabled = PlaybackSettings.autoFrameRate(context, live)
        fun apply() {
            // Stated frame rate, else the one measured from the frames (TS streams rarely state it).
            val fps = PlaybackDiagnostics.frameRate(player)
            if (activity != null && fps > 0f) FrameRateMatcher.match(activity, fps)
        }
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        var tries = 0
        lateinit var retry: Runnable
        retry = Runnable {
            apply()
            if (++tries < 5) handler.postDelayed(retry, 2_000)
        }
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) = apply()
            override fun onVideoSizeChanged(videoSize: VideoSize) = apply()
        }
        if (enabled) {
            player.addListener(listener)
            apply()
            // The measured frame rate is known only after a second or two of playback.
            handler.postDelayed(retry, 2_000)
        }
        onDispose {
            if (enabled) player.removeListener(listener)
            handler.removeCallbacks(retry)
            activity?.let { FrameRateMatcher.reset(it) }
        }
    }
}
