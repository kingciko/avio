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
    val panel = Color(0xFF0B1220).copy(alpha = 0.82f)
    Column(
        modifier
            .width(320.dp)
            .background(panel, RoundedCornerShape(28.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(header, color = Az.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        Arrow("▲", onUp)
        WheelRow(prev, center = false, onClick = onUp)
        WheelRow(current, center = true, onClick = onSelect)
        WheelRow(next, center = false, onClick = onDown)
        Arrow("▼", onDown)
        Text(
            if (groupsMode) "‹ " + tr("Sender") else tr("Gruppen") + " ›",
            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(50))
                .clickable(onClick = onToggleGroups)
                .padding(horizontal = 16.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun Arrow(symbol: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(26.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
    }
}

@Composable
private fun WheelRow(entry: WheelEntry?, center: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(if (center) 22.dp else 18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(if (center) 64.dp else 50.dp)
            .then(
                if (center) Modifier.background(Az.Accent.copy(alpha = 0.22f), shape).border(2.dp, Az.Accent, shape)
                else Modifier.background(Color.White.copy(alpha = 0.05f), shape)
            )
            .clickable(enabled = entry != null, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (entry == null) return@Row
        val alpha = if (center) 1f else 0.6f
        entry.number?.let {
            Text(it, color = Az.Cyan.copy(alpha = alpha), fontSize = if (center) 16.sp else 13.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.width(38.dp))
        }
        if (entry.logo != null) {
            Box(
                Modifier.size(if (center) 44.dp else 34.dp)
                    .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp)).padding(4.dp),
                contentAlignment = Alignment.Center
            ) { NetImage(entry.logo, Modifier.size(if (center) 36.dp else 26.dp)) }
            Spacer(Modifier.width(10.dp))
        }
        Text(entry.title, color = Color.White.copy(alpha = alpha), fontSize = if (center) 16.sp else 13.sp,
            fontWeight = if (center) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
