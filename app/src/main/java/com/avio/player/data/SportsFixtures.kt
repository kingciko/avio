package com.avio.player.data

import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/**
 * A scheduled game from the AVIO server (API-Sports / TheSportsDB): teams,
 * kickoff, league, live status, score and logos. The playlist's own guide
 * decides which channels show it; this only adds the facts.
 */
data class Fixture(
    val id: String,
    val sport: Sport,
    val league: String?,
    val country: String?,
    val home: String?,
    val away: String?,
    val title: String?,
    val startMs: Long,
    val status: String,          // scheduled | live | finished
    val elapsed: Int?,
    val scoreHome: Int?,
    val scoreAway: Int?,
    val homeLogo: String?,
    val awayLogo: String?,
    val leagueLogo: String?,
    /** TV channels that show it (TheSportsDB premium), e.g. "Sky Sport Bundesliga 1". */
    val tv: List<String> = emptyList()
) {
    val hasTeams get() = !home.isNullOrBlank() && !away.isNullOrBlank()
    val live get() = status == "live"
    val finished get() = status == "finished"
    val score: String? get() = if (scoreHome != null && scoreAway != null) "$scoreHome:$scoreAway" else null
}

object SportsFixtures {
    @Volatile private var cached: Pair<Long, List<Fixture>>? = null
    private const val CACHE_MS = 8 * 60_000L

    /** Fixtures from the server (cached a few minutes); empty when the server has none. */
    suspend fun load(force: Boolean = false): List<Fixture> {
        val now = System.currentTimeMillis()
        cached?.let { (at, list) -> if (!force && now - at < CACHE_MS) return list }
        val text = AvioCloud.call("sports") ?: run {
            AppLog.w("Sport", "Kein Spielplan vom rlim-Server" + if (!AvioCloud.available) " (Lizenz/Server nicht bereit)" else "")
            return cached?.second.orEmpty()
        }
        val list = runCatching { parse(text) }.onFailure { AppLog.w("Sport", "Spielplan nicht lesbar", it) }.getOrDefault(emptyList())
        cached = now to list
        AppLog.i("Sport", "${list.size} Spiele vom rlim-Server")
        return list
    }

    internal fun parse(text: String): List<Fixture> {
        val arr = JSONObject(text).optJSONArray("fixtures") ?: return emptyList()
        fun JSONObject.str(k: String) = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
        fun JSONObject.int(k: String) = if (isNull(k) || !has(k)) null else optInt(k)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val sport = runCatching { Sport.valueOf(o.optString("sport")) }.getOrNull() ?: return@mapNotNull null
            Fixture(
                id = o.optString("id"), sport = sport, league = o.str("league"), country = o.str("country"),
                home = o.str("home"), away = o.str("away"), title = o.str("title"), startMs = o.optLong("start"),
                status = o.optString("status", "scheduled"), elapsed = o.int("elapsed"),
                scoreHome = o.int("score_home"), scoreAway = o.int("score_away"),
                homeLogo = o.str("home_logo"), awayLogo = o.str("away_logo"), leagueLogo = o.str("league_logo"),
                tv = o.optJSONArray("tv")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("channel")?.takeIf(String::isNotBlank) } }.orEmpty()
            )
        }
    }
}

/**
 * Finds the fixture an EPG programme shows: kickoff inside the programme
 * (start at most 60 min before, end at least 30 min after kickoff) and the
 * team names in the title – written however the channel likes ("FC Bayern
 * München", "Bayern", "FCB"). Without team names, a league name in the title
 * is enough when only one game of that league starts then.
 */
