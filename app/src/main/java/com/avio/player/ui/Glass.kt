package com.avio.player.ui

import android.os.Build
import androidx.compose.foundation.background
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

private fun glassStyle(): HazeStyle {
    val dark = ThemeSetting.isDark
    val tint = if (dark) Color(0xFF1C1C20) else Color(0xFFF4F4F6)
    return HazeStyle(
        backgroundColor = Az.Bg,
        tint = HazeTint(tint.copy(alpha = if (dark) 0.58f else 0.62f)),
        blurRadius = 30.dp,
        noiseFactor = 0f,
        fallbackTint = HazeTint(tint.copy(alpha = 0.97f))
    )
}

/** Panel over blurred content. [state] null: no blur source, the tinted fallback is used. */
fun Modifier.frostedPanel(state: HazeState?, shape: Shape, shadow: Boolean = true): Modifier {
    val dark = ThemeSetting.isDark
    val base = if (shadow) this.shadow(22.dp, shape, clip = false,
        ambientColor = Color.Black.copy(alpha = 0.55f), spotColor = Color.Black.copy(alpha = 0.55f)) else this
    val body = if (state != null) base.clip(shape).hazeEffect(state, glassStyle())
        else base.clip(shape).background(if (dark) Color(0xFF1C1C20).copy(alpha = 0.97f) else Color(0xFFF4F4F6).copy(alpha = 0.97f), shape)
    return body.border(0.8.dp, if (dark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.08f), shape)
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
