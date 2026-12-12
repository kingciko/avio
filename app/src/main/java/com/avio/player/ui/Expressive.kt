package com.avio.player.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Expressive design in the spirit of Material 3 Expressive: rounder, bigger
 * shapes, pill buttons, floating bars and springy focus where the corners
 * change shape. Everything is drawn with background/border (no graphicsLayer
 * scale, which crashed some TV GPUs); in the light mode the shapes are the
 * same but jump instead of spring.
 */
object Expressive {
    val Card = 28.dp
    val Panel = 24.dp
    val Pill = 999.dp

    /** Springs only with full effects (Settings → Leistung). */
    @Composable
    fun motion(): Boolean {
        val context = LocalContext.current
        return remember(context) { !DevicePerf.lightEffects(context) }
    }
}

/** Corner radius that springs between [rest] and [focus]. */
@Composable
fun expressiveCorner(focused: Boolean, rest: Dp, focus: Dp): Dp {
    val motion = Expressive.motion()
    val value by animateDpAsState(
        targetValue = if (focused) focus else rest,
        animationSpec = if (motion) spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "corner"
    )
    return value
}

/**
 * Focus for rows and chips: tonal fill, accent ring and a shape that gets
 * rounder (pill) when focused.
 */
@Composable
fun Modifier.expressiveFocus(
    focused: Boolean,
    selected: Boolean = false,
    rest: Dp = 14.dp,
    focus: Dp = 26.dp
): Modifier {
    val corner = expressiveCorner(focused, rest, focus)
    val shape = RoundedCornerShape(corner)
    return when {
        focused -> this.clip(shape).background(Az.FocusFill, shape).border(FocusRingWidth, Az.Accent, shape)
        selected -> this.clip(shape).background(Az.SelectedFill, shape)
        else -> this
    }
}

/** Pill button; focused it gets a squarer shape and a ring (expressive shape change). */
@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = null,
    primary: Boolean = true,
    enabled: Boolean = true,
    big: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val corner = expressiveCorner(focused, if (big) 32.dp else 24.dp, if (big) 18.dp else 14.dp)
    val shape = RoundedCornerShape(corner)
    val container = when {
        !enabled -> Az.Secondary
        primary -> Az.Accent
        focused -> Az.FocusFill
        else -> Az.Secondary
    }
    val content = if (primary && enabled) Color.White else Az.Text
    Row(
        modifier
            .heightIn(min = if (big) 60.dp else 48.dp)
            .clip(shape)
            .background(container, shape)
            .then(if (focused) Modifier.border(FocusRingWidth, if (primary) Color.White else Az.Accent, shape) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (big) 30.dp else 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
    ) {
        if (icon != null) Text(icon, color = content, fontSize = if (big) 22.sp else 18.sp)
        Text(tr(label), color = content, fontSize = if (big) 18.sp else 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Floating bar (toolbar / button group) with fully round ends. */
@Composable
fun FloatingToolbar(
    modifier: Modifier = Modifier,
    container: Color = Az.Surface.copy(alpha = 0.92f),
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier
            .background(container, RoundedCornerShape(Expressive.Pill))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        content = content
    )
}

/** Big rounded card; [container] tints it (e.g. a hint in accent or a live event in red). */
@Composable
fun ExpressiveCard(
    modifier: Modifier = Modifier,
    container: Color = Az.Surface,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier
            .background(container, RoundedCornerShape(Expressive.Card))
            .padding(18.dp),
        content = content
    )
}

/**
 * Loading indicator: a soft shape that turns and morphs between a circle and
 * a rounded star. Full effects use the original Material 3 Expressive
 * LoadingIndicator; light mode draws the cheaper own shape.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveLoading(modifier: Modifier = Modifier, color: Color = Az.Accent, size: Dp = 48.dp) {
    val motion = Expressive.motion()
    if (motion) {
        // The original Material 3 Expressive indicator (shape morphing).
        androidx.compose.material3.LoadingIndicator(modifier.size(size), color = color)
        return
    }
    // Light mode: own, cheaper turning shape.
    val t = rememberInfiniteTransition(label = "loading")
    val turn by t.animateFloat(0f, 360f, infiniteRepeatable(tween(if (motion) 2200 else 1400, easing = LinearEasing)), label = "turn")
    val morph by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "morph")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size * 0.8f)) {
            val r = this.size.minDimension / 2f
            val center = this.center
            val depth = if (motion) 0.06f + 0.12f * morph else 0.12f
            val lobes = 7
            val path = Path()
            val steps = 96
            for (i in 0..steps) {
                val a = 2.0 * PI * i / steps
                val rr = r * (1f - depth + depth * cos(lobes * a).toFloat())
                val x = center.x + rr * cos(a).toFloat()
                val y = center.y + rr * sin(a).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            rotate(turn, center) { drawPath(path, color) }
        }
    }
}
