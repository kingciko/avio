package com.avio.player.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.aspectRatio
import com.avio.player.ui.neonFrame
import com.avio.player.ui.neonGlow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.avio.player.data.LiveChannel
import com.avio.player.data.Sport
import com.avio.player.data.SportEvent
import com.avio.player.data.displayLogo
import com.avio.player.ui.Az
import com.avio.player.ui.FocusRow
import com.avio.player.ui.NetImage
import com.avio.player.ui.focusSoon
import com.avio.player.ui.glass
import com.avio.player.ui.neonFocus
import com.avio.player.ui.tr
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** The six events for the start page: live first, then the next ones; football leads within each. */
internal fun homeSportsPicks(events: List<SportEvent>, count: Int): List<SportEvent> {
    val now = System.currentTimeMillis()
    return events.sortedWith(
        compareByDescending<SportEvent> { it.isLive(now) }
            .thenBy { it.startMs }
            .thenBy { it.sport.ordinal }
    ).take(count)
}

/** "LIVE", "20:45" or "Morgen 18:30". */
private fun whenText(event: SportEvent): String {
    val now = System.currentTimeMillis()
    if (event.isLive(now)) return tr("LIVE") + (event.fixture?.elapsed?.let { " $it'" } ?: "")
    val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(event.startMs))
    val today = Calendar.getInstance()
    val day = Calendar.getInstance().apply { timeInMillis = event.startMs }
    return if (day.get(Calendar.DAY_OF_YEAR) != today.get(Calendar.DAY_OF_YEAR)) tr("Morgen") + " " + time else time
}

/**
 * One event as a poster tile (same size as the movie posters): team logos or the
 * sport on the "poster", time/LIVE and channel logos on it, title and channels below.
 */
