package com.avio.player.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import com.avio.player.data.ThemeSetting
import kotlin.math.PI
import kotlin.math.sin

/**
 * Drawn weather symbol for the WMO code: sun or moon, clouds, rain, snow,
 * thunder, fog. With [animate] it floats gently, the sun turns, drops and
 * flakes fall; the animation only redraws, it never recomposes.
 */
@Composable
fun AnimatedWeatherIcon(code: Int, day: Boolean, modifier: Modifier = Modifier, animate: Boolean = true) {
    val transition = rememberInfiniteTransition(label = "weather")
    val phase = transition.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "phase")
    val dark = ThemeSetting.isDark
    val cloud = if (dark) Color(0xFFE6EBF1) else Color(0xFFA9B4C2)
    val cloudBack = if (dark) Color(0xFFB7C0CB) else Color(0xFF8995A5)
    val sun = Color(0xFFFFC23D)
    val moon = if (dark) Color(0xFFF1F3F8) else Color(0xFFB9C1CE)
    val rain = Color(0xFF4FA3F7)
    val snow = if (dark) Color.White else Color(0xFF9FB4CC)
    val bolt = Color(0xFFFFD54A)
    Canvas(modifier) {
        val t = if (animate) phase.value else 0.25f
        val s = size.minDimension
        val bob = sin(t * 2f * PI.toFloat()) * s * 0.035f
        translate(top = bob) {
            val kind = kindOf(code)
            val withCloud = kind != Kind.CLEAR
            // Sun or moon: large when clear, smaller behind the cloud otherwise.
            if (kind == Kind.CLEAR || kind == Kind.PARTLY) {
                val c = if (kind == Kind.CLEAR) Offset(s * 0.5f, s * 0.48f) else Offset(s * 0.36f, s * 0.36f)
                val r = if (kind == Kind.CLEAR) s * 0.2f else s * 0.16f
                if (day) drawSun(c, r, sun, t * 45f) else drawMoon(c, r * 1.15f, moon)
            }
            if (withCloud) {
                if (kind == Kind.OVERCAST || kind == Kind.RAIN || kind == Kind.STORM) {
                    drawCloud(Offset(s * 0.62f + sin(t * 2f * PI.toFloat()) * s * 0.02f, s * 0.36f), s * 0.42f, cloudBack)
                }
                val drift = sin(t * 2f * PI.toFloat() + 1f) * s * 0.025f
                drawCloud(Offset(s * 0.5f + drift, s * 0.5f), s * 0.6f, cloud)
            }
            when (kind) {
                Kind.RAIN, Kind.STORM -> repeat(3) { i ->
                    val p = (t * 2f + i / 3f) % 1f
                    val x = s * (0.36f + 0.14f * i)
                    val y = s * (0.68f + 0.24f * p)
                    drawLine(rain.copy(alpha = 1f - p), Offset(x, y), Offset(x - s * 0.03f, y + s * 0.08f), s * 0.035f, StrokeCap.Round)
                }
                Kind.SNOW -> repeat(3) { i ->
                    val p = (t + i / 3f) % 1f
                    val x = s * (0.36f + 0.14f * i) + sin((p + i) * 2f * PI.toFloat()) * s * 0.025f
                    drawCircle(snow.copy(alpha = 1f - p * 0.8f), s * 0.035f, Offset(x, s * (0.7f + 0.24f * p)))
                }
                Kind.FOG -> repeat(3) { i ->
                    val shift = sin((t + i * 0.3f) * 2f * PI.toFloat()) * s * 0.05f
                    val y = s * (0.74f + 0.09f * i)
                    drawLine(cloud.copy(alpha = 0.8f), Offset(s * 0.24f + shift, y), Offset(s * 0.76f + shift, y), s * 0.04f, StrokeCap.Round)
                }
                else -> Unit
            }
            // Lightning flashes briefly twice per cycle.
            if (kind == Kind.STORM && ((t * 2f) % 1f) < 0.18f) {
                val path = Path().apply {
                    moveTo(s * 0.52f, s * 0.6f); lineTo(s * 0.42f, s * 0.78f); lineTo(s * 0.5f, s * 0.78f)
                    lineTo(s * 0.44f, s * 0.95f); lineTo(s * 0.6f, s * 0.72f); lineTo(s * 0.52f, s * 0.72f); close()
                }
                drawPath(path, bolt)
            }
        }
    }
}

private enum class Kind { CLEAR, PARTLY, OVERCAST, FOG, RAIN, SNOW, STORM, CLOUD }

private fun kindOf(code: Int) = when (code) {
    0 -> Kind.CLEAR
    1, 2 -> Kind.PARTLY
    3 -> Kind.OVERCAST
    45, 48 -> Kind.FOG
    in 51..67, in 80..82 -> Kind.RAIN
    in 71..77, 85, 86 -> Kind.SNOW
    in 95..99 -> Kind.STORM
    else -> Kind.CLOUD
}

private fun DrawScope.drawSun(c: Offset, r: Float, color: Color, angle: Float) {
    drawCircle(color.copy(alpha = 0.25f), r * 1.45f, c)
    rotate(angle, c) {
        repeat(8) { i ->
            rotate(i * 45f, c) {
                drawLine(color, Offset(c.x, c.y - r * 1.35f), Offset(c.x, c.y - r * 1.75f), r * 0.22f, StrokeCap.Round)
            }
        }
    }
    drawCircle(color, r, c)
}

private fun DrawScope.drawMoon(c: Offset, r: Float, color: Color) {
    val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    val cut = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(c.x + r * 0.55f, c.y - r * 0.35f), r * 0.9f)) }
    drawCircle(color.copy(alpha = 0.18f), r * 1.4f, c)
    drawPath(Path().apply { op(disc, cut, PathOperation.Difference) }, color)
}

/** A cloud [w] wide whose flat bottom sits a little below [c]. */
private fun DrawScope.drawCloud(c: Offset, w: Float, color: Color) {
    drawCircle(color, w * 0.2f, Offset(c.x - w * 0.24f, c.y + w * 0.02f))
    drawCircle(color, w * 0.28f, Offset(c.x, c.y - w * 0.08f))
    drawCircle(color, w * 0.2f, Offset(c.x + w * 0.25f, c.y + w * 0.04f))
    drawRoundRect(color, Offset(c.x - w * 0.44f, c.y + w * 0.02f), Size(w * 0.88f, w * 0.2f), CornerRadius(w * 0.1f))
}