internal object FixtureMatcher {
    /** Words that say little about which team it is. */
    private val generic = setOf(
        "fc", "sc", "sv", "cf", "ac", "afc", "bk", "fk", "sk", "if", "vfb", "vfl", "tsg", "tsv", "ssv", "spvgg", "club", "sport",
        "sporting", "real", "athletic", "atletico", "borussia", "eintracht", "dynamo", "dinamo", "olympique", "olympic",
        "racing", "union", "stade", "saint", "st", "county", "rovers", "wanderers", "town", "united", "city", "calcio",
        "de", "la", "le", "el", "the", "and", "of", "1", "04", "05", "1899", "1860", "1846", "spor", "kulubu", "as", "ss",
        "us", "cd", "ud", "rc", "sd", "ca", "cp", "sl", "fsv", "hsv", "kv", "krc", "rsc", "ofk", "nk", "hnk", "gnk"
    )
    /** Short names channels use → a word of the full name. */
    private val aliases = mapOf(
        "bvb" to "dortmund", "gladbach" to "monchengladbach", "fcb" to "bayern", "s04" to "schalke", "hsv" to "hamburger",
        "fck" to "kaiserslautern", "sge" to "frankfurt", "rbl" to "leipzig", "b04" to "leverkusen", "tsg" to "hoffenheim",
        "kof" to "offenbach", "fcn" to "nurnberg", "kse" to "kiel", "fcu" to "union", "svw" to "werder", "bremen" to "werder",
        "werder" to "bremen", "koln" to "koln", "fca" to "augsburg", "m05" to "mainz", "wob" to "wolfsburg", "scf" to "freiburg",
        "vfb" to "stuttgart", "boc" to "bochum", "fch" to "heidenheim", "stp" to "pauli", "pauli" to "pauli",
        "barca" to "barcelona", "atleti" to "atletico", "juve" to "juventus", "psg" to "paris", "inter" to "inter",
        "spurs" to "tottenham", "wolves" to "wolverhampton", "utd" to "united", "gs" to "galatasaray", "gala" to "galatasaray",
        "fb" to "fenerbahce", "fener" to "fenerbahce", "bjk" to "besiktas", "ts" to "trabzonspor", "ajax" to "ajax",
        "psv" to "eindhoven", "rapid" to "rapid", "salzburg" to "salzburg", "bvb09" to "dortmund",
        // English names (ESPN) ↔ German / local names in the guide
        "munich" to "munchen", "munchen" to "munich", "cologne" to "koln", "nuremberg" to "nurnberg",
        "milan" to "mailand", "mailand" to "milan", "rome" to "rom", "rom" to "roma", "lisbon" to "lissabon",
        "seville" to "sevilla", "turin" to "turin", "naples" to "neapel", "neapel" to "napoli", "napoli" to "neapel",
        "prague" to "prag", "belgrade" to "belgrad", "vienna" to "wien", "wien" to "vienna", "zurich" to "zurich",
        "istanbul" to "istanbul", "basel" to "basel", "brugge" to "brugge", "bruges" to "brugge"
    )

    fun norm(text: String): String {
        var t = text.lowercase(Locale.ROOT).replace("ı", "i").replace("ß", "ss")
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        t = t.replace("ae", "a").replace("oe", "o").replace("ue", "u")
        return t.replace(Regex("[^a-z0-9]+"), " ").trim()
    }

    internal fun words(text: String): Set<String> {
        val base = norm(text).split(' ').filter { it.isNotEmpty() }
        return (base + base.mapNotNull { aliases[it] }).toSet()
    }

    /** 0 = team not in the text; otherwise share of its words found (≥ one telling word required). */
    fun teamScore(team: String, textWords: Set<String>): Double {
        val tokens = norm(team).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return 0.0
        val telling = tokens.filter { it !in generic && it.length >= 3 }
        val hit = if (telling.isEmpty()) tokens.all { it in textWords } else telling.any { it in textWords }
        if (!hit) return 0.0
        return tokens.count { it in textWords }.toDouble() / tokens.size
    }

    /** Team games: the programme starts at most 60 min before and 15 min after kickoff and runs past the first half hour. */
    private fun timeFits(f: Fixture, start: Long, end: Long) =
        start <= f.startMs + 15 * 60_000L && start >= f.startMs - 60 * 60_000L && end >= f.startMs + 30 * 60_000L

