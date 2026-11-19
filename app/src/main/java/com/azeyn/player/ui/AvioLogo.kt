package com.azeyn.player.ui

import com.azeyn.player.ui.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.azeyn.player.R

/** Brand font of AVIO (SIL Open Font License, see assets/licenses). */
val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold)
)

/** Text font of the glass design: TeX Gyre Heros, a free Helvetica-style typeface (GUST Font License). */
val Heros = FontFamily(
    Font(R.font.heros_regular, FontWeight.Normal),
    Font(R.font.heros_regular, FontWeight.Medium),
    Font(R.font.heros_bold, FontWeight.SemiBold),
    Font(R.font.heros_bold, FontWeight.Bold)
)

/** Tall clock numerals (Antonio Light, SIL Open Font License), as in tvOS-style launchers. */
val Antonio = FontFamily(Font(R.font.antonio_light, FontWeight.Light), Font(R.font.antonio_light, FontWeight.Normal))

/** Clock and date on the start screen (Bebas Neue by Dharma Type, SIL Open Font License). */
val BebasNeue = FontFamily(Font(R.font.bebas_neue, FontWeight.Normal))

/** Large display numerals of the clock (Inter Display, SIL Open Font License). */
val InterDisplay = FontFamily(
    Font(R.font.inter_display_medium, FontWeight.Medium),
    Font(R.font.inter_display_semibold, FontWeight.SemiBold)
)

/** Text font of the glass design (Inter, SIL Open Font License): close to the iOS system font. */
val Inter = FontFamily(
    Font(R.font.inter_medium, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_bold, FontWeight.ExtraBold)
)

/** Material typography of the glass design: Inter everywhere. */
fun interTypography(): androidx.compose.material3.Typography {
    val t = androidx.compose.material3.Typography()
    // Inter everywhere (like tvOS-style launchers); the clock uses Antonio.
    fun androidx.compose.ui.text.TextStyle.inter(w: FontWeight) = copy(fontFamily = Inter, fontWeight = w)
    return androidx.compose.material3.Typography(
        displayLarge = t.displayLarge.inter(FontWeight.Bold), displayMedium = t.displayMedium.inter(FontWeight.Bold),
        displaySmall = t.displaySmall.inter(FontWeight.Bold), headlineLarge = t.headlineLarge.inter(FontWeight.Bold),
        headlineMedium = t.headlineMedium.inter(FontWeight.Bold), headlineSmall = t.headlineSmall.inter(FontWeight.Bold),
        titleLarge = t.titleLarge.inter(FontWeight.SemiBold), titleMedium = t.titleMedium.inter(FontWeight.SemiBold),
        titleSmall = t.titleSmall.inter(FontWeight.SemiBold), bodyLarge = t.bodyLarge.inter(FontWeight.Medium),
        bodyMedium = t.bodyMedium.inter(FontWeight.Medium), bodySmall = t.bodySmall.inter(FontWeight.Medium),
        labelLarge = t.labelLarge.inter(FontWeight.SemiBold), labelMedium = t.labelMedium.inter(FontWeight.SemiBold),
        labelSmall = t.labelSmall.inter(FontWeight.SemiBold)
    )
}

/** The five stripes of the AVIO play mark, outside to inside (viewBox 420 x 420). */
internal val SYMBOL_PATHS = listOf(
    "M 115,64 C 132,48 158,48 178,60 L 316,140 C 340,154 354,179 354,207 C 354,235 340,260 316,274 L 178,354 C 158,366 132,366 115,350 C 96,336 86,315 86,292 L 86,122 C 86,99 96,78 115,64 Z",
    "M 128,88 C 143,78 160,78 176,88 L 298,158 C 317,169 328,187 328,207 C 328,227 317,245 298,256 L 176,326 C 160,336 143,336 128,326 C 113,315 104,298 104,280 L 104,134 C 104,116 113,99 128,88 Z",
    "M 141,111 C 153,103 167,103 180,111 L 280,169 C 295,178 304,192 304,207 C 304,222 295,236 280,245 L 180,303 C 167,311 153,311 141,303 C 129,295 122,282 122,267 L 122,147 C 122,132 129,119 141,111 Z",
    "M 154,134 C 164,128 175,128 185,134 L 262,179 C 274,186 281,196 281,207 C 281,218 274,228 262,235 L 185,280 C 175,286 164,286 154,280 C 144,274 138,264 138,252 L 138,162 C 138,150 144,140 154,134 Z",
    "M 167,157 C 175,153 184,153 192,158 L 244,188 C 253,193 258,199 258,207 C 258,215 253,221 244,226 L 192,256 C 184,261 175,261 167,257 C 159,252 154,244 154,235 L 154,179 C 154,170 159,162 167,157 Z"
)

