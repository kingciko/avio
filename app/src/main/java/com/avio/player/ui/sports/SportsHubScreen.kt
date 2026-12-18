package com.avio.player.ui.sports

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.HubEvent
import com.avio.player.data.HubGame
import com.avio.player.data.HubSide
import com.avio.player.data.HubTableGroup
import com.avio.player.data.HubTeamRef
import com.avio.player.data.LiveChannel
import com.avio.player.data.SportEvent
import com.avio.player.data.SportsHub
import com.avio.player.ui.Az
import com.avio.player.ui.AzRadii
import com.avio.player.ui.NetImage
import com.avio.player.ui.TvPill
import com.avio.player.ui.enterOnChange
import com.avio.player.ui.focusSoon
import com.avio.player.ui.glassSurface
import com.avio.player.ui.popIn
import com.avio.player.ui.tr
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class HubTab(val label: String) { MY("Meine Sportarten"), ALL("Alle Events"), TABLES("Tabellen") }

private val LiveRed = Color(0xFFE5484D)

/**
 * Sports hub: scores and schedules for the leagues and teams the user follows, every game
 * of a day, league tables, and a game page with events, stats and line-ups. Games are linked
 * to the user's own channels through the TV guide ([guide]).
 */
@Composable
fun SportsHubScreen(
    guide: List<SportEvent>?,
    playlistId: String?,
    onBack: () -> Unit,
    onPlay: (LiveChannel, List<LiveChannel>) -> Unit
) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { SportsHub.load(context); SportsHub.refreshLeagues() }
    var tab by remember { mutableStateOf(HubTab.MY) }
    var day by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<HubEvent?>(null) }
    var editLeagues by remember { mutableStateOf(false) }
    var tableLeague by remember { mutableStateOf<String?>(null) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(firstFocus) }

    // Followed things change the loaded set.
    val myLeagues = SportsHub.myLeagues()
    val allLeagues = SportsHub.eventLeagues()
    val followKey = SportsHub.teams.joinToString { it.key } + "|" + SportsHub.leagues.joinToString()

    val myEvents by produceState<List<HubEvent>?>(null, followKey, tab) {
        if (tab != HubTab.MY) return@produceState
        if (myLeagues.isEmpty()) { value = emptyList(); return@produceState }
        while (true) {
            // A week back (results) to a week ahead (next games).
            val got = kotlinx.coroutines.coroutineScope {
                (-3..7).map { offset -> async { SportsHub.day(offset, myLeagues) } }.map { it.await() }
            }
            value = if (got.all { it == null }) value ?: emptyList()
                else got.filterNotNull().flatten().distinctBy { it.key }.filter { e ->
                    e.league in SportsHub.leagues || SportsHub.teams.any { e.involves(it) }
                }
            delay(if (value.orEmpty().any { it.live }) 30_000 else 5 * 60_000)
        }
    }
    val dayEvents by produceState<List<HubEvent>?>(null, day, followKey, tab, SportsHub.hiddenLeagues.size) {
        if (tab != HubTab.ALL) return@produceState
        value = null
        while (true) {
            value = SportsHub.day(day, allLeagues) ?: value ?: emptyList()
            delay(if (value.orEmpty().any { it.live }) 30_000 else 5 * 60_000)
        }
    }

    fun channelsOf(e: HubEvent) = SportsHub.channelsFor(e, guide.orEmpty())

    Column(Modifier.fillMaxSize()) {
        // Header: title, tabs, spoiler switch, clock.
        Row(
            Modifier.fillMaxWidth().padding(start = 32.dp, end = 28.dp, top = 22.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(tr("Sport"), color = Az.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(20.dp))
            HubTab.entries.forEachIndexed { i, t ->
                HubChip(tr(t.label), selected = tab == t, modifier = if (i == 0) Modifier.focusRequester(firstFocus) else Modifier) { tab = t }
                Spacer(Modifier.width(8.dp))
            }
            Spacer(Modifier.weight(1f))
            HubChip(if (SportsHub.hideScores) "🙈 " + tr("Ergebnisse versteckt") else "👁 " + tr("Ergebnisse sichtbar"),
                selected = SportsHub.hideScores) { SportsHub.setHideScores(context, !SportsHub.hideScores) }
            Spacer(Modifier.width(14.dp))
            HubClock()
        }
        Box(Modifier.weight(1f).fillMaxWidth().enterOnChange(tab, dx = 24.dp, dy = 0.dp)) {
            when (tab) {
                HubTab.MY -> MySports(myEvents, ::channelsOf, onOpen = { open = it }, onEdit = { editLeagues = true })
                HubTab.ALL -> AllEvents(dayEvents, day, filter, ::channelsOf,
                    onDay = { day = it }, onFilter = { filter = it }, onOpen = { open = it }, onEdit = { editLeagues = true })
                HubTab.TABLES -> Tables(tableLeague ?: (SportsHub.leagues.firstOrNull() ?: allLeagues.firstOrNull()),
                    (SportsHub.leagues + allLeagues).distinct()) { tableLeague = it }
            }
        }
    }

    open?.let { e ->
        GamePage(e, channelsOf(e), playlistId, onClose = { open = null }, onPlay = { c, list -> open = null; onPlay(c, list) })
    }
    if (editLeagues) LeagueEditor(onClose = { editLeagues = false })
}

