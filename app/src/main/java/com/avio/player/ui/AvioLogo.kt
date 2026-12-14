package com.avio.player.ui

import com.avio.player.ui.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.avio.player.R

/** Brand font of rlim (SIL Open Font License, see assets/licenses). */
val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold)
)

/** Silver gradient of the wordmark. */
val AvioWordBrush = Brush.verticalGradient(listOf(Color.White, Color(0xFFC9CED6), Color(0xFF929BA6)))

/** "rlim" in Manrope SemiBold with the silver gradient. */
@Composable
fun AvioWordmark(modifier: Modifier = Modifier, size: TextUnit = 26.sp) {
    Text(
        tr("rlim"), modifier,
        style = TextStyle(brush = AvioWordBrush, fontFamily = Manrope, fontWeight = FontWeight.SemiBold,
            fontSize = size, letterSpacing = 0.04.em)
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

/** Brand icon (infinity + play) and wordmark; optionally with the claim underneath. */
@Composable
fun AvioLogo(modifier: Modifier = Modifier, size: TextUnit = 26.sp, showClaim: Boolean = false) {
    val icon = (size.value * 1.45f).dp
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.avio_icon),
            contentDescription = tr("rlim"),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(icon).clip(RoundedCornerShape((icon.value * 0.22f).dp))
        )
        Spacer(Modifier.width((size.value * 0.45f).dp))
        Column(verticalArrangement = Arrangement.spacedBy((-2).dp)) {
            AvioWordmark(size = size)
            if (showClaim) AvioClaim(size = (size.value * 0.3f).coerceAtLeast(9f).sp)
        }
    }
}
