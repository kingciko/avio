package com.avio.player.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** A league of the sports hub (slug like "soccer/ger.1"). */
data class HubLeague(val slug: String, val name: String, val sport: String)

data class HubSide(
    val id: String?, val name: String, val short: String, val abbr: String?, val logo: String?,
    val color: String?, val score: String?, val winner: Boolean, val periods: List<String>
)

/** One game, race, tournament day or fight card. */
data class HubEvent(
    val id: String, val league: String, val leagueName: String?, val sport: String, val name: String,
    val startMs: Long, val state: String, val detail: String, val clock: String?, val period: Int?,
    val home: HubSide?, val away: HubSide?, val venue: String?, val note: String?, val tv: List<String>
) {
    val live get() = state == "in"
    val finished get() = state == "post"
    val key get() = "$league|$id"
    fun involves(team: HubTeamRef) = team.league == league && (home?.id == team.id || away?.id == team.id)
}

data class HubTeamRef(val league: String, val id: String, val name: String, val logo: String?, val color: String?) {
    val key get() = "$league|$id"
}

data class HubGameEvent(val minute: String?, val type: String, val text: String, val team: String?, val player: String?, val scoring: Boolean)
data class HubStat(val name: String, val value: String)
data class HubTeamStats(val team: String, val items: List<HubStat>)
data class HubPlayer(val name: String, val number: String?, val pos: String?, val starter: Boolean, val subbedIn: Boolean, val subbedOut: Boolean)
data class HubLineup(val team: String, val formation: String?, val players: List<HubPlayer>)
data class HubLeader(val title: String, val name: String, val value: String)
data class HubLeaders(val team: String, val items: List<HubLeader>)
data class HubGame(
    val event: HubEvent, val events: List<HubGameEvent>, val stats: List<HubTeamStats>,
    val lineups: List<HubLineup>, val leaders: List<HubLeaders>
)
data class HubRow(
    val rank: Int, val team: String, val abbr: String?, val id: String?, val logo: String?, val played: String?,
    val won: String?, val drawn: String?, val lost: String?, val diff: String?, val points: String?, val pct: String?,
    val note: String?, val noteColor: String?
)
data class HubTableGroup(val name: String, val rows: List<HubRow>)

/**
 * Sports hub: scores and schedules (ESPN via the rlim server), what the user follows, and
 * which of the user's own channels show a game. Follows and options are stored on the device.
 */
object SportsHub {
    private const val PREFS = "rlim_sports_hub"

    /** Followed leagues (slugs) and teams. */
    val leagues = mutableStateListOf<String>()
    val teams = mutableStateListOf<HubTeamRef>()
    /** Spoiler-free: scores stay hidden until the user reveals them. */
    var hideScores by mutableStateOf(false)
        private set
    /** Leagues the user never wants to see in "Alle Events". */
    val hiddenLeagues = mutableStateListOf<String>()
    var loaded = false
        private set

    var allLeagues: List<HubLeague> = DEFAULT_LEAGUES
        private set