// ------------------------------------------------------------------ tabs

@Composable
private fun MySports(
    events: List<HubEvent>?,
    channelsOf: (HubEvent) -> List<LiveChannel>,
    onOpen: (HubEvent) -> Unit,
    onEdit: () -> Unit
) {
    if (events == null) { Loading(); return }
    val now = System.currentTimeMillis()
    if (SportsHub.myLeagues().isEmpty()) {
        Empty(tr("Folge Teams und Ligen, dann stehen hier ihre Spiele, live und als Nächstes."), tr("Teams & Ligen wählen"), onEdit)
        return
    }
    val soon = events.filter { it.live || (it.state == "pre" && it.startMs - now < 36 * 3_600_000L) }.sortedWith(compareBy({ !it.live }, { it.startMs }))
    val results = events.filter { it.finished && now - it.startMs < 4 * 24 * 3_600_000L }.sortedByDescending { it.startMs }
    LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
        if (soon.isNotEmpty()) {
            item(key = "h_soon") { RowHeader("🔴  " + tr("Live & demnächst"), soon.size) }
            item(key = "r_soon") { EventRow(soon, channelsOf, onOpen) }
        }
        SportsHub.teams.forEach { team ->
            val games = events.filter { it.involves(team) }.sortedBy { it.startMs }
            if (games.isEmpty()) return@forEach
            // Start the row at the last finished game, so results and next games are both in view.
            item(key = "h_" + team.key) { RowHeader(team.name, null, team.logo, team.color) }
            item(key = "r_" + team.key) { EventRow(games, channelsOf, onOpen, startAt = (games.indexOfLast { it.finished }).coerceAtLeast(0)) }
        }
        SportsHub.leagues.forEach { slug ->
            val games = events.filter { it.league == slug && !it.finished }.sortedBy { it.startMs }.take(30)
            if (games.isEmpty()) return@forEach
            item(key = "h_" + slug) { RowHeader(SportsHub.leagueName(slug), games.size) }
            item(key = "r_" + slug) { EventRow(games, channelsOf, onOpen) }
        }
        if (results.isNotEmpty()) {
            item(key = "h_results") { RowHeader("🏁  " + tr("Ergebnisse"), results.size) }
            item(key = "r_results") { EventRow(results.take(40), channelsOf, onOpen) }
        }
        item(key = "edit") {
            Box(Modifier.padding(start = 32.dp, top = 16.dp)) { HubChip("⚙  " + tr("Teams & Ligen wählen"), false, onClick = onEdit) }
        }
    }
}

