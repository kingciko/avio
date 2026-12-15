package com.avio.player.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.AccentSetting
import com.avio.player.data.ThemeSetting

/** Design tokens: radii on an 8px grid. */
object AzRadii {
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    // Rounded cards; buttons and chips with rounded corners (no pills).
    val card = 28.dp
    val button = 14.dp
    val poster = 18.dp
    val dialog = 28.dp
    val chip = 14.dp
}

/** Spacing on an 8px grid. */
object AzSpace {
    val xs = 4.dp
    val sm = 8.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    val xxl = 48.dp
}

data class AzShapes(
    val card: RoundedCornerShape = RoundedCornerShape(AzRadii.card),
    val button: RoundedCornerShape = RoundedCornerShape(AzRadii.button),
    val poster: RoundedCornerShape = RoundedCornerShape(AzRadii.poster),
    val dialog: RoundedCornerShape = RoundedCornerShape(AzRadii.dialog),
    val chip: RoundedCornerShape = RoundedCornerShape(AzRadii.chip),
    val field: RoundedCornerShape = RoundedCornerShape(AzRadii.sm)
)

val LocalAzShapes = staticCompositionLocalOf { AzShapes() }

/** Typography for the chosen UI font. Manrope is the default via [FontSetting]. */
fun azTypography(font: FontFamily) = Typography(
    displayLarge = TextStyle(fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 48.sp),
    headlineLarge = TextStyle(fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineMedium = TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = font, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = font, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = font, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)
)

@Composable
fun IptvTheme(content: @Composable () -> Unit) {
    // Read reactive settings so theme/accent changes recompose immediately.
    val dark = ThemeSetting.isDark
    val accent = AccentSetting.color
    val font = FontSetting.current.family
    val scheme = if (dark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = accent,
            onSecondary = Color.White,
            background = Az.Bg,
            onBackground = Az.Text,
            surface = Az.Surface,
            onSurface = Az.Text,
            surfaceVariant = Az.Secondary,
            onSurfaceVariant = Az.Muted,
            error = Az.Error,
            outline = Az.Secondary
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = accent,
            onSecondary = Color.White,
            background = Az.Bg,
            onBackground = Az.Text,
            surface = Az.Surface,
            onSurface = Az.Text,
            surfaceVariant = Az.Secondary,
            onSurfaceVariant = Az.Muted,
            error = Az.Error,
            outline = Az.Secondary
        )
    }
    CompositionLocalProvider(LocalAzShapes provides AzShapes()) {
        MaterialTheme(colorScheme = scheme, typography = azTypography(font), content = content)
    }
}

val MaterialTheme.azShapes: AzShapes
    @Composable
    @ReadOnlyComposable
    get() = LocalAzShapes.current

@Suppress("UNUSED_PARAMETER")
@Composable
fun rememberIsDarkTheme(ignoreSystem: Boolean = true): Boolean {
    // Appearance is always user-chosen; system theme is ignored by design.
    if (!ignoreSystem) isSystemInDarkTheme()
    return ThemeSetting.isDark
}

/** Focus ring thickness for remote navigation. */
/** Focus: a fine light rim plus a soft shadow, as if the element floats. */
val FocusRingWidth: Dp = 1.dp
