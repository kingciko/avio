package com.avio.player.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.avio.player.data.ThemeSetting
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * Frosted glass (UHF / tvOS style): what lies behind a panel is blurred and
 * tinted, with a fine light rim and a soft shadow. Real blur needs Android 12;
 * older or weak devices get a nearly opaque tint instead, so text behind never
 * shows through.
 */
@Composable
fun rememberGlassState(): HazeState {
    val context = LocalContext.current
    return remember {
        HazeState(initialBlurEnabled = GlassPerf.liveBlur(context))
    }
}

/**
 * How much the glass may cost. Live blur (RenderEffect, re-rendered every frame) is used
 * only for the floating side bar / nav bar, which lie over moving content. Every other
 * pane only lies over the static backdrop or the film art, so it draws its cut-out of
 * the small pre-blurred copy instead: the same look for the cost of one picture.
 */
object GlassPerf {
    /** Live blur for the floating bar: Android 12+, not on weak devices, not on TV boxes unless "Volle Effekte". */
    fun liveBlur(context: android.content.Context): Boolean = Build.VERSION.SDK_INT >= 31 && when (DevicePerf.mode) {
        PerfMode.FULL -> true
        PerfMode.LITE -> false
        PerfMode.AUTO -> !DevicePerf.detectedLow(context) && !isTvDevice(context)
    }
    /** Soft drop shadows under every card are skipped on TV boxes and weak devices (the 3D rim stays). */
    @Volatile var shadows = true
    fun init(context: android.content.Context) {
        shadows = DevicePerf.mode == PerfMode.FULL || (!DevicePerf.lightEffects(context) && !isTvDevice(context))
    }
}

/** Layers the app blurs: the backdrop (wallpaper / ambient colours) and the content area. */
object GlassRoot {
    /** Set by the main screen; panels anywhere in the app blur the backdrop through it. */
    var state: HazeState? = null
    const val BACKDROP = 0f
    const val CONTENT = 1f
}

private fun glassTint(dark: Boolean) = if (dark) Color(0xFF1C1C20) else Color(0xFFF4F4F6)

private fun glassStyle(fallbackAlpha: Float, alpha: Float? = null): HazeStyle {
    val dark = ThemeSetting.isDark
    val tint = glassTint(dark)
    return HazeStyle(
        backgroundColor = Az.Bg,
        tint = HazeTint(tint.copy(alpha = alpha ?: if (dark) 0.58f else 0.62f)),
        blurRadius = 30.dp,
        noiseFactor = 0f,
        fallbackTint = HazeTint(tint.copy(alpha = fallbackAlpha))
    )
}

private fun Modifier.glassShadow(shape: Shape, elevation: Dp, always: Boolean = false): Modifier =
    if (elevation <= 0.dp || (!always && !GlassPerf.shadows)) this else shadow(elevation, shape, clip = false,
        ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))

private fun Modifier.glassRim(shape: Shape): Modifier =
    border(0.8.dp, if (ThemeSetting.isDark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.08f), shape)

/**
 * Panel that floats over the content (side bar, settings sheet): blurs everything
 * behind it. Without blur it is nearly opaque, so text behind never shows through.
 */
fun Modifier.frostedPanel(state: HazeState?, shape: Shape, shadow: Boolean = true): Modifier {
    val dark = ThemeSetting.isDark
    val base = glassShadow(shape, if (shadow) 22.dp else 0.dp, always = true).clip(shape)
    val body = when {
        state != null && state.blurEnabled -> base.hazeEffect(state, glassStyle(0.97f))
        // No live blur: the blurred backdrop copy covers what lies behind, so it still looks like
        // frosted glass (and text behind never shows through).
        BackdropCopy.bitmap != null -> base.backdropCopy().background(glassTint(dark).copy(alpha = if (dark) 0.5f else 0.55f), shape)
        else -> base.background(glassTint(dark).copy(alpha = 0.97f), shape)
    }
    return body.glassSheen(shape).glassRim3d(shape)
}

/** Light falling on the glass from above: a soft sheen on the upper part. */
private fun Modifier.glassSheen(shape: Shape): Modifier = background(
    Brush.verticalGradient(0f to Color.White.copy(alpha = if (ThemeSetting.isDark) 0.09f else 0.35f), 0.35f to Color.Transparent), shape)

/** Rim that is brighter on top than below, so the panel reads as a raised pane. */
private fun Modifier.glassRim3d(shape: Shape): Modifier {
    val dark = ThemeSetting.isDark
    return border(1.dp, Brush.verticalGradient(listOf(
        Color.White.copy(alpha = if (dark) 0.30f else 0.9f),
        Color.White.copy(alpha = if (dark) 0.08f else 0.4f),
        Color.Black.copy(alpha = if (dark) 0.25f else 0.08f)
    )), shape)
}

