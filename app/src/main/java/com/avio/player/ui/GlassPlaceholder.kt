package com.avio.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.ThemeSetting

/**
 * Glass surface for tiles without (or before) an image: a gradient tinted with the
 * accent that follows light/dark, a soft light from the top-left and a diagonal
 * reflection band. Draw it first and the image on top: if the image is missing or
 * fails to load, the tile still looks finished.
 */
fun Modifier.glassPlaceholder(): Modifier = this.drawWithCache {
    val dark = ThemeSetting.isDark
    val accent = Az.Accent
    val top = if (dark) lerp(Color(0xFF2E3742), accent, 0.16f) else lerp(Color(0xFFFFFFFF), accent, 0.10f)
    val bottom = if (dark) Color(0xFF161B22) else Color(0xFFDCE3EC)
    val body = Brush.verticalGradient(listOf(top, bottom))
    val light = Brush.linearGradient(
        0f to Color.White.copy(alpha = if (dark) 0.16f else 0.70f), 0.5f to Color.Transparent,
        start = Offset.Zero, end = Offset(size.width * 0.9f, size.height * 0.55f)
    )
    val band = Path().apply {
        moveTo(0f, size.height * 0.46f)
        lineTo(size.width, size.height * 0.20f)
        lineTo(size.width, size.height * 0.33f)
        lineTo(0f, size.height * 0.60f)
        close()
    }
    val bandBrush = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = if (dark) 0.07f else 0.35f), Color.White.copy(alpha = 0f)),
        startY = size.height * 0.2f, endY = size.height * 0.6f
    )
    val shade = Brush.verticalGradient(0.65f to Color.Transparent, 1f to Color.Black.copy(alpha = if (dark) 0.25f else 0.06f))
    onDrawBehind {
        drawRect(body)
        drawRect(light)
        drawPath(band, bandBrush)
        drawRect(shade)
    }
}

/** Glass placeholder with a symbol and the title, for posters that have no picture. */
@Composable
fun GlassPlaceholder(modifier: Modifier = Modifier, title: String? = null, icon: String? = "🎬") {
    Box(modifier.glassPlaceholder(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp)) {
            if (icon != null) Text(icon, fontSize = 26.sp, color = Az.Muted)
            if (!title.isNullOrBlank()) Text(
                title, color = Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                maxLines = 4, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
