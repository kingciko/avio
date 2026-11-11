package com.azeyn.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

object Az {
    val Bg = Color(0xFF080B14)
    val Surface = Color(0xFF111827)
    val Elevated = Color(0xFF182238)
    val Cyan = Color(0xFF00D4FF)
    val Violet = Color(0xFF7A00FF)
    val Muted = Color(0xFFAAB4C8)
    val Error = Color(0xFFFF5577)
}

/**
 * A full-width row that can be reached with the remote. It turns violet while
 * focused; [onFocused] fires once each time focus arrives.
 */
@Composable
fun FocusRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onFocused: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> Az.Violet
        selected -> Az.Violet.copy(alpha = 0.25f)
        else -> Color.Transparent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .onFocusChanged { state ->
                val now = state.isFocused
                if (now && !focused) onFocused?.invoke()
                focused = now
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** Channel logo or cover, cached on disk by the image loader. Shows a TV glyph when missing. */
@Composable
fun NetImage(url: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Fit) {
    if (url.isNullOrBlank()) {
        Box(modifier, contentAlignment = Alignment.Center) { Text("▣", color = Az.Muted, fontSize = 18.sp) }
    } else {
        AsyncImage(model = url, contentDescription = null, modifier = modifier, contentScale = contentScale)
    }
}
