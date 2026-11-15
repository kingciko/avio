package com.azeyn.player.ui

import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.azeyn.player.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

private val IntroBackground = Color(0xFF0B1216)

/** One drifting light dot of the intro; all values are fractions of the screen. */
private class Spark(val x: Float, val y: Float, val dx: Float, val dy: Float, val radius: Float, val phase: Float)

private val Sparks: List<Spark> = run {
    val random = java.util.Random(7)
    List(54) {
        Spark(
            random.nextFloat(), random.nextFloat(),
            (random.nextFloat() - 0.5f) * 0.03f, -0.01f - random.nextFloat() * 0.03f,
            1.2f + random.nextFloat() * 3.2f, random.nextFloat() * 6.28f
        )
    }
}

/**
 * AVIO intro at app start, always centred: glowing lines draw the five
 * stripes of the play mark from the outside in, the mark flashes, then the
 * wordmark and the claim appear and everything fades out. Any key, a tap or
 * Back skips it. The app loads underneath in the meantime.
 */
@Composable
fun IntroScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    var ending by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (ending) 0f else 1f, tween(500), label = "intro",
        finishedListener = { if (ending) onFinished() })
    val focus = remember { FocusRequester() }
    val draw = remember { Animatable(0f) }      // 0..5: stripes drawn so far
    val flash = remember { Animatable(0f) }
    val word = remember { Animatable(0f) }
    val claim = remember { Animatable(0f) }
    var seconds by remember { mutableFloatStateOf(0f) }
    val accent = Az.Cyan

    val sound = remember {
        runCatching { MediaPlayer.create(context, R.raw.intro_sound) }.getOrNull()
    }
    DisposableEffect(Unit) {
        runCatching { sound?.start() }
        onDispose { runCatching { sound?.release() } }
    }
    LaunchedEffect(ending) {
        if (ending) runCatching { sound?.setVolume(0f, 0f) }
    }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { seconds = (it - start) / 1_000_000_000f }
    }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        draw.animateTo(5f, tween(2100, easing = LinearEasing))
        launch {
            flash.animateTo(1f, tween(160))
            flash.animateTo(0f, tween(900, easing = FastOutSlowInEasing))
        }
        delay(150)
        word.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
        claim.animateTo(1f, tween(550, easing = FastOutSlowInEasing))
        delay(1250)
        ending = true
    }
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
            .pointerInput(Unit) { detectTapGestures { ending = true } },
        contentAlignment = Alignment.Center
    ) {
        // Light behind the mark and drifting sparks.
        Canvas(Modifier.fillMaxSize()) {
            val centre = Offset(size.width / 2, size.height * 0.42f)
            val lit = (draw.value / 5f).coerceIn(0f, 1f)
            drawCircle(
                Brush.radialGradient(
                    listOf(accent.copy(alpha = 0.10f + 0.16f * lit + 0.25f * flash.value), Color.Transparent),
                    center = centre, radius = size.minDimension * (0.55f + 0.15f * flash.value)
                ),
                radius = size.minDimension, center = centre
            )
            Sparks.forEach { spark ->
                val x = ((spark.x + spark.dx * seconds) % 1f + 1f) % 1f
                val y = ((spark.y + spark.dy * seconds) % 1f + 1f) % 1f
                val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin(seconds * 2.2f + spark.phase))
                val point = Offset(x * size.width, y * size.height)
                val r = spark.radius * density
                drawCircle(accent.copy(alpha = 0.10f * twinkle * lit), r * 2.6f, point)
                drawCircle(accent.copy(alpha = 0.75f * twinkle * (0.25f + 0.75f * lit)), r * 0.7f, point)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IntroMark(draw.value, flash.value, accent, Modifier.size(230.dp))
            Spacer(Modifier.height(18.dp))
            AvioWordmark(
                Modifier.alpha(word.value).graphicsLayer {
                    translationY = (1f - word.value) * 26f * density
                    val s = 0.94f + 0.06f * word.value
                    scaleX = s; scaleY = s
                },
                size = 76.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                buildAnnotatedString {
                    append("one player. all ")
                    withStyle(SpanStyle(color = accent)) { append("entertainment") }
                    append(".")
                },
                Modifier.alpha(claim.value).graphicsLayer { translationY = (1f - claim.value) * 12f * density },
                color = Color(0xFFE8EDF2), fontFamily = Manrope, fontWeight = FontWeight.Normal,
                fontStyle = FontStyle.Italic, fontSize = 22.sp, maxLines = 1
            )
        }
    }
}

/** The play mark, drawn stripe by stripe with a neon glow and a bright tip. */
@Composable
private fun IntroMark(progress: Float, flash: Float, accent: Color, modifier: Modifier) {
    val paths = remember { SYMBOL_PATHS.map { PathParser().parsePathString(it).toPath() } }
    val measures = remember { paths.map { PathMeasure().apply { setPath(it, false) } } }
    val segment = remember { Path() }
    Canvas(modifier) {
        val s = size.minDimension / MARK_SIZE
        scale(s, s, pivot = Offset.Zero) {
            translate(-MARK_LEFT, -MARK_TOP) {
                paths.forEachIndexed { i, path ->
                    // Stripes overlap slightly in time, so the drawing flows.
                    val part = ((progress - i * 0.8f) / 1.8f).coerceIn(0f, 1f)
                    if (part <= 0f) return@forEachIndexed
                    val eased = (1f - (1f - part) * (1f - part))
                    val measure = measures[i]
                    val shown = if (eased >= 1f) path else segment.also {
                        it.reset()
                        measure.getSegment(0f, measure.length * eased, it, true)
                    }
                    val neon = i % 2 == 0
                    val glow = if (neon) accent else Color(0xFFBFD3E0)
                    val boost = 1f + 0.9f * flash
                    listOf(30f to 0.05f, 19f to 0.09f, 13f to 0.16f).forEach { (width, a) ->
                        drawPath(shown, glow, alpha = (a * boost * (if (neon) 1f else 0.55f)).coerceAtMost(1f),
                            style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    val stroke = Stroke(width = 8.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    if (neon) drawPath(shown, accent, style = stroke) else drawPath(shown, MetalBrush, style = stroke)
                    if (flash > 0f) drawPath(shown, Color.White, alpha = 0.55f * flash, style = stroke)
                    if (eased < 1f) {
                        val tip = measure.getPosition(measure.length * eased)
                        val wobble = 1f + 0.2f * sin(part * 14f * PI.toFloat())
                        drawCircle(glow, 20f * wobble, tip, alpha = 0.22f)
                        drawCircle(Color.White, 6.5f, tip)
                    }
                }
            }
        }
    }
}