@Composable
private fun AllEvents(
    events: List<HubEvent>?,
    day: Int,
    filter: String?,
    channelsOf: (HubEvent) -> List<LiveChannel>,
    onDay: (Int) -> Unit,
    onFilter: (String?) -> Unit,
    onOpen: (HubEvent) -> Unit,
    onEdit: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        // Day tabs: a week back to a week ahead.
        LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items((-7..7).toList(), key = { it }) { d -> HubChip(dayLabel(d), selected = d == day) { onDay(d) } }
        }
        val sports = events.orEmpty().map { it.sport }.distinct()
        LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { HubChip(tr("Alle"), selected = filter == null) { onFilter(null) } }
            item { HubChip("🔴 " + tr("Live"), selected = filter == "live") { onFilter("live") } }
            items(sports, key = { it }) { s -> HubChip(sportIcon(s) + " " + tr(sportLabel(s)), selected = filter == s) { onFilter(s) } }
            item { HubChip("⚙  " + tr("Ligen bearbeiten"), false, onClick = onEdit) }
        }
        if (events == null) { Loading(); return }
        val shown = events.filter { filter == null || (filter == "live" && it.live) || it.sport == filter }
        if (shown.isEmpty()) { Empty(tr("An diesem Tag gibt es in deinen Ligen keine Spiele."), null, null); return }
        val byLeague = shown.groupBy { it.league }
        LazyColumn(Modifier.enterOnChange(day to filter, durationMs = 260), contentPadding = PaddingValues(bottom = 32.dp)) {
            byLeague.forEach { (slug, list) ->
                item(key = "h_$slug") {
                    val ctx = LocalContext.current
                    Row(Modifier.padding(start = 32.dp, end = 28.dp, top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(list.first().leagueName ?: SportsHub.leagueName(slug), color = Az.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(10.dp))
                        Text(list.size.toString(), color = Az.Muted, fontSize = 13.sp)
                        Spacer(Modifier.width(12.dp))
                        val followed = slug in SportsHub.leagues
                        HubChip(if (followed) "★ " + tr("Gefolgt") else "☆ " + tr("Folgen"), selected = followed, small = true) {
                            SportsHub.toggleLeague(ctx, slug)
                        }
                    }
                }
                item(key = "r_$slug") { EventRow(list, channelsOf, onOpen) }
            }
        }
    }
}

@Composable
private fun Tables(league: String?, choices: List<String>, onLeague: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(choices.filter { !it.startsWith("racing/") && !it.startsWith("mma/") && !it.startsWith("tennis/") && !it.startsWith("golf/") }, key = { it }) { slug ->
                HubChip(SportsHub.leagueName(slug), selected = slug == league) { onLeague(slug) }
            }
        }
        if (league == null) { Empty(tr("Wähle eine Liga."), null, null); return }
        val table by produceState<List<HubTableGroup>?>(null, league) { value = null; value = SportsHub.standings(league) ?: emptyList() }
        when {
            table == null -> Loading()
            table!!.isEmpty() -> Empty(tr("Für diese Liga gibt es keine Tabelle."), null, null)
            else -> LazyColumn(Modifier.enterOnChange(league, durationMs = 260), contentPadding = PaddingValues(start = 28.dp, end = 28.dp, bottom = 32.dp)) {
                table!!.forEach { group -> item(key = "g_" + group.name) { TableCard(group) } }
            }
        }
    }
}

@Composable
private fun TableCard(group: HubTableGroup) {
    val followedIds = SportsHub.teams.map { it.id }.toSet()
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).glassSurface(RoundedCornerShape(AzRadii.card), 8.dp).padding(14.dp)) {
        if (group.name.isNotBlank()) Text(group.name, color = Az.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
        val football = group.rows.any { it.drawn != null }
        TableLine("#", "", tr("Sp"), tr("S"), if (football) tr("U") else null, tr("N"), tr("Diff"), if (football) tr("Pkt") else "%", header = true)
        group.rows.forEach { r ->
            var focused by remember { mutableStateOf(false) }
            val mine = r.id != null && r.id in followedIds
            Row(
                Modifier.fillMaxWidth()
                    .background(if (focused) Az.Accent.copy(alpha = 0.25f) else if (mine) Az.Accent.copy(alpha = 0.12f) else Color.Transparent, RoundedCornerShape(8.dp))
                    .onFocusChanged { focused = it.isFocused }.focusable()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.width(4.dp).height(18.dp).background(r.noteColor?.let { parseColor(it) } ?: Color.Transparent, RoundedCornerShape(2.dp)))
                Spacer(Modifier.width(6.dp))
                TableLine(r.rank.toString(), r.team, r.played, r.won, if (football) r.drawn else null, r.lost, r.diff,
                    if (football) r.points else r.pct, logo = r.logo, bold = mine)
            }
        }
    }
}