    /** Races, rounds, sessions: broadcasts often join later (golf, tennis days), so a wider window. */
    private fun soloTimeFits(f: Fixture, start: Long, end: Long) =
        start >= f.startMs - 90 * 60_000L && start <= f.startMs + 4 * 60 * 60_000L && end > f.startMs + 15 * 60_000L

    /** Words that don't tell tournaments apart. */
    private val soloGeneric = setOf("tour", "round", "day", "grand", "prix", "cup", "open", "championship", "championships",
        "world", "series", "race", "league", "stage", "final", "finals", "men", "women", "mens", "womens", "the", "live",
        "session", "practice", "qualifying", "sprint", "matchday", "event", "international", "masters")
    private val soloAliases = mapOf("formel" to "formula", "f1" to "formula", "motogp" to "motogp", "grosser" to "grand",
        "preis" to "prix", "weltmeisterschaft" to "world", "pdc" to "pdc", "ufc" to "ufc")

    private val liveWord = Regex("\\blive\\b|\\bcanl(ı|i)\\b|\\bdirekt\\b|en direct|en vivo|diretta|liveübertragung", RegexOption.IGNORE_CASE)
    private val conference = Regex("konferenz|conference|multi|alle spiele|all games|goal ?zone|whip ?around", RegexOption.IGNORE_CASE)

    /** Best fixture for one programme, or null. */
    fun match(sport: Sport, title: String, description: String?, start: Long, end: Long, fixtures: List<Fixture>): Fixture? {
        val titleWords = words(title)
        // Golf, tennis, motorsport, darts …: a tournament/race, no two teams.
        val solo = fixtures.filter { !it.hasTeams && it.sport == sport && sport != Sport.OTHER && soloTimeFits(it, start, end) }
        if (solo.isNotEmpty()) {
            val text = norm(title + " " + description.orEmpty().take(200)).split(' ')
            val textWords = (text + text.mapNotNull { soloAliases[it] }).toSet()
            val scored = solo.map { f ->
                val tokens = norm(listOfNotNull(f.title, f.league).joinToString(" ")).split(' ')
                    .filter { it.length >= 3 && it !in soloGeneric }.toSet()
                f to tokens.count { it in textWords }
            }
            val top = scored.maxBy { it.second }
            if (top.second > 0 && scored.count { it.second == top.second } == 1) return top.first
            // Only one event of this sport at that time and the guide says it is live: that's the one.
            if (solo.size == 1 && liveWord.containsMatchIn(title + " " + description.orEmpty().take(120))) return solo.first()
        }
        val candidates = fixtures.filter { it.hasTeams && (it.sport == sport || sport == Sport.OTHER) && timeFits(it, start, end) }
        if (candidates.isEmpty()) return null
        var best: Fixture? = null
        var bestScore = 0.0
        for (f in candidates) {
            if (!f.hasTeams) continue
            val h = teamScore(f.home!!, titleWords)
            val a = teamScore(f.away!!, titleWords)
            // Both teams: strong. One team: only if the other side is not a different team of another fixture.
            val score = if (h > 0 && a > 0) 2 + h + a else if (h > 0 || a > 0) h + a else 0.0
            if (score > bestScore) { best = f; bestScore = score }
        }
        if (best != null && bestScore >= 2) return best
        if (best != null && bestScore > 0) {
            // A single team name is enough when no other candidate also fits it.
            val ties = candidates.count { f -> f.hasTeams && (teamScore(f.home!!, titleWords) > 0 || teamScore(f.away!!, titleWords) > 0) }
            if (ties == 1) return best
        }
        // League in title/description, only one game of that league at that time.
        val text = norm(title + " " + description.orEmpty().take(200))
        if (conference.containsMatchIn(title)) return null
        val byLeague = candidates.filter { f -> f.league?.let { l -> norm(l).let { n -> n.length >= 3 && Regex("\\b${Regex.escape(n)}\\b").containsMatchIn(text) } } == true }
        return byLeague.singleOrNull()
    }
}
