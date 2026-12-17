package com.avio.player.ui.home

import com.avio.player.ui.posterGlass
import com.avio.player.ui.frostedGlass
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
import androidx.compose.foundation.layout.offset
import com.avio.player.ui.glassPlaceholder
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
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
                .posterGlass(shape)
                .glassPlaceholder()
                .neonFrame(focused)
                .alpha(if (open) 1f else 0.9f)
        ) {
            if (teams) {
                // Home crest top left, away crest bottom right: large, upright and running
                // off the edge a little, so the tile reads as a poster rather than a list.
                Crest(fixture!!.homeLogo, fixture.home!!, Modifier.align(Alignment.TopStart).offset(x = (-16).dp, y = (-12).dp))
                Crest(fixture.awayLogo, fixture.away!!, Modifier.align(Alignment.BottomEnd).offset(x = 20.dp, y = 18.dp))
                // Middle: score while live, else "VS"; the league logo above it.
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    fixture.leagueLogo?.let { NetImage(it, Modifier.size(22.dp), contentScale = ContentScale.Fit) }
                    val score = (live || fixture.finished) && fixture.scoreHome != null && fixture.scoreAway != null
                    Text(
                        if (score) "${fixture.scoreHome}:${fixture.scoreAway}" else "VS",
                        // Sporty: Russo One, slanted, accent-to-white with a hard shadow.
                        style = androidx.compose.ui.text.TextStyle(
                            fontFamily = VersusFont, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                            fontSize = if (score) 22.sp else 26.sp, letterSpacing = (-0.5).sp,
                            brush = Brush.verticalGradient(listOf(Color.White, Az.Accent)),
                            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.65f), Offset(2f, 3f), 4f)
                        )
                    )
                }
            } else {
                val leagueLogo = fixture?.leagueLogo
                Box(Modifier.align(Alignment.Center)) {
                    if (leagueLogo != null) NetImage(leagueLogo, Modifier.size(58.dp), contentScale = ContentScale.Fit)
                    else Text(event.sport.icon, fontSize = 40.sp)
                }
            }
            // Top right: time or LIVE.
            Text(
                whenText(event),
                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                    .background(if (live) Color(0xFFE5484D) else Color.Black.copy(alpha = 0.55f), RoundedCornerShape(com.avio.player.ui.AzRadii.xs))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            // Bottom left: the lock until shortly before the start.
            if (!open) Text(
                (if (event.channels.firstOrNull()?.let { c -> com.avio.player.data.Reminders.items.any { it.channelKey == c.key && it.startMs == event.startMs } } == true) "🔔 " else "🔒 ") +
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(event.opensAt)),
                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(com.avio.player.ui.AzRadii.xs))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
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

/** Bold sports face for "VS" and the live score (OFL, see assets/licenses). */
private val VersusFont = androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.avio.player.R.font.russo_one))

/** A team crest, large and upright (at most a little see-through); without a logo the team's initials in a disc. */
@Composable
private fun Crest(logo: String?, name: String, modifier: Modifier) {
    Box(modifier.size(92.dp).alpha(0.92f), contentAlignment = Alignment.Center) {
        if (logo != null) NetImage(logo, Modifier.size(92.dp), contentScale = ContentScale.Fit)
        else Box(Modifier.size(70.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Az.Accent.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center) {
            Text(name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() },
                color = Az.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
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
    // Finished games of today with their score (from the rlim server), newest first.
    val results by androidx.compose.runtime.produceState(emptyList<SportEvent>()) {
        value = runCatching { com.avio.player.data.SportsFixtures.load() }.getOrDefault(emptyList())
            .filter { it.finished && it.score != null }
            .sortedByDescending { it.startMs }
            .take(40)
            .map { f ->
                SportEvent(
                    id = "result_" + f.id, title = f.title ?: "${f.home} – ${f.away}", sport = f.sport,
                    startMs = f.startMs, endMs = f.startMs + 2 * 3_600_000L, competition = f.league,
                    channels = emptyList(), fixture = f
                )
            }
    }
    LaunchedEffect(bySport.isNotEmpty(), results.isNotEmpty()) { if (bySport.isNotEmpty() || results.isNotEmpty()) focusSoon(first) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 40.dp, end = 32.dp, top = 26.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Sport"), color = Az.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(12.dp))
            Text(tr("Heute und morgen in deiner Playlist, dazu die Ergebnisse von heute"), color = Az.Muted, fontSize = 14.sp)
        }
        when {
            events == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                com.avio.player.ui.ExpressiveLoading(color = Az.Cyan)
            }
            bySport.isEmpty() && results.isEmpty() -> Box(Modifier.fillMaxSize().focusable(), contentAlignment = Alignment.Center) {
                Text(tr("Keine Sportereignisse im Programm gefunden."), color = Az.Muted)
            }
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                if (results.isNotEmpty()) {
                    val focusFirst = bySport.isEmpty()
                    item(key = "h_results") {
                        Row(Modifier.padding(start = 40.dp, top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("🏁  " + tr("Ergebnisse"), color = Az.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(10.dp))
                            Text(results.size.toString(), color = Az.Muted, fontSize = 13.sp)
                        }
                    }
                    item(key = "r_results") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(results.size, key = { results[it].id }) { i ->
                                Box(if (focusFirst && i == 0) Modifier.focusRequester(first) else Modifier) {
                                    SportEventCard(results[i]) { }
                                }
                            }
                        }
                    }
                }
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
    com.avio.player.ui.AnimatedDialog(onDismissRequest = onDismiss) {
        com.avio.player.ui.DialogBlur()
        Column(
            Modifier.width(480.dp).frostedGlass().padding(16.dp),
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