    fun load(context: Context) {
        if (loaded) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedLeagues = p.getString("leagues", null)
        leagues.clear()
        if (savedLeagues == null) leagues.addAll(regionLeagues()) else leagues.addAll(savedLeagues.split(',').filter { it.isNotBlank() })
        teams.clear()
        runCatching {
            val arr = JSONArray(p.getString("teams", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                teams += HubTeamRef(o.getString("league"), o.getString("id"), o.getString("name"), o.optStr("logo"), o.optStr("color"))
            }
        }
        hiddenLeagues.clear()
        hiddenLeagues.addAll(p.getString("hidden", "")!!.split(',').filter { it.isNotBlank() })
        hideScores = p.getBoolean("hide_scores", false)
        loaded = true
    }

    private fun save(context: Context) {
        val arr = JSONArray()
        teams.forEach { arr.put(JSONObject().put("league", it.league).put("id", it.id).put("name", it.name).put("logo", it.logo).put("color", it.color)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("leagues", leagues.joinToString(","))
            .putString("teams", arr.toString())
            .putString("hidden", hiddenLeagues.joinToString(","))
            .putBoolean("hide_scores", hideScores)
            .apply()
    }

    fun follows(team: HubTeamRef) = teams.any { it.key == team.key }
    fun toggleTeam(context: Context, team: HubTeamRef) {
        val i = teams.indexOfFirst { it.key == team.key }
        if (i >= 0) teams.removeAt(i) else teams += team
        save(context)
    }
    fun toggleLeague(context: Context, slug: String) {
        if (slug in leagues) leagues.remove(slug) else leagues += slug
        save(context)
    }
    fun toggleHidden(context: Context, slug: String) {
        if (slug in hiddenLeagues) hiddenLeagues.remove(slug) else hiddenLeagues += slug
        save(context)
    }
    fun setHideScores(context: Context, value: Boolean) { hideScores = value; save(context) }

    /** Leagues to load for "Alle Events": the region's, the followed ones, and the leagues of followed teams. */
    fun eventLeagues(): List<String> =
        (regionLeagues() + leagues + teams.map { it.league }).distinct().filter { it !in hiddenLeagues }

    /** Leagues to load for "Meine Sportarten". */
    fun myLeagues(): List<String> = (leagues + teams.map { it.league }).distinct()

    /** Sensible start set by app language. */
    fun regionLeagues(): List<String> {
        val europe = listOf("soccer/uefa.champions", "soccer/uefa.europa", "soccer/uefa.europa.conf", "racing/f1")
        val local = when (AppLanguage.code()) {
            "de" -> listOf("soccer/ger.1", "soccer/ger.2", "soccer/ger.dfb_pokal", "soccer/eng.1")
            "tr" -> listOf("soccer/tur.1", "soccer/eng.1", "soccer/ger.1")
            "it" -> listOf("soccer/ita.1", "soccer/eng.1")
            "es" -> listOf("soccer/esp.1", "soccer/eng.1")
            "fr" -> listOf("soccer/fra.1", "soccer/eng.1")
            "ar" -> listOf("soccer/eng.1", "soccer/esp.1")
            else -> listOf("soccer/eng.1", "soccer/esp.1", "basketball/nba", "football/nfl")
        }
        return (local + europe).distinct()
    }

    fun leagueName(slug: String) = allLeagues.firstOrNull { it.slug == slug }?.name ?: slug.substringAfter('/')

    // ------------------------------------------------------------------ data

    private val dayFormat get() = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getDefault() }

    /** Day key (yyyyMMdd) for [offset] days from today. */
    fun dayKey(offset: Int): String {
        val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }
        return dayFormat.format(c.time)
    }

    suspend fun refreshLeagues() {
        val text = AvioCloud.call("hub/leagues", JSONObject(), source = "hub") ?: return
        runCatching {
            val arr = JSONObject(text).getJSONArray("leagues")
            allLeagues = (0 until arr.length()).map { arr.getJSONObject(it) }
                .map { HubLeague(it.getString("slug"), it.getString("name"), it.getString("sport")) }
        }
    }

    /**
     * Events of one local day. ESPN groups by US date, so the day before and after are
     * fetched as well and filtered to the local day.
     */
    suspend fun day(offset: Int, leagueSlugs: List<String>): List<HubEvent>? = coroutineScope {
        if (leagueSlugs.isEmpty()) return@coroutineScope emptyList()
        val keys = listOf(offset - 1, offset, offset + 1).map(::dayKey)
        val parts = keys.map { k -> async { fetchDay(k, leagueSlugs) } }.awaitAll()
        if (parts.all { it == null }) return@coroutineScope null
        val start = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, offset); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val end = start + 24 * 3_600_000L
        parts.filterNotNull().flatten().distinctBy { it.key }.filter { it.startMs in start until end || (offset == 0 && it.live) }
            .sortedWith(compareBy({ !it.live }, { it.startMs }))
    }

    private suspend fun fetchDay(date: String, leagueSlugs: List<String>): List<HubEvent>? {
        val fields = JSONObject().put("date", date).put("leagues", JSONArray(leagueSlugs))
        val text = AvioCloud.call("hub/day", fields, source = "hub") ?: return null
        return withContext(Dispatchers.Default) {
            runCatching { JSONObject(text).getJSONArray("events").let { a -> (0 until a.length()).map { event(a.getJSONObject(it)) } } }.getOrNull()
        }
    }

    suspend fun game(event: HubEvent): HubGame? {
        val text = AvioCloud.call("hub/game", JSONObject().put("league", event.league).put("id", event.id), source = "hub") ?: return null
        return withContext(Dispatchers.Default) {
            runCatching {
                val o = JSONObject(text)
                HubGame(
                    event = event(o.getJSONObject("event")).let { fresh ->
                        // The summary header has no league name and sometimes no venue: keep what we had.
                        fresh.copy(leagueName = event.leagueName, venue = fresh.venue ?: event.venue, tv = event.tv)
                    },
                    events = o.optJSONArray("events").objects().map {
                        HubGameEvent(it.optStr("minute"), it.optString("type"), it.optString("text"), it.optStr("team"), it.optStr("player"), it.optBoolean("scoring"))
                    },
                    stats = o.optJSONArray("stats").objects().map { t ->
                        HubTeamStats(t.optString("team"), t.optJSONArray("items").objects().map { HubStat(it.optString("name"), it.optString("value")) })
                    },
                    lineups = o.optJSONArray("lineups").objects().map { l ->
                        HubLineup(l.optString("team"), l.optStr("formation"), l.optJSONArray("players").objects().map {
                            HubPlayer(it.optString("name"), it.optStr("number"), it.optStr("pos"), it.optBoolean("starter"), it.optBoolean("subbedIn"), it.optBoolean("subbedOut"))
                        })
                    },
                    leaders = o.optJSONArray("leaders").objects().map { l ->
                        HubLeaders(l.optString("team"), l.optJSONArray("items").objects().map { HubLeader(it.optString("title"), it.optString("name"), it.optString("value")) })
                    }
                )
            }.onFailure { AppLog.w("SportsHub", "Spielseite nicht lesbar", it) }.getOrNull()
        }
    }