@Composable
private fun TableLine(rank: String, team: String, p: String?, w: String?, d: String?, l: String?, diff: String?, pts: String?,
                      logo: String? = null, header: Boolean = false, bold: Boolean = false) {
    val color = if (header) Az.Muted else Az.Text
    val size = if (header) 11.sp else 13.sp
    val weight = if (bold || header) FontWeight.SemiBold else FontWeight.Normal
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(rank, color = color, fontSize = size, modifier = Modifier.width(28.dp), textAlign = TextAlign.End)
        Spacer(Modifier.width(8.dp))
        if (!header) { NetImage(logo, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) } else Spacer(Modifier.width(28.dp))
        Text(team, color = color, fontSize = size, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        listOf(p, w, d, l, diff, pts).forEachIndexed { i, v ->
            if (i == 2 && d == null) return@forEachIndexed
            Text(v ?: "–", color = color, fontSize = size, fontWeight = if (i == 5) FontWeight.SemiBold else weight,
                modifier = Modifier.width(if (i == 4) 46.dp else 38.dp), textAlign = TextAlign.End)
        }
    }
}

// ------------------------------------------------------------------ cards

@Composable
private fun EventRow(list: List<HubEvent>, channelsOf: (HubEvent) -> List<LiveChannel>, onOpen: (HubEvent) -> Unit, startAt: Int = 0) {
    val state = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = startAt.coerceIn(0, (list.size - 1).coerceAtLeast(0)))
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list, key = { it.key }) { e -> EventCard(e, channelsOf(e).size) { onOpen(e) } }
    }
}

