package com.azeyn.player.ui

import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.RawResourceDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.azeyn.player.R

/** Animated background on/off (Settings > Hintergrund). */
object BackgroundVideoSetting {
    private const val PREFS = "azeyn_settings"
    var enabled by mutableStateOf(true)
        private set

    /** Own wallpaper (file in the app's storage) shown instead of the waves, or null. */
    var image by mutableStateOf<String?>(null)
        private set

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // First launch on weak boxes: solid theme background (no ExoPlayer loop).
        // Once the user picks a value, that choice is kept.
        enabled = if (p.contains("bg_video")) {
            p.getBoolean("bg_video", true)
        } else {
            !DevicePerf.constrained(context)
        }
        image = p.getString("bg_image", null)?.takeIf { java.io.File(it).exists() }
    }

    /** Animated loop is too heavy for old decoder/GPU combos — use static art instead. */
    fun useAnimated(context: Context): Boolean =
        enabled && image == null && !DevicePerf.constrained(context)

    fun set(context: Context, on: Boolean) {
        enabled = on
        image = null
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("bg_video", on).remove("bg_image").apply()
    }

    fun setImage(context: Context, path: String?) {
        image = path
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("bg_image", path).apply()
    }

    private fun dir(context: Context) = java.io.File(context.filesDir, "wallpapers").apply { mkdirs() }

    /** Own wallpapers, newest first. */
    fun wallpapers(context: Context): List<java.io.File> =
        dir(context).listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList()

    /** Copies a picture chosen in the file manager into the app and uses it. */
    fun addWallpaper(context: Context, uri: android.net.Uri): Boolean = runCatching {
        val target = java.io.File(dir(context), "wallpaper_" + System.currentTimeMillis() + ".img")
        context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
        setImage(context, target.absolutePath)
    }.isSuccess

    fun removeWallpaper(context: Context, file: java.io.File) {
        file.delete()
        if (image == file.absolutePath) set(context, true)
    }
}

/**
 * The dark wave loop behind all pages, repeating seamlessly, muted and dimmed
 * a little so text stays readable. Only exists while no channel or film plays,
 * so the TV's video decoder stays free for them.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun BackgroundVideo(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            setMediaItem(MediaItem.fromUri(RawResourceDataSource.buildRawResourceUri(R.raw.bg_loop)))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    // The waves pause while the app is in the background.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) player.pause()
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) player.play()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    Box(modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    isFocusable = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    this.player = player
                }
            },
            onRelease = { it.player = null }
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
    }
}