@Composable
internal fun SportEventCard(event: SportEvent, onClick: () -> Unit) {
    // Re-checked every half minute, so the tile opens by itself shortly before kickoff.
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) { kotlinx.coroutines.delay(30_000); value = System.currentTimeMillis() }
    }
    val live = event.isLive(now)
    val open = event.canWatch(now)
    val fixture = event.fixture
    val teams = fixture != null && fixture.hasTeams
    FocusTile(112.dp, onClick) { focused ->
        val shape = Az.cardShape
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .neonGlow(shape, focused)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xFF1F3A2E), Color(0xFF0F1A24))))
                .neonFrame(focused)
                .alpha(if (open) 1f else 0.6f)
        ) {
            // Middle: both teams (with the score while live) or the sport.
            Column(
                Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (teams) {
                    TeamBadge(fixture!!.home!!, fixture.homeLogo)
                    Text(
                        if (live && fixture.scoreHome != null && fixture.scoreAway != null) "${fixture.scoreHome} : ${fixture.scoreAway}" else "vs",
                        color = Az.Text, fontSize = if (live) 15.sp else 11.sp, fontWeight = FontWeight.Bold
                    )
                    TeamBadge(fixture.away!!, fixture.awayLogo)
                } else {
                    val leagueLogo = fixture?.leagueLogo
                    if (leagueLogo != null) NetImage(leagueLogo, Modifier.size(54.dp), contentScale = ContentScale.Fit)
                    else Text(event.sport.icon, fontSize = 38.sp)
                }
            }
            // Top: time or LIVE, league logo / sport.
            Text(
                whenText(event),
                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    .background(if (live) Color(0xFFE5484D) else Color.Black.copy(alpha = 0.55f), RoundedCornerShape(com.avio.player.ui.AzRadii.xs))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            val corner = Modifier.align(Alignment.TopEnd).padding(6.dp)
            if (teams && fixture?.leagueLogo != null) NetImage(fixture.leagueLogo, corner.size(20.dp), contentScale = ContentScale.Fit)
            else if (teams) Text(event.sport.icon, fontSize = 13.sp, modifier = corner)
            // Bottom: the channels showing it, or the lock until shortly before the start.
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (open) event.channels.take(3).forEach { NetImage(it.displayLogo, Modifier.size(width = 26.dp, height = 16.dp), contentScale = ContentScale.Fit) }
                else Text("🔒 " + tr("ab") + " " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(event.opensAt)),
                    color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (teams) "${fixture!!.home} – ${fixture.away}" else event.title,
            color = Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(
            listOfNotNull(event.competition ?: (event.sport.icon + " " + tr(event.sport.label)), channelCount(event).takeIf { open })
                .joinToString(" · "),
            color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/** Team logo with the name under it (name alone when there is no logo). */
@Composable
private fun TeamBadge(name: String, logo: String?) {
    if (logo != null) NetImage(logo, Modifier.size(34.dp), contentScale = ContentScale.Fit)
    Text(name, color = Az.Text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

private fun channelCount(event: SportEvent) =
    if (event.channels.size == 1) event.channels.first().name else "${event.channels.size} " + tr("Sender")

/**
 * All events, grouped by sport in a fixed order (football first, then
 * basketball, ice hockey …), each sport as one row.
 */
@Composable
internal fun SportsOverviewScreen(
    events: List<SportEvent>?,
    onBack: () -> Unit,
    onPick: (SportEvent) -> Unit
) {
    BackHandler(onBack = onBack)
    val first = remember { FocusRequester() }
    val bySport = remember(events) { events.orEmpty().groupBy { it.sport }.toSortedMap(compareBy<Sport> { it.ordinal }) }
    LaunchedEffect(bySport.isNotEmpty()) { if (bySport.isNotEmpty()) focusSoon(first) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 40.dp, end = 32.dp, top = 26.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Sport"), color = Az.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(12.dp))
            Text(tr("Heute und morgen in deiner Playlist"), color = Az.Muted, fontSize = 14.sp)
        }
        when {
            events == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Az.Cyan)
            }
            bySport.isEmpty() -> Box(Modifier.fillMaxSize().focusable(), contentAlignment = Alignment.Center) {
                Text(tr("Keine Sportereignisse im Programm gefunden."), color = Az.Muted)
            }
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                var firstRow = true
                bySport.forEach { (sport, list) ->
                    val giveFocus = firstRow
                    firstRow = false
                    item(key = "h_" + sport.name) {
                        Row(Modifier.padding(start = 40.dp, top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(sport.icon + "  " + tr(sport.label), color = Az.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(10.dp))
                            Text(list.size.toString(), color = Az.Muted, fontSize = 13.sp)
                        }
                    }
                    item(key = "r_" + sport.name) {
                        LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(list.size, key = { list[it].id }) { i ->
                                Box(if (giveFocus && i == 0) Modifier.focusRequester(first) else Modifier) {
                                    SportEventCard(list[i]) { onPick(list[i]) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Channels that show the event; with one channel it is started directly by the caller. */
@Composable
internal fun SportChannelPicker(event: SportEvent, onDismiss: () -> Unit, onPlay: (LiveChannel, List<LiveChannel>) -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(480.dp).background(Az.ElevatedSolid, RoundedCornerShape(4.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                event.title + (event.fixture?.takeIf { event.isLive() }?.score?.let { "   $it" } ?: ""),
                color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(event.sport.icon + " " + tr(event.sport.label), event.competition, whenText(event)).joinToString(" · "),
                color = Az.Muted, fontSize = 13.sp
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.height((event.channels.size.coerceAtMost(7) * 52).dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(event.channels.size) { i ->
                    val channel = event.channels[i]
                    FocusRow(
                        onClick = { onPlay(channel, event.channels) },
                        modifier = if (i == 0) Modifier.focusRequester(first) else Modifier
                    ) {
                        NetImage(channel.displayLogo, Modifier.size(36.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(channel.name, color = Az.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("▶", color = Az.Cyan)
                    }
                }
            }
        }
    }
}