@Composable
private fun EventCard(e: HubEvent, channels: Int, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(AzRadii.card)
    Column(
        Modifier.width(270.dp)
            .glassSurface(shape, if (focused) 18.dp else 8.dp)
            .border(if (focused) 2.dp else 0.dp, if (focused) Az.Accent else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((e.leagueName ?: SportsHub.leagueName(e.league)), color = Az.Muted, fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            StatusBadge(e)
        }
        if (e.home != null && e.away != null) {
            TeamLine(e.away, e, homeSide = false)
            TeamLine(e.home, e, homeSide = true)
        } else {
            Text(e.name, color = Az.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            e.note?.let { Text(it, color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Text(
            listOfNotNull(
                if (channels > 0) "📺 " + channels + " " + tr(if (channels == 1) "Sender" else "Sender") else null,
                e.tv.firstOrNull()
            ).joinToString("  ·  ").ifEmpty { e.venue ?: " " },
            color = if (channels > 0) Az.AccentText else Az.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TeamLine(side: HubSide, e: HubEvent, homeSide: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Crest(side, 26.dp)
        Spacer(Modifier.width(10.dp))
        val followed = SportsHub.teams.any { it.league == e.league && it.id == side.id }
        Text((if (followed) "★ " else "") + side.short.ifBlank { side.name }, color = Az.Text, fontSize = 15.sp,
            fontWeight = if (side.winner) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        val showScore = e.state != "pre" && side.score != null
        if (showScore) Text(if (SportsHub.hideScores) "•" else side.score!!, color = if (e.live) LiveRed else Az.Text,
            fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Crest(side: HubSide, size: androidx.compose.ui.unit.Dp) {
    if (side.logo != null) NetImage(side.logo, Modifier.size(size), contentScale = ContentScale.Fit)
    else Box(Modifier.size(size).clip(CircleShape).background(side.color?.let { parseColor(it) } ?: Az.Accent.copy(alpha = 0.3f)),
        contentAlignment = Alignment.Center) {
        Text((side.abbr ?: side.name.take(2)).take(3), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatusBadge(e: HubEvent) {
    val (text, bg) = when {
        e.live -> ("● " + (e.clock?.takeIf { it.isNotBlank() && it != "0:00" } ?: e.detail).ifBlank { tr("Live") }) to LiveRed
        e.finished -> e.detail.ifBlank { tr("Ende") } to Color.Black.copy(alpha = 0.45f)
        else -> startText(e.startMs) to Color.Black.copy(alpha = 0.45f)
    }
    Text(text, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.background(bg, RoundedCornerShape(AzRadii.xs)).padding(horizontal = 6.dp, vertical = 2.dp))
}

// ------------------------------------------------------------------ game page

private enum class GameTab(val label: String) { EVENTS("Ereignisse"), STATS("Statistik"), LINEUPS("Aufstellung"), TABLE("Tabelle") }

@Composable
private fun GamePage(
    start: HubEvent,
    channels: List<LiveChannel>,
    playlistId: String?,
    onClose: () -> Unit,
    onPlay: (LiveChannel, List<LiveChannel>) -> Unit
) {
    val context = LocalContext.current
    BackHandler(onBack = onClose)
    val game by produceState<HubGame?>(null, start.key) {
        while (true) {
            value = SportsHub.game(start) ?: value
            if (value?.event?.live != true && start.state != "in") break
            delay(20_000)
        }
    }
    val e = game?.event ?: start
    var tab by remember { mutableStateOf(GameTab.EVENTS) }
    var revealed by remember { mutableStateOf(false) }
    var pickChannel by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(focus) }
    val hide = SportsHub.hideScores && !revealed

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 980.dp).fillMaxWidth().padding(28.dp).popIn()
                .glassSurface(RoundedCornerShape(28.dp), 20.dp).clickable(enabled = false) {}.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(listOfNotNull(e.leagueName ?: SportsHub.leagueName(e.league), e.venue).joinToString("  ·  "),
                    color = Az.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                StatusBadge(e)
            }
            // Score board.
            if (e.home != null && e.away != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BigSide(e.home, Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = 140.dp)) {
                        val score = e.state != "pre" && e.home.score != null && e.away.score != null
                        Text(
                            when { !score -> startText(e.startMs); hide -> "• : •"; else -> "${e.home.score} : ${e.away.score}" },
                            color = if (e.live) LiveRed else Az.Text, fontSize = if (score) 40.sp else 24.sp, fontWeight = FontWeight.Bold
                        )
                        if (score && !hide && e.home.periods.size > 1) Text(
                            e.home.periods.zip(e.away.periods).joinToString("  ") { (h, a) -> "$h-$a" },
                            color = Az.Muted, fontSize = 12.sp
                        )
                        Text(e.detail, color = Az.Muted, fontSize = 12.sp)
                    }
                    BigSide(e.away, Modifier.weight(1f))
                }
            } else {
                Text(e.name, color = Az.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                e.note?.let { Text(it, color = Az.Muted, fontSize = 14.sp) }
            }
            // Actions.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val canWatch = channels.isNotEmpty()
                if (canWatch) TvPill("▶  " + tr("Ansehen") + " · " + channels.size + " " + tr("Sender"), selected = true, modifier = Modifier.focusRequester(focus)) {
                    if (channels.size == 1) onPlay(channels.first(), channels) else pickChannel = true
                } else Text(tr("Kein Sender in deiner Playlist gefunden"), color = Az.Muted, fontSize = 13.sp,
                    modifier = Modifier.focusRequester(focus).focusable())
                if (canWatch && e.state == "pre" && playlistId != null) {
                    val c = channels.first()
                    val r = com.avio.player.data.Reminder(playlistId, c.key, c.name, e.name, e.startMs, leadMs = 5 * 60_000L)
                    val set = com.avio.player.data.Reminders.items.any { it.id == r.id }
                    TvPill(if (set) "🔔 " + tr("Erinnerung gesetzt") else "🔔 " + tr("Erinnern"), selected = set) {
                        com.avio.player.data.Reminders.toggle(r)
                    }
                }
                if (hide && e.state != "pre") TvPill("👁 " + tr("Ergebnis zeigen")) { revealed = true }
                listOfNotNull(e.home, e.away).forEach { side ->
                    val id = side.id ?: return@forEach
                    val ref = HubTeamRef(e.league, id, side.name, side.logo, side.color)
                    val followed = SportsHub.follows(ref)
                    TvPill((if (followed) "★ " else "☆ ") + side.short.ifBlank { side.name }, selected = followed) { SportsHub.toggleTeam(context, ref) }
                }
            }
            // Tabs.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GameTab.entries.forEach { t -> HubChip(tr(t.label), selected = t == tab, small = true) { tab = t } }
            }
            Box(Modifier.fillMaxWidth().height(320.dp).enterOnChange(tab, durationMs = 240)) {
                val g = game
                when {
                    g == null -> Loading()
                    tab == GameTab.EVENTS -> if (hide) Empty(tr("Ergebnisse sind versteckt."), null, null) else EventsList(g)
                    tab == GameTab.STATS -> StatsList(g)
                    tab == GameTab.LINEUPS -> LineupList(g)
                    else -> {
                        val table by produceState<List<HubTableGroup>?>(null, e.league) { value = SportsHub.standings(e.league) ?: emptyList() }
                        when {
                            table == null -> Loading()
                            table!!.isEmpty() -> Empty(tr("Für diese Liga gibt es keine Tabelle."), null, null)
                            else -> LazyColumn { table!!.forEach { grp -> item(key = grp.name) { TableCard(grp) } } }
                        }
                    }
                }
            }
        }
    }
    if (pickChannel) com.avio.player.ui.settings.ChoiceDialog(
        title = tr("Sender wählen"), options = channels, selected = { false }, label = { it.name },
        onDismiss = { pickChannel = false }
    ) { c -> pickChannel = false; onPlay(c, channels) }
}

@Composable
private fun BigSide(side: HubSide, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Crest(side, 64.dp)
        Text(side.name, color = Az.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
private fun EventsList(g: HubGame) {
    if (g.events.isEmpty()) { Empty(tr("Noch keine Ereignisse."), null, null); return }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(g.events.asReversed()) { ev ->
            var focused by remember { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth().background(if (focused) Az.Accent.copy(alpha = 0.2f) else Color.Transparent, RoundedCornerShape(8.dp))
                    .onFocusChanged { focused = it.isFocused }.focusable().padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(ev.minute ?: "", color = Az.Muted, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                Text(eventIcon(ev.type, ev.scoring), fontSize = 15.sp, modifier = Modifier.width(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(listOfNotNull(ev.player, ev.type.takeIf { ev.player != null }).joinToString(" · ").ifBlank { ev.text },
                        color = Az.Text, fontSize = 13.sp, fontWeight = if (ev.scoring) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (ev.player != null && ev.text.isNotBlank()) Text(ev.text, color = Az.Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                ev.team?.let { Text(it, color = Az.Muted, fontSize = 11.sp, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun StatsList(g: HubGame) {
    if (g.stats.size < 2) { Empty(tr("Keine Statistik verfügbar."), null, null); return }
    val home = g.stats[0]; val away = g.stats[1]
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Row { Text(home.team, color = Az.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f)); Text(away.team, color = Az.Muted, fontSize = 12.sp) } }
        items(home.items) { s ->
            val other = away.items.firstOrNull { it.name == s.name }?.value ?: "–"
            var focused by remember { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth().background(if (focused) Az.Accent.copy(alpha = 0.2f) else Color.Transparent, RoundedCornerShape(8.dp))
                    .onFocusChanged { focused = it.isFocused }.focusable().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(s.value, color = Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(80.dp))
                Text(s.name, color = Az.Muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                Text(other, color = Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.width(80.dp))
            }
        }
        if (g.leaders.isNotEmpty()) {
            item { Text(tr("Top-Spieler"), color = Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp)) }
            g.leaders.forEach { t ->
                items(t.items) { l -> Text("${t.team}: ${l.title} – ${l.name} (${l.value})", color = Az.Muted, fontSize = 12.sp, modifier = Modifier.focusable()) }
            }
        }
    }
}

@Composable
private fun LineupList(g: HubGame) {
    if (g.lineups.isEmpty()) { Empty(tr("Aufstellungen noch nicht bekannt."), null, null); return }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        g.lineups.take(2).forEach { team ->
            LazyColumn(Modifier.weight(1f)) {
                item { Text(team.team + (team.formation?.let { "  ($it)" } ?: ""), color = Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                val starters = team.players.filter { it.starter }
                val bench = team.players.filter { !it.starter }
                items(starters) { p -> PlayerLine(p.number, p.name, p.pos, if (p.subbedOut) "↓" else null) }
                if (bench.isNotEmpty()) item { Text(tr("Bank"), color = Az.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)) }
                items(bench) { p -> PlayerLine(p.number, p.name, p.pos, if (p.subbedIn) "↑" else null) }
            }
        }
    }
}

@Composable
private fun PlayerLine(number: String?, name: String, pos: String?, mark: String?) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(if (focused) Az.Accent.copy(alpha = 0.2f) else Color.Transparent, RoundedCornerShape(6.dp))
            .onFocusChanged { focused = it.isFocused }.focusable().padding(vertical = 2.dp, horizontal = 4.dp)
    ) {
        Text(number ?: "", color = Az.Muted, fontSize = 12.sp, modifier = Modifier.width(28.dp))
        Text(name, color = Az.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        mark?.let { Text(it, color = if (it == "↑") Color(0xFF3DDC84) else LiveRed, fontSize = 13.sp) }
        pos?.let { Text("  $it", color = Az.Muted, fontSize = 11.sp) }
    }
}

// ------------------------------------------------------------------ follow editor

@Composable
private fun LeagueEditor(onClose: () -> Unit) {
    val context = LocalContext.current
    var teamsOf by remember { mutableStateOf<String?>(null) }
    com.avio.player.ui.AnimatedDialog(onDismissRequest = onClose) {
        Column(Modifier.widthIn(max = 620.dp).glassSurface(RoundedCornerShape(24.dp), 16.dp).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val league = teamsOf
            Text(if (league == null) tr("Teams & Ligen") else SportsHub.leagueName(league), color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                if (league == null) tr("★ folgt einer Liga. „Teams“ öffnet ihre Mannschaften. Ausgeblendete Ligen erscheinen nicht unter Alle Events.")
                else tr("Wähle die Teams, denen du folgen willst."),
                color = Az.Muted, fontSize = 12.sp
            )
            if (league == null) {
                LazyColumn(Modifier.height(420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(SportsHub.allLeagues, key = { it.slug }) { l ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(sportIcon(l.sport) + "  " + l.name, color = Az.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            val followed = l.slug in SportsHub.leagues
                            HubChip(if (followed) "★" else "☆", selected = followed, small = true) { SportsHub.toggleLeague(context, l.slug) }
                            if (!l.slug.startsWith("racing/") && !l.slug.startsWith("tennis/") && !l.slug.startsWith("golf/") && !l.slug.startsWith("mma/"))
                                HubChip(tr("Teams"), false, small = true) { teamsOf = l.slug }
                            val hidden = l.slug in SportsHub.hiddenLeagues
                            HubChip(if (hidden) tr("Ausgeblendet") else tr("Sichtbar"), selected = hidden, small = true) { SportsHub.toggleHidden(context, l.slug) }
                        }
                    }
                }
            } else {
                val teams by produceState<List<HubTeamRef>?>(null, league) { value = SportsHub.teamsOf(league) ?: emptyList() }
                if (teams == null) Box(Modifier.height(420.dp).fillMaxWidth()) { Loading() }
                else LazyColumn(Modifier.height(420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(teams!!, key = { it.key }) { t ->
                        val followed = SportsHub.follows(t)
                        com.avio.player.ui.FocusRow(onClick = { SportsHub.toggleTeam(context, t) }, selected = followed) {
                            NetImage(t.logo, Modifier.size(24.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(t.name, color = Az.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(if (followed) "★" else "☆", color = if (followed) Az.AccentText else Az.Muted, fontSize = 16.sp)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (league != null) TvPill(tr("Zurück")) { teamsOf = null }
                TvPill(tr("Fertig"), selected = true, onClick = onClose)
            }
        }
    }
}

// ------------------------------------------------------------------ small parts

@Composable
private fun HubChip(label: String, selected: Boolean, modifier: Modifier = Modifier, small: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(AzRadii.chip)
    Text(
        label,
        color = if (selected || focused) Color.White else Az.Text,
        fontSize = if (small) 12.sp else 14.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
        modifier = modifier
            .clip(shape)
            .background(when { focused -> Az.Accent; selected -> Az.Accent.copy(alpha = 0.45f); else -> Color.White.copy(alpha = 0.05f) }, shape)
            .border(1.dp, if (selected || focused) Color.White.copy(alpha = 0.35f) else Az.Outline, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = if (small) 10.dp else 14.dp, vertical = if (small) 5.dp else 8.dp)
    )
}

@Composable
private fun RowHeader(title: String, count: Int?, logo: String? = null, color: String? = null) {
    Row(Modifier.padding(start = 32.dp, top = 16.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (logo != null) { NetImage(logo, Modifier.size(22.dp)); Spacer(Modifier.width(8.dp)) }
        else if (color != null) { Box(Modifier.size(10.dp).clip(CircleShape).background(parseColor(color) ?: Az.Accent)); Spacer(Modifier.width(8.dp)) }
        Text(title, color = Az.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        if (count != null) { Spacer(Modifier.width(10.dp)); Text(count.toString(), color = Az.Muted, fontSize = 13.sp) }
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { com.avio.player.ui.ExpressiveLoading(color = Az.Accent) }
}

@Composable
private fun Empty(text: String, action: String?, onAction: (() -> Unit)?) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text, color = Az.Muted, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 520.dp))
            if (action != null && onAction != null) TvPill(action, selected = true, onClick = onAction)
            else Spacer(Modifier.size(1.dp).focusable())
        }
    }
}

@Composable
private fun HubClock() {
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(15_000); value = System.currentTimeMillis() } }
    Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)), color = Az.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
}

private fun startText(ms: Long): String {
    val c = Calendar.getInstance(); val today = c.get(Calendar.DAY_OF_YEAR); val year = c.get(Calendar.YEAR)
    c.timeInMillis = ms
    val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
    return if (c.get(Calendar.DAY_OF_YEAR) == today && c.get(Calendar.YEAR) == year) time
    else SimpleDateFormat("EE dd.MM.", Locale.getDefault()).format(Date(ms)) + " " + time
}

private fun dayLabel(offset: Int): String = when (offset) {
    0 -> tr("Heute"); 1 -> tr("Morgen"); -1 -> tr("Gestern")
    else -> SimpleDateFormat("EE dd.MM.", Locale.getDefault()).format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }.time)
}

private fun sportIcon(sport: String) = when (sport) {
    "football" -> "⚽"; "basketball" -> "🏀"; "american_football" -> "🏈"; "hockey" -> "🏒"; "baseball" -> "⚾"
    "motorsport" -> "🏎"; "combat" -> "🥊"; "tennis" -> "🎾"; "golf" -> "⛳"; else -> "🏆"
}

private fun sportLabel(sport: String) = when (sport) {
    "football" -> "Fußball"; "basketball" -> "Basketball"; "american_football" -> "American Football"; "hockey" -> "Eishockey"
    "baseball" -> "Baseball"; "motorsport" -> "Motorsport"; "combat" -> "Kampfsport"; "tennis" -> "Tennis"; "golf" -> "Golf"; else -> sport
}

private fun eventIcon(type: String, scoring: Boolean): String {
    val t = type.lowercase(Locale.ROOT)
    return when {
        scoring || "goal" in t -> "⚽"
        "yellow" in t -> "🟨"
        "red" in t -> "🟥"
        "substitution" in t -> "🔁"
        "penalty" in t -> "🎯"
        "var" in t || "review" in t -> "📺"
        "injury" in t -> "🩹"
        else -> "•"
    }
}

private fun parseColor(hex: String): Color? = runCatching {
    Color(android.graphics.Color.parseColor(if (hex.startsWith("#")) hex else "#$hex"))
}.getOrNull()