/**
 * Poster under 3D glass: a diagonal sheen across the upper left, a faint shade at the bottom
 * and a rim bright on top, darker below, as if the picture lay behind a pane of glass.
 */
fun Modifier.posterGlass(shape: Shape, strength: Float = 1f): Modifier = this
    .glassRim3d(shape)
    .drawWithContent {
        drawContent()
        val k = strength
        // Glare across the upper left with a crisp edge, like light on a glass pane.
        drawRect(Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.34f * k),
            0.30f to Color.White.copy(alpha = 0.10f * k),
            0.31f to Color.White.copy(alpha = 0.03f * k),
            0.55f to Color.Transparent,
            start = Offset.Zero, end = Offset(size.width, size.height)
        ))
        // Thin bright edge at the top, soft shade at the bottom: depth.
        drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.18f * k), 0.06f to Color.Transparent))
        drawRect(Brush.verticalGradient(0.7f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.28f * k)))
    }

/** Control inside a glass panel: only a fine contour, the inside stays the panel's glass. */
fun Modifier.glassOutline(shape: Shape): Modifier = border(1.dp, Az.Outline, shape)

/**
 * Glass for every other layer (lists, cards, dialogs, sheets): frosted and see-through,
 * the blurred backdrop shines through. Without blur a translucent tint is used.
 */
fun Modifier.glassSurface(shape: Shape, elevation: Dp = 12.dp): Modifier {
    val dark = ThemeSetting.isDark
    val base = glassShadow(shape, elevation).clip(shape)
    val copy = BackdropCopy.bitmap != null
    // Pre-blurred backdrop copy (see GlassPerf): no live blur per card.
    val body = if (copy) base.backdropCopy().background(glassTint(dark).copy(alpha = if (dark) 0.50f else 0.55f), shape)
    else base.background(glassTint(dark).copy(alpha = if (dark) 0.78f else 0.82f), shape)
    return body
        .glassSheen(shape)
        .glassRim3d(shape)
}

/**
 * Coloured glass for accent buttons: the blurred backdrop shines through an accent tint,
 * with a light top sheen and a bright hairline rim.
 */
fun Modifier.accentGlass(shape: Shape, color: Color = Az.Accent, elevation: Dp = 0.dp): Modifier {
    val base = glassShadow(shape, elevation).clip(shape)
    val body = if (BackdropCopy.bitmap != null) base.backdropCopy().background(color.copy(alpha = 0.5f), shape)
    else base.background(color.copy(alpha = 0.82f), shape)
    return body
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.22f), 0.5f to Color.Transparent), shape)
        .border(0.8.dp, Color.White.copy(alpha = 0.35f), shape)
}

/** Material button drawn as accent glass (same arguments as Button). */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") colors: androidx.compose.material3.ButtonColors? = null,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    androidx.compose.material3.Button(
        onClick = onClick,
        modifier = modifier.then(if (enabled) Modifier.accentGlass(shape) else Modifier.glassSurface(shape, 0.dp)),
        enabled = enabled,
        shape = shape,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = Color.Transparent, contentColor = Color.White,
            disabledContainerColor = Color.Transparent, disabledContentColor = Az.Muted
        ),
        content = content
    )
}

/**
 * Frosted veil for the home banner: the picture behind blurs on the left (behind the
 * title) and turns clear towards the right, with a theme tint for legibility.
 */
fun Modifier.heroFrost(phone: Boolean, solidAt: Float? = null, clearAt: Float? = null, endTint: Float = 0.08f): Modifier {
    val dark = ThemeSetting.isDark
    val tint = glassTint(dark)
    val solid = solidAt ?: if (phone) 0.62f else 0.42f
    val clear = clearAt ?: if (phone) 0.95f else 0.72f
    val frosted = if (BackdropCopy.bitmap != null) fadingBackdropCopy(solid, clear) else this
    return frosted.background(Brush.horizontalGradient(
        0f to tint.copy(alpha = if (dark) 0.66f else 0.7f),
        solid to tint.copy(alpha = if (dark) 0.5f else 0.55f),
        clear to tint.copy(alpha = endTint),
        1f to Color.Transparent
    ))
}

/**
 * Ambient backdrop behind the glass: soft colour light (accent and two calm hues) on the
 * app background, so the frosted panels have something to blur. Static, drawn once.
 */
@Composable
fun AmbientBackdrop(modifier: Modifier = Modifier) {
    val dark = ThemeSetting.isDark
    val accent = Az.Accent
    Box(modifier.background(Az.Bg).drawBehind { with(BackdropCopy) { drawAmbient(dark, accent) } })
}

/** Inside a Dialog: blur the screen behind the dialog window (Android 12+, if the device allows it). */
@Composable
fun DialogBlur(radius: Int = 48) {
    if (Build.VERSION.SDK_INT < 31) return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        runCatching {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = radius }
            window.setDimAmount(0.35f)
        }
    }
}
