package com.azeyn.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Plain AZEYN wordmark: the "A" glows in the accent colour, the rest is
 * white, "PLAYER" sits small and spaced underneath. Follows the colour chosen
 * in the settings.
 */
@Composable
fun AzeynLogo(modifier: Modifier = Modifier, size: TextUnit = 26.sp, showPlayer: Boolean = true) {
    val accent = Az.Cyan
    val glow = TextStyle(shadow = Shadow(accent.copy(alpha = 0.9f), blurRadius = size.value * 0.9f))
    Column(modifier, horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy((-2).dp)) {
        Row {
            Text("A", color = accent, fontSize = size, fontWeight = FontWeight.Black, letterSpacing = 0.12.em, style = glow)
            Text("ZEYN", color = Color.White, fontSize = size, fontWeight = FontWeight.Black, letterSpacing = 0.12.em)
        }
        if (showPlayer) {
            Text("PLAYER", color = Color.White.copy(alpha = 0.6f), fontSize = (size.value * 0.34f).sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = 0.55.em)
        }
    }
}

/** Collapsed menu: only the glowing "A". */
@Composable
fun AzeynMonogram(modifier: Modifier = Modifier) {
    val accent = Az.Cyan
    Box(modifier.size(44.dp), contentAlignment = Alignment.Center) {
        Text(
            "A", color = accent, fontSize = 30.sp, fontWeight = FontWeight.Black,
            style = TextStyle(shadow = Shadow(accent, blurRadius = 26f))
        )
    }
}
