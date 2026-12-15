package com.avio.player.ui.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.EpgProgram
import com.avio.player.data.LiveCatalog
import com.avio.player.data.LiveChannel
import com.avio.player.data.Reminder
import com.avio.player.data.Reminders
import com.avio.player.data.displayLogo
import com.avio.player.ui.Az
import com.avio.player.ui.NetImage
import com.avio.player.ui.tr
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MinuteWidth = 5.dp
private val ChannelColumnWide = 240.dp
private val ChannelColumnPhone = 132.dp
private val RowHeight = 64.dp
private const val HOURS = 6
private const val HALF_HOUR = 30 * 60_000L

/**
 * Programme guide as a grid: channels below each other, time side by side
 * (from half an hour ago, six hours ahead). OK on a running programme plays
 * the channel, on a past one with catch-up plays the recording, on a coming
 * one sets a reminder. All rows scroll together.
 */
@Composable
fun EpgGridScreen(
    catalog: LiveCatalog,
    channels: List<LiveChannel>,
    startIndex: Int,
    onPlay: (Int) -> Unit,
    onCatchup: (LiveChannel, EpgProgram) -> Unit,
    onClose: () -> Unit
) {
    val phone = com.avio.player.ui.isPhone(androidx.compose.ui.platform.LocalContext.current)
    val ChannelColumn = if (phone) ChannelColumnPhone else ChannelColumnWide
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val from = remember { System.currentTimeMillis().let { it - it % HALF_HOUR - HALF_HOUR } }
    val until = from + HOURS * 60 * 60_000L
    val totalWidth = MinuteWidth * ((until - from) / 60_000L).toInt()
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val first = remember { FocusRequester() }
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    LaunchedEffect(Unit) {
        // Start with "now" a little right of the channel column.
        delay(150)
        runCatching { first.requestFocus() }
    }
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(30_000); value = System.currentTimeMillis() } }
    fun x(ms: Long): Dp = MinuteWidth * (((ms.coerceIn(from, until) - from) / 60_000L).toInt())

    Column(Modifier.fillMaxSize().background(Az.Bg).padding(horizontal = 24.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("TV-Programm"), color = Az.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(14.dp))
            Text(SimpleDateFormat("EEEE, d. MMMM", Locale.getDefault()).format(Date(now)), color = Az.Muted, fontSize = 14.sp)
        }
        Spacer(Modifier.height(10.dp))
        // Time axis.
        Row(Modifier.fillMaxWidth().height(26.dp)) {
            Spacer(Modifier.width(ChannelColumn))
            Box(Modifier.weight(1f).horizontalScroll(scroll, enabled = false)) {
                Box(Modifier.width(totalWidth).fillMaxHeight()) {
                    var t = from
                    while (t < until) {
                        Text(timeFormat.format(Date(t)), color = Az.Muted, fontSize = 12.sp,
                            modifier = Modifier.offset(x = x(t)).padding(start = 4.dp))
                        t += HALF_HOUR
                    }
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(channels, key = { i, c -> "${c.key}#$i" }) { index, channel ->
                val programs by produceState<List<EpgProgram>?>(null, channel.key) {
                    val list = ArrayList<EpgProgram>()
                    if (channel.archiveDays > 0) list += runCatching { catalog.archive(channel) }.getOrDefault(emptyList())
                    runCatching { catalog.nowNext(channel) }.getOrNull()?.let { nn -> listOfNotNull(nn.now, nn.next).forEach { list += it }; list += nn.later }
                    value = list.filter { it.endMs > from && it.startMs < until }
                        .distinctBy { it.startMs }.sortedBy { it.startMs }
                }
                val tint = Az.channelTint(channel.key)
                Row(Modifier.fillMaxWidth().height(RowHeight)) {
                    Row(
                        Modifier.width(ChannelColumn).fillMaxHeight().padding(end = 6.dp)
                            .background(Az.Surface, RoundedCornerShape(8.dp)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Logo on a tile in the channel's colour, like the rows beside it.
                        Box(
                            Modifier.fillMaxHeight().width(if (phone) 52.dp else 74.dp).background(tint, RoundedCornerShape(8.dp)).padding(6.dp),
                            contentAlignment = Alignment.Center
                        ) { NetImage(channel.displayLogo, Modifier.size(40.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text((index + 1).toString(), color = Az.Muted, fontSize = 10.sp, maxLines = 1)
                            Text(channel.name, color = Az.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(scroll)) {
                        Box(Modifier.width(totalWidth).fillMaxHeight()) {
                            val list = programs
                            val firstCell = index == startIndex.coerceIn(0, (channels.size - 1).coerceAtLeast(0))
                            if (list.isNullOrEmpty()) {
                                GridCell(
                                    title = if (list == null) tr("Lädt …") else tr("Keine Programminfo"),
                                    time = null, start = 0.dp, width = totalWidth, past = false, live = true, bell = false, tint = tint,
                                    modifier = if (firstCell) Modifier.focusRequester(first) else Modifier,
                                    onClick = { onPlay(index) }
                                )
                            } else {
                                var focusGiven = false
                                list.forEach { p ->
                                    val live = p.startMs <= now && now < p.endMs
                                    val past = p.endMs <= now
                                    val bell = Reminders.has(catalog.playlist.id, channel.key, p.startMs)
                                    val give = firstCell && !focusGiven && (live || (!past && list.none { it.startMs <= now && now < it.endMs }))
                                    if (give) focusGiven = true
                                    GridCell(
                                        title = p.title,
                                        time = timeFormat.format(Date(p.startMs)),
                                        start = x(p.startMs), width = (x(p.endMs) - x(p.startMs)).coerceAtLeast(MinuteWidth * 4),
                                        past = past, live = live, bell = bell, tint = tint,
                                        modifier = if (give) Modifier.focusRequester(first) else Modifier,
                                        onClick = {
                                            when {
                                                live -> onPlay(index)
                                                past && channel.archiveDays > 0 -> onCatchup(channel, p)
                                                past -> onPlay(index)
                                                else -> {
                                                    val set = Reminders.toggle(Reminder(catalog.playlist.id, channel.key, channel.name, p.title, p.startMs))
                                                    android.widget.Toast.makeText(context,
                                                        if (set) tr("Erinnerung gesetzt") else tr("Erinnerung entfernt."),
                                                        android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                            // Now line.
                            if (now in from until until) Box(
                                Modifier.offset(x = x(now)).width(2.dp).fillMaxHeight().background(Az.Accent)
                            )
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        // Scroll so that "now" is near the left edge.
        scroll.scrollTo(with(density) { (x(System.currentTimeMillis()) - 40.dp).roundToPx().coerceAtLeast(0) })
    }
}

@Composable
private fun GridCell(
    title: String,
    time: String?,
    start: Dp,
    width: Dp,
    past: Boolean,
    live: Boolean,
    bell: Boolean,
    tint: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier
            .offset(x = start)
            .width(width)
            .fillMaxHeight()
            .padding(end = 3.dp)
            // Each row in its channel's colour: running show full, past ones faded.
            .background(
                when {
                    focused -> androidx.compose.ui.graphics.lerp(tint, Color.White, 0.22f)
                    live -> tint
                    past -> tint.copy(alpha = 0.35f)
                    else -> tint.copy(alpha = 0.70f)
                },
                shape
            )
            .border(if (focused) 1.dp else 0.dp, if (focused) Color.White.copy(alpha = 0.8f) else Color.Transparent, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center, modifier = Modifier.fillMaxHeight()) {
            if (time != null) Text(
                time + if (live) "  •  " + tr("LIVE") else "",
                color = if (live) Az.Text.copy(alpha = 0.75f) else Az.Muted, fontSize = 10.sp,
                letterSpacing = 0.5.sp, maxLines = 1
            )
            Text(
                (if (bell) "🔔 " else "") + title,
                color = if (past) Az.Muted else Az.Text, fontSize = 13.sp,
                fontWeight = if (live) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
