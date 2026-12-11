package com.avio.player.ui.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.ui.Az
import com.avio.player.ui.NetImage
import com.avio.player.ui.tr

/** One row of the channel wheel: a channel (number + logo) or a group. */
data class WheelEntry(val number: String?, val title: String, val logo: String?)

/**
 * Channel wheel in the live player: ▲ previous, the selected entry in the middle,
 * ▼ next. Up/down only turn the wheel; OK (or a tap on the middle) switches.
 * Right/the pill opens the groups; inside a group the wheel shows its channels.
 * Not focusable itself: the player screen handles the keys.
 */
@Composable
fun ChannelWheel(
    header: String,
    prev: WheelEntry?,
    current: WheelEntry?,
    next: WheelEntry?,
    groupsMode: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onSelect: () -> Unit,
    onToggleGroups: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Transparent: only the rows have a dark glass; prev/next are smaller (depth effect).
    Column(
        modifier.width(330.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OutlinedText(header, style = shadowed(13.sp, Az.Cyan, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Chevron(up = true, onClick = onUp)
        WheelRow(prev, center = false, groupsMode = groupsMode, onClick = onUp, onArrow = null)
        WheelRow(current, center = true, groupsMode = groupsMode, onClick = onSelect, onArrow = onToggleGroups)
        WheelRow(next, center = false, groupsMode = groupsMode, onClick = onDown, onArrow = null)
        Chevron(up = false, onClick = onDown)
    }
}

private fun shadowed(size: androidx.compose.ui.unit.TextUnit, color: Color, weight: FontWeight = FontWeight.Normal) =
    androidx.compose.ui.text.TextStyle(
        color = color, fontSize = size, fontWeight = weight,
    )

/** Text with a strong dark shadow (wide glow + tight drop), readable on bright pictures without any background. */
@Composable
private fun OutlinedText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis
) {
    Box(modifier) {
        Text(text, maxLines = maxLines, overflow = overflow, style = style.copy(
            shadow = androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset.Zero, 22f)
        ))
        Text(text, maxLines = maxLines, overflow = overflow, style = style.copy(
            shadow = androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(0f, 3f), 8f)
        ))
    }
}

/** Thick chevron (up/down/left/right) with a strong shadow so it shows on bright pictures. */
@Composable
private fun ChevronShape(direction: Int, modifier: Modifier, color: Color = Color.White) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = minOf(w, h) * 0.2f
        val m = stroke / 2f
        val path = androidx.compose.ui.graphics.Path().apply {
            when (direction) {
                0 -> { moveTo(m, h - m); lineTo(w / 2f, m); lineTo(w - m, h - m) }       // up
                1 -> { moveTo(m, m); lineTo(w / 2f, h - m); lineTo(w - m, m) }           // down
                2 -> { moveTo(m, m); lineTo(w - m, h / 2f); lineTo(m, h - m) }           // right
                else -> { moveTo(w - m, m); lineTo(m, h / 2f); lineTo(w - m, h - m) }    // left
            }
        }
        val cap = androidx.compose.ui.graphics.StrokeCap.Round
        val join = androidx.compose.ui.graphics.StrokeJoin.Round
        // Soft, strong shadow: a few wider, faint strokes below the arrow.
        for ((extra, a) in listOf(22f to 0.10f, 14f to 0.16f, 8f to 0.24f, 3f to 0.35f)) {
            translate(top = 3f) {
                drawPath(path, Color.Black.copy(alpha = a), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke + extra, cap = cap, join = join))
            }
        }
        drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = cap, join = join))
    }
}

@Composable
private fun Chevron(up: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.width(120.dp).height(40.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        ChevronShape(if (up) 0 else 1, Modifier.width(52.dp).height(24.dp))
    }
}

@Composable
private fun WheelRow(entry: WheelEntry?, center: Boolean, groupsMode: Boolean, onClick: () -> Unit, onArrow: (() -> Unit)?) {
    val shape = RoundedCornerShape(if (center) 26.dp else 20.dp)
    Row(
        Modifier
            // Neighbours narrower and lower: looks like they turn away (no 3D layer, TV-safe).
            .fillMaxWidth(if (center) 1f else 0.86f)
            .height(if (center) 72.dp else 50.dp)
            .then(
                // No background at all; only a thin frame marks the middle.
                if (center) Modifier.border(2.dp, Az.Accent.copy(alpha = 0.8f), shape)
                else Modifier
            )
            .clickable(enabled = entry != null, onClick = onClick)
            .padding(start = 12.dp, end = if (center) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (entry == null) return@Row
        val alpha = if (center) 1f else 0.7f
        if (center && groupsMode && onArrow != null) {
            // Back to the channels.
            Box(Modifier.size(40.dp).clickable(onClick = onArrow), contentAlignment = Alignment.Center) {
                ChevronShape(3, Modifier.width(16.dp).height(28.dp))
            }
        }
        entry.number?.let {
            OutlinedText(it, style = shadowed(if (center) 17.sp else 12.sp, Az.Cyan.copy(alpha = alpha), FontWeight.SemiBold),
                modifier = Modifier.width(if (center) 40.dp else 32.dp))
        }
        if (entry.logo != null) {
            Box(
                Modifier.size(if (center) 50.dp else 32.dp)
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) { NetImage(entry.logo, Modifier.size(if (center) 42.dp else 24.dp)) }
            Spacer(Modifier.width(10.dp))
        }
        OutlinedText(entry.title, style = shadowed(if (center) 18.sp else 12.sp, Color.White.copy(alpha = if (center) 1f else 0.85f),
            if (center) FontWeight.Bold else FontWeight.Normal),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (center && onArrow != null) {
            // Right arrow: open the groups (in the groups: open this group).
            Box(Modifier.size(48.dp).clickable(onClick = if (groupsMode) onClick else onArrow), contentAlignment = Alignment.Center) {
                ChevronShape(2, Modifier.width(20.dp).height(34.dp))
            }
        }
    }
}