    suspend fun standings(league: String): List<HubTableGroup>? {
        val text = AvioCloud.call("hub/standings", JSONObject().put("league", league), source = "hub") ?: return null
        return withContext(Dispatchers.Default) {
            runCatching {
                JSONObject(text).optJSONArray("groups").objects().map { g ->
                    HubTableGroup(g.optString("name"), g.optJSONArray("rows").objects().map {
                        HubRow(it.optInt("rank"), it.optString("team"), it.optStr("abbr"), it.optStr("id"), it.optStr("logo"),
                            it.optStr("played"), it.optStr("won"), it.optStr("drawn"), it.optStr("lost"), it.optStr("diff"),
                            it.optStr("points"), it.optStr("pct"), it.optStr("note"), it.optStr("noteColor"))
                    })
                }
            }.getOrNull()
        }
    }

    suspend fun teamsOf(league: String): List<HubTeamRef>? {
        val text = AvioCloud.call("hub/teams", JSONObject().put("league", league), source = "hub") ?: return null
        return runCatching {
            JSONObject(text).optJSONArray("teams").objects().map {
                HubTeamRef(league, it.getString("id"), it.optString("name"), it.optStr("logo"), it.optStr("color"))
            }.sortedBy { it.name }
        }.getOrNull()
    }

    private fun event(o: JSONObject) = HubEvent(
        id = o.optString("id"), league = o.optString("league"), leagueName = o.optStr("leagueName"), sport = o.optString("sport"),
        name = o.optString("name"), startMs = o.optLong("start"), state = o.optString("state", "pre"), detail = o.optString("detail"),
        clock = o.optStr("clock"), period = if (o.isNull("period")) null else o.optInt("period"),
        home = o.optJSONObject("home")?.let(::side), away = o.optJSONObject("away")?.let(::side),
        venue = o.optStr("venue"), note = o.optStr("note"),
        tv = o.optJSONArray("tv")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
    )

    private fun side(o: JSONObject) = HubSide(
        o.optStr("id"), o.optString("name"), o.optString("short"), o.optStr("abbr"), o.optStr("logo"), o.optStr("color"),
        o.optStr("score"), o.optBoolean("winner"),
        o.optJSONArray("periods")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
    )

    // ------------------------------------------------------------------ own channels

    /**
     * Channels of the user's playlist that show [event]: guide entries around the start time
     * whose title names both teams (or the event name for races and fights), best match first.
     */
    fun channelsFor(event: HubEvent, guide: List<SportEvent>): List<LiveChannel> {
        val window = 3 * 3_600_000L
        val candidates = guide.filter { kotlin.math.abs(it.startMs - event.startMs) <= window || event.startMs in it.startMs until it.endMs }
        val scored = candidates.mapNotNull { g ->
            val ws = FixtureMatcher.words(g.title + " " + (g.description ?: ""))
            val score = if (event.home != null && event.away != null) {
                val h = maxOf(FixtureMatcher.teamScore(event.home.name, ws), FixtureMatcher.teamScore(event.home.short, ws))
                val a = maxOf(FixtureMatcher.teamScore(event.away.name, ws), FixtureMatcher.teamScore(event.away.short, ws))
                if (h > 0 && a > 0) h + a else 0.0
            } else FixtureMatcher.teamScore(event.name, ws)
            if (score > 0) g to score else null
        }
        return scored.sortedByDescending { it.second }.flatMap { it.first.channels }.distinctBy { it.key }
    }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    private fun JSONObject.optStr(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() && it != "null" }

    /** Offline fallback until the server list arrives (same as the server's list). */
    private val DEFAULT_LEAGUES: List<HubLeague> get() = HUB_DEFAULT_LEAGUES
}

private val HUB_DEFAULT_LEAGUES = listOf(
        HubLeague("soccer/ger.1", "Bundesliga", "football"), HubLeague("soccer/ger.2", "2. Bundesliga", "football"),
        HubLeague("soccer/ger.dfb_pokal", "DFB-Pokal", "football"), HubLeague("soccer/eng.1", "Premier League", "football"),
        HubLeague("soccer/esp.1", "LaLiga", "football"), HubLeague("soccer/ita.1", "Serie A", "football"),
        HubLeague("soccer/fra.1", "Ligue 1", "football"), HubLeague("soccer/tur.1", "Süper Lig", "football"),
        HubLeague("soccer/uefa.champions", "Champions League", "football"), HubLeague("soccer/uefa.europa", "Europa League", "football"),
        HubLeague("soccer/uefa.europa.conf", "Conference League", "football"), HubLeague("basketball/nba", "NBA", "basketball"),
        HubLeague("football/nfl", "NFL", "american_football"), HubLeague("hockey/nhl", "NHL", "hockey"),
        HubLeague("racing/f1", "Formel 1", "motorsport"), HubLeague("mma/ufc", "UFC", "combat")
    )
