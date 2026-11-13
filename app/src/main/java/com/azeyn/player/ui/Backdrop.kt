package com.azeyn.player.ui

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.azeyn.player.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.azeyn.player.data.BackdropMode
import com.azeyn.player.data.BackdropSettings
import com.azeyn.player.data.PlaylistRepository
import com.azeyn.player.data.VodCatalog
import com.azeyn.player.data.VodKind
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/** Shared by every copy of the background (page and frosted menu), so they always match. */
class BackdropState {
    var mode by mutableStateOf(BackdropMode.AZEYN)
    var intervalMs by mutableStateOf(60_000L)
    var images by mutableStateOf<List<String>>(emptyList())
    var index by mutableIntStateOf(0)
    /** Bumped when the settings change. */
    var version by mutableIntStateOf(0)

    fun reload(context: Context) {
        mode = BackdropSettings.mode(context)
        intervalMs = BackdropSettings.interval(context).ms
        version++
    }
}

/** Loads the images for the chosen mode and advances the background on a timer. */
@Composable
fun BackdropDriver(state: BackdropState, context: Context, repository: PlaylistRepository, refreshKey: Int) {
    LaunchedEffect(Unit) { state.reload(context) }
    LaunchedEffect(state.mode, state.version, refreshKey) {
        state.images = when (state.mode) {
            BackdropMode.CUSTOM -> BackdropSettings.images(context).shuffled()
            BackdropMode.POSTERS -> runCatching {
                val playlist = repository.all().firstOrNull() ?: return@runCatching emptyList()
                val movies = com.azeyn.player.data.Catalogs.vod(context, playlist, VodKind.MOVIES).newest(30)
                val series = com.azeyn.player.data.Catalogs.vod(context, playlist, VodKind.SERIES).newest(20)
                (movies + series).mapNotNull { it.posterUrl }.distinct().shuffled()
            }.getOrDefault(emptyList())
            else -> emptyList()
        }
        state.index = 0
    }
    LaunchedEffect(state.mode, state.intervalMs, state.images) {
        if (state.mode == BackdropMode.PLAIN) return@LaunchedEffect
        while (true) {
            delay(state.intervalMs)
            state.index++
        }
    }
}

private val auroraPalettes = listOf(
    listOf(Color(0xFF1E4FA8), Color(0xFF3B7DD8), Color(0xFF0E2A5C)),
    listOf(Color(0xFF5C8FD6), Color(0xFF2A5CA8), Color(0xFF23467F)),
    listOf(Color(0xFF1B6C9C), Color(0xFF2D4FA0), Color(0xFF0F3B5E)),
    listOf(Color(0xFF3F6CC0), Color(0xFF6E8FD0), Color(0xFF1A2C66))
)

private val desaturate = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.35f) })

/**
 * The app background: an animated aurora or rotating images, always under a
 * soft blue colour wash so text stays readable. [blur] frosts it (Android 12+).
 */
@Composable
fun BackdropLayer(state: BackdropState, modifier: Modifier = Modifier, blur: Dp = 0.dp) {
    Box(modifier.background(Az.Bg)) {
        val layer = if (blur > 0.dp) Modifier.fillMaxSize().blur(blur) else Modifier.fillMaxSize()
        val images = state.images
        when {
            state.mode == BackdropMode.PLAIN -> Unit
            state.mode == BackdropMode.AZEYN -> {
                val transition = rememberInfiniteTransition(label = "drift")
                val drift by transition.animateFloat(
                    1.0f, 1.06f,
                    infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Reverse),
                    label = "drift"
                )
                Image(
                    painterResource(R.drawable.bg_azeyn), null,
                    contentScale = ContentScale.Crop,
                    modifier = layer.graphicsLayer { scaleX = drift; scaleY = drift }
                )
            }
            state.mode == BackdropMode.AURORA || images.isEmpty() -> Aurora(state.index, layer)
            else -> {
                val transition = rememberInfiniteTransition(label = "kenburns")
                val scale by transition.animateFloat(
                    1.04f, 1.14f,
                    infiniteRepeatable(tween(40_000, easing = LinearEasing), RepeatMode.Reverse),
                    label = "scale"
                )
                Crossfade(
                    targetState = images[state.index.mod(images.size)],
                    animationSpec = tween(1800),
                    label = "backdrop"
                ) { url ->
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter = desaturate,
                        modifier = layer.graphicsLayer { scaleX = scale; scaleY = scale }
                            .then(if (blur > 0.dp) Modifier else Modifier.blur(6.dp))
                    )
                }
            }
        }
        if (state.mode == BackdropMode.AZEYN) return@Box
        // Blue colour wash.
        Box(
            Modifier.fillMaxSize().background(
                Brush.linearGradient(
                    listOf(Color(0xD90A1630), Color(0x8C1C3D78), Color(0xE60B1220))
                )
            )
        )
        // Darker bottom for readable lists.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color(0x99070D1A)))
            )
        )
    }
}

@Composable
private fun Aurora(index: Int, modifier: Modifier) {
    val palette = auroraPalettes[index.mod(auroraPalettes.size)]
    val c0 by animateColorAsState(palette[0], tween(5000), label = "c0")
    val c1 by animateColorAsState(palette[1], tween(5000), label = "c1")
    val c2 by animateColorAsState(palette[2], tween(5000), label = "c2")
    val transition = rememberInfiniteTransition(label = "aurora")
    val t by transition.animateFloat(
        0f, (2 * Math.PI).toFloat(),
        infiniteRepeatable(tween(60_000, easing = LinearEasing)),
        label = "t"
    )
    Canvas(modifier) {
        drawRect(Color(0xFF070D1A))
        val w = size.width
        val h = size.height
        fun blob(color: Color, cx: Float, cy: Float, r: Float) {
            val center = Offset(cx, cy)
            drawCircle(
                Brush.radialGradient(listOf(color.copy(alpha = 0.75f), Color.Transparent), center, r),
                radius = r, center = center
            )
        }
        blob(c0, w * (0.25f + 0.15f * cos(t)), h * (0.30f + 0.15f * sin(t)), w * 0.55f)
        blob(c1, w * (0.75f + 0.12f * sin(t * 2)), h * (0.65f + 0.15f * cos(t)), w * 0.50f)
        blob(c2, w * (0.55f + 0.20f * cos(t + 2f)), h * (0.15f + 0.10f * sin(t * 3)), w * 0.40f)
    }
}