/** Box of the mark inside its 420 x 420 view box, with room for the stroke. */
internal const val MARK_LEFT = 80f
internal const val MARK_TOP = 42f
internal const val MARK_SIZE = 330f

internal val MetalBrush = Brush.linearGradient(
    0f to Color(0xFFF5F7FA), 0.45f to Color(0xFFAEB6C0), 0.75f to Color(0xFF737C87), 1f to Color(0xFFE5E9EE),
    start = Offset(MARK_LEFT, MARK_TOP), end = Offset(MARK_LEFT + MARK_SIZE, MARK_TOP + MARK_SIZE)
)

/** Silver gradient of the AVIO wordmark. */
val AvioWordBrush = Brush.verticalGradient(listOf(Color.White, Color(0xFFC9CED6), Color(0xFF929BA6)))

/**
 * AVIO play mark. Stripes 1, 3 and 5 follow the accent colour chosen in the
 * settings, stripes 2 and 4 stay silver. [visible] (0..5) lets the intro
 * draw the stripes one after another.
 */
@Composable
fun AvioSymbol(modifier: Modifier = Modifier, size: Dp = 40.dp, accent: Color = Az.Cyan, visible: Float = 5f) {
    val paths = remember { SYMBOL_PATHS.map { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / MARK_SIZE
        scale(s, s, pivot = Offset.Zero) {
            translate(-MARK_LEFT, -MARK_TOP) {
                paths.forEachIndexed { i, path ->
                    val a = (visible - i).coerceIn(0f, 1f)
                    if (a <= 0f) return@forEachIndexed
                    val stroke = Stroke(width = 8.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    if (i % 2 == 0) drawPath(path, accent, alpha = a, style = stroke)
                    else drawPath(path, MetalBrush, alpha = a, style = stroke)
                }
            }
        }
    }
}

/** "AVIO" in Manrope SemiBold with the silver gradient. */
@Composable
fun AvioWordmark(modifier: Modifier = Modifier, size: TextUnit = 26.sp) {
    Text(
        tr("AVIO"), modifier,
        style = TextStyle(brush = AvioWordBrush, fontFamily = Manrope, fontWeight = FontWeight.SemiBold,
            fontSize = size, letterSpacing = 0.12.em)
    )
}

/** Claim under the wordmark: "ONE PLAYER. ALL ENTERTAINMENT." with accent dashes. */
@Composable
fun AvioClaim(modifier: Modifier = Modifier, size: TextUnit = 11.sp, color: Color = Color(0xFFAAB2BD)) {
    Text(
        tr("ONE PLAYER. ALL ENTERTAINMENT."), modifier,
        color = color, fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = size, letterSpacing = 0.22.em,
        maxLines = 1
    )
}

/** Mark and wordmark side by side; optionally with the claim underneath. */
@Composable
fun AvioLogo(modifier: Modifier = Modifier, size: TextUnit = 26.sp, showClaim: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AvioSymbol(size = (size.value * 1.45f).dp)
        Spacer(Modifier.width((size.value * 0.45f).dp))
        Column(verticalArrangement = Arrangement.spacedBy((-2).dp)) {
            AvioWordmark(size = size)
            if (showClaim) AvioClaim(size = (size.value * 0.3f).coerceAtLeast(9f).sp)
        }
    }
}
