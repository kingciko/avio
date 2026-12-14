package com.avio.player.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.drawBehind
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
        HazeState(initialBlurEnabled = Build.VERSION.SDK_INT >= 31 && !DevicePerf.lightEffects(context))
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

private fun Modifier.glassShadow(shape: Shape, elevation: Dp): Modifier =
    if (elevation <= 0.dp) this else shadow(elevation, shape, clip = false,
        ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))

private fun Modifier.glassRim(shape: Shape): Modifier =
    border(0.8.dp, if (ThemeSetting.isDark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.08f), shape)

/**
 * Panel that floats over the content (side bar, settings sheet): blurs everything
 * behind it. Without blur it is nearly opaque, so text behind never shows through.
 */
fun Modifier.frostedPanel(state: HazeState?, shape: Shape, shadow: Boolean = true): Modifier {
    val base = glassShadow(shape, if (shadow) 22.dp else 0.dp).clip(shape)
    val body = if (state != null) base.hazeEffect(state, glassStyle(0.97f))
        else base.background(glassTint(ThemeSetting.isDark).copy(alpha = 0.97f), shape)
    return body.glassRim(shape)
}

/**
 * Glass for every other layer (lists, cards, dialogs, sheets): frosted and see-through,
 * the blurred backdrop shines through. Without blur a translucent tint is used.
 */
fun Modifier.glassSurface(shape: Shape, elevation: Dp = 12.dp): Modifier {
    val dark = ThemeSetting.isDark
    val state = GlassRoot.state
    val base = glassShadow(shape, elevation).clip(shape)
    val body = if (state != null) base.hazeEffect(state, glassStyle(if (dark) 0.78f else 0.82f, if (dark) 0.50f else 0.55f)) {
        // Only the backdrop, never the content layer this panel itself sits in.
        canDrawArea = { it.zIndex < 0.5f }
    } else base.background(glassTint(dark).copy(alpha = if (dark) 0.78f else 0.82f), shape)
    return body
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = if (dark) 0.05f else 0.3f), 0.45f to Color.Transparent), shape)
        .glassRim(shape)
}

/**
 * Coloured glass for accent buttons: the blurred backdrop shines through an accent tint,
 * with a light top sheen and a bright hairline rim.
 */
fun Modifier.accentGlass(shape: Shape, color: Color = Az.Accent, elevation: Dp = 0.dp): Modifier {
    val state = GlassRoot.state
    val base = glassShadow(shape, elevation).clip(shape)
    val body = if (state != null) base.hazeEffect(state, HazeStyle(
        backgroundColor = Az.Bg,
        tint = HazeTint(color.copy(alpha = 0.62f)),
        blurRadius = 24.dp,
        noiseFactor = 0f,
        fallbackTint = HazeTint(color.copy(alpha = 0.82f))
    )) { canDrawArea = { it.zIndex < 0.5f } } else base.background(color.copy(alpha = 0.82f), shape)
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
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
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
 * Ambient backdrop behind the glass: soft colour light (accent and two calm hues) on the
 * app background, so the frosted panels have something to blur. Static, drawn once.
 */
@Composable
fun AmbientBackdrop(modifier: Modifier = Modifier) {
    val dark = ThemeSetting.isDark
    val accent = Az.Accent
    val bg = Az.Bg
    Box(modifier.background(bg).drawBehind {
        val a = if (dark) 0.42f else 0.28f
        fun blob(color: Color, cx: Float, cy: Float, r: Float) = drawRect(
            Brush.radialGradient(listOf(color.copy(alpha = a), color.copy(alpha = 0f)),
                center = Offset(size.width * cx, size.height * cy), radius = size.maxDimension * r)
        )
        blob(accent, 0.12f, 0.08f, 0.55f)
        blob(Color(0xFF1E6FD0), 0.92f, 0.22f, 0.5f)
        blob(Color(0xFFA3214A), 0.62f, 1.0f, 0.55f)
        blob(Color(0xFF12807A), 0.05f, 0.95f, 0.4f)
    })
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
