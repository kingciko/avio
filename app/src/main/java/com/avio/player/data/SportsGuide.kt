package com.avio.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

/**
 * Sport events from the playlist's own programme guide.
 *
 * Instead of guessing which channel shows a match, the guide of sports
 * channels is read, every programme is classified
 * (which sport, is it really a match and not highlights/news), and the same
 * match on several channels (HD/UHD/backup, different providers) becomes one
 * event with all its channels.
 */
enum class Sport(val label: String, val icon: String, val terms: Regex) {
    FOOTBALL("Fußball", "⚽", rx(
        "fu(ß|ss)ball|soccer|futbol|calcio|bundesliga|2\\. liga|3\\. liga|dfb|pokal|champions league|europa league|" +
            "conference league|premier league|la ?liga|serie a|ligue 1|eredivisie|primeira liga|s(ü|u)per lig|tff|uefa|fifa|" +
            "nations league|em-quali|wm-quali|copa|mls|spieltag|derby|frauen-bundesliga|carabao|fa cup|coppa italia|copa del rey"
    )),
    BASKETBALL("Basketball", "🏀", rx("basketball|basketbol|nba|wnba|euroleague|eurocup|bbl|easycredit")),
    ICE_HOCKEY("Eishockey", "🏒", rx("eishockey|ice hockey|buz hokeyi|\\bnhl\\b|penny del|\\bdel2\\b|\\bkhl\\b|hockey")),
    TENNIS("Tennis", "🎾", rx("tennis|\\batp\\b|\\bwta\\b|wimbledon|roland garros|us open|australian open|davis cup|billie jean king")),
    AMERICAN_FOOTBALL("American Football", "🏈", rx("american football|\\bnfl\\b|ncaa football|super bowl|\\belf\\b|college football")),
    MOTORSPORT("Motorsport", "🏎", rx("formel 1|formula 1|formula one|\\bf1\\b|grand prix|motogp|moto2|nascar|indycar|\\bdtm\\b|rallye|rally|formel e|formula e|le mans|superbike")),
    FIGHT("Kampfsport", "🥊", rx("\\bufc\\b|\\bmma\\b|boxen|boxing|boks|kickbox|wrestling|\\bwwe\\b|\\baew\\b|bellator|\\bpfl\\b")),
    HANDBALL("Handball", "🤾", rx("handball|hentbol|\\bhbl\\b")),
    VOLLEYBALL("Volleyball", "🏐", rx("volleyball|voleybol|beachvolleyball")),
    DARTS("Darts", "🎯", rx("darts|\\bpdc\\b")),
    SNOOKER("Snooker", "🎱", rx("snooker")),
    WINTER("Wintersport", "⛷", rx("biathlon|ski alpin|skispringen|ski jumping|langlauf|nordische kombination|rodeln|eiskunstlauf|eisschnelllauf|bobsport|zweierbob|viererbob")),
    CYCLING("Radsport", "🚴", rx("radsport|cycling|tour de france|giro d|vuelta")),
    GOLF("Golf", "⛳", rx("\\bgolf\\b|\\bpga\\b|ryder cup|dp world tour")),
    RUGBY("Rugby", "🏉", rx("rugby|six nations")),
    ATHLETICS("Leichtathletik", "🏃", rx("leichtathletik|athletics|diamond league")),
    CRICKET("Cricket", "🏏", rx("cricket|\\bipl\\b|\\bt20\\b")),
    BASEBALL("Baseball", "⚾", rx("baseball|\\bmlb\\b")),
    OTHER("Weiterer Sport", "🏅", Regex("$^"));

    companion object {
        /** Order of checks: specific terms before generic ones ("NFL" before "football"). */
        private val checkOrder = listOf(AMERICAN_FOOTBALL, ICE_HOCKEY, BASKETBALL, MOTORSPORT, TENNIS, FIGHT, HANDBALL,
            VOLLEYBALL, DARTS, SNOOKER, WINTER, CYCLING, GOLF, RUGBY, ATHLETICS, CRICKET, BASEBALL, FOOTBALL)

        fun fromText(text: String): Sport? {
            val value = text.lowercase(Locale.ROOT)
            return checkOrder.firstOrNull { it.terms.containsMatchIn(value) }
        }
    }
}

private fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

/** One match / race / fight with every channel that shows it. */
data class SportEvent(
    val id: String,
    val title: String,
    val sport: Sport,
    val startMs: Long,
    val endMs: Long,
    val competition: String?,
    val channels: List<LiveChannel>,
    /** Game data from the AVIO server (teams, logos, score), when found. */
    val fixture: Fixture? = null,
    internal val description: String? = null,
    /** The guide itself says "live" (title/description). */
    internal val liveMarked: Boolean = false
) {
    /**
     * LIVE only when it is certain: the server reports the game as running,
     * or kickoff (from the fixture) has passed, or the guide marks it live.
     * A replay that merely runs right now is not live.
     */
    /** Channels open shortly before kickoff (not hours ahead), and while it runs. */
    fun canWatch(now: Long = System.currentTimeMillis()) = isLive(now) || now >= startMs - WATCH_EARLY_MS

    /** When the channels open: [WATCH_EARLY_MS] before the start. */
    val opensAt get() = startMs - WATCH_EARLY_MS

    companion object {
        /** Channels can be started 5 minutes before the start. */
        const val WATCH_EARLY_MS = 5 * 60_000L
    }

    fun isLive(now: Long = System.currentTimeMillis()) = when {
        fixture?.live == true -> true
        fixture?.finished == true -> false
        fixture != null -> now in startMs until endMs
        else -> liveMarked && now in startMs until endMs
    }
}

/**
 * Only the wanted sports and leagues: football (top leagues of England, Spain,
 * Italy, France, Germany plus the Turkish Süper Lig), basketball (NBA, German
 * BBL, Turkish Süper Lig), ice hockey (German DEL) and American football (NFL).
 */
internal object SportLeagues {
    private class Rule(val sport: Sport, league: String, country: String) {
        val league = rx(league)
        val country = rx(country)
    }
    private const val GERMANY = "germany|german|deutschland"
    private const val TURKEY = "turkey|t(ü|u)rkiye|turkish|t(ü|u)rkei"
    private const val USA = "usa|united states|america|\\bus\\b"
    private val rules = listOf(
        Rule(Sport.FOOTBALL, "premier league", "england|english"),
        Rule(Sport.FOOTBALL, "la ?liga|primera divisi", "spain|spanish|spanien|españa"),
        Rule(Sport.FOOTBALL, "serie a\\b", "italy|italian|italien|italia"),
        Rule(Sport.FOOTBALL, "ligue 1", "france|french|frankreich"),
        Rule(Sport.FOOTBALL, "bundesliga", GERMANY),
        Rule(Sport.FOOTBALL, "s(ü|u)per ?lig", TURKEY),
        Rule(Sport.BASKETBALL, "\\bnba\\b", USA),
        Rule(Sport.BASKETBALL, "\\bbbl\\b|easycredit|bundesliga", GERMANY),
        Rule(Sport.BASKETBALL, "s(ü|u)per ?lig|basketbol|basketball super league", TURKEY),
        Rule(Sport.ICE_HOCKEY, "\\bdel\\b|penny del", GERMANY),
        Rule(Sport.AMERICAN_FOOTBALL, "\\bnfl\\b", USA)
    )
    /** Second leagues, women, youth, cups and the like of those names. */
    private val excluded = rx(
        "\\b2\\b|\\b[23]\\.|women|frauen|femenin|femminil|f(é|e)minin|kad(ı|i)n|\\bu ?\\d{2}\\b|youth|jugend|reserve|" +
            "\\bcup\\b|pokal|kupa|copa|coppa|coupe|g league|summer league|preseason|pre-season|wnba|\\bdel ?2\\b"
    )

    /** International competitions (any country): European cups, national teams, top tournaments. */
    private val international = mapOf(
        Sport.FOOTBALL to rx(
            "champions league|europa league|conference league|uefa super ?cup|nations league|world cup|weltmeisterschaft|\\bwm\\b|" +
                "euro(pean)? championship|europameisterschaft|\\bem\\b|\\beuro 20\\d\\d|copa am(é|e)rica|club world cup|" +
                "qualif|quali\\b|friendl|l(ä|a)nderspiel|testspiel|international"
        ),
        Sport.BASKETBALL to rx(
            "euro ?league|euro ?cup|\\bfiba\\b|eurobasket|world cup|weltmeisterschaft|olympi|champions league|final four"
        )
    )
    /** Not the first teams: women, youth, reserves, club friendlies. */
    private val notSenior = rx(
        "women|frauen|femenin|femminil|f(é|e)minin|kad(ı|i)n|\\bu ?\\d{2}\\b|youth|jugend|junior|reserve|friendlies clubs|club friendl|vereine|\\bafc\\b|caf\\b|concacaf|conmebol libertadores|asia|africa"
    )

    /** National cups of the wanted football countries (the cup filter below would drop them). */
    private val cups = listOf(
        Rule(Sport.FOOTBALL, "dfb[ -]?pokal", GERMANY),
        Rule(Sport.FOOTBALL, "\\bfa cup\\b", "england|english"),
        Rule(Sport.FOOTBALL, "copa del rey", "spain|spanish|spanien|españa"),
        Rule(Sport.FOOTBALL, "coppa italia", "italy|italian|italien|italia"),
        Rule(Sport.FOOTBALL, "coupe de france", "france|french|frankreich"),
        Rule(Sport.FOOTBALL, "t(ü|u)rkiye kupas|ziraat|turkish cup|^\\s*cup\\s*$", TURKEY)
    )

    fun wanted(event: SportEvent): Boolean {
        val f = event.fixture
        val league = f?.league ?: event.competition
        val text = (league ?: "") + " " + if (f == null) event.title + " " + event.description.orEmpty().take(200) else ""
        if (text.isBlank()) return false
        international[event.sport]?.let { rx ->
            if (rx.containsMatchIn(text) && !notSenior.containsMatchIn(league.orEmpty())) return true
        }
        if (!notSenior.containsMatchIn(league.orEmpty()) && cups.any { matches(it, event, text, league) }) return true
        if (excluded.containsMatchIn(league.orEmpty())) return false
        return rules.any { matches(it, event, text, league) }
    }

    // The country decides between same-named leagues (Serie A in Brazil, Premier League elsewhere …).
    private fun matches(r: Rule, event: SportEvent, text: String, league: String?): Boolean {
        val country = event.fixture?.country
        return r.sport == event.sport && r.league.containsMatchIn(text) &&
            (country == null || r.country.containsMatchIn(country) || r.country.containsMatchIn(league.orEmpty()))
    }
}

object SportsGuide {
    /** Channels whose name or group says "sport" (generic sports broadcasters). */
    private val sportsChannel = rx(
        "\\bsports?\\b|\\bspor\\b|sport ?\\d|dazn|eurosport|\\bbein\\b|sky sport|tnt sport|\\bespn|sportdigital|magenta ?sport|" +
            "sport1|servus|s sport|tivibu spor|exxen|setanta|arena sport|premier sports|canal\\+ ?sport|ziggo sport|viaplay|" +
            "\\bnba tv|nfl network|\\bmotorvision|\\bsportklub|fight|ufc|\\bpdc\\b|\\bwwe\\b"
    )
    /** Not a live event: highlights, replays, news, talk shows, downtime. */
    private val nonEvent = rx(
        "highlights?|zusammenfassung|wiederholung|\\bwh(g)?\\b|r(ü|u)ckblick|magazin|news|nachrichten|vorbericht|vorschau|preview|" +
            "analyse|talk|doku|dokumentation|reportage|best of|classics?|klassiker|teleshopping|sendeschluss|sendepause|" +
            "off air|no signal|replay|re-?run|(ö|o)zet|tekrar|haber|program sonu|kein programm|to be announced|\\btba\\b"
    )
    /** Replays that only say so in the description or with a short tag. */
    private val replayHint = rx(
        "wiederholung|aufzeichnung|zeitversetzt|\\bwdh\\b|\\(w\\)|vom vortag|tekrar|\\breplay\\b|\\bre-?air\\b|" +
            "\\brediffusion\\b|\\bdiferido\\b|\\bdifferita\\b|\\bfrom (yesterday|last night)\\b|delayed"
    )
    /** The guide says it is live. */
    private val liveMark = rx("\\blive\\b|\\bcanl(ı|i)\\b|\\bdirekt\\b|en direct|en vivo|in diretta|\\bdiretta\\b|\\(l\\)|liveübertragung|live-übertragung")
    /** "A vs B", "A – B", "A - B", "A gegen B". */
    private val matchup = rx("\\S\\s+(vs\\.?|v\\.?|gegen|–|—|-)\\s+\\S")
    /** Words that make a programme on a generic sports channel an event. */
    private val liveCue = rx("\\blive\\b|\\bcanl(ı|i)\\b|grand prix|rennen|qualifying|training|finale|halbfinale|viertelfinale|spieltag|\\bmatch\\b|\\bspiel\\b|turnier|\\bgp\\b")
    private val competitions = listOf(
        "Champions League", "Europa League", "Conference League", "2. Bundesliga", "3. Liga", "Bundesliga", "DFB-Pokal",
        "Premier League", "LaLiga", "La Liga", "Serie A", "Ligue 1", "Eredivisie", "Süper Lig", "Super Lig", "Nations League",
        "NBA", "Euroleague", "NHL", "DEL", "NFL", "Formel 1", "Formula 1", "MotoGP", "UFC", "Wimbledon", "ATP", "WTA", "PDC"
    ).map { it to Regex("\\b${Regex.escape(it)}\\b", RegexOption.IGNORE_CASE) }
    /** Same channel in several qualities: one guide request is enough. */
    private val qualityTag = rx("\\b(uhd|fhd|hd|sd|4k|8k|hevc|h265|raw|backup|alt|\\d{3,4}p)\\b|[|\\[\\]()]")

    private var cache: Pair<String, Pair<Long, List<SportEvent>>>? = null
    private const val CACHE_MS = 10 * 60_000L
    /** At most this many guide requests to the provider per refresh. */
    private const val MAX_REQUESTS = 120
    private const val GUIDE_BUDGET_MS = 25_000L

    /** Events from now until the end of tomorrow, live first, then by start time. */
    suspend fun events(catalog: LiveCatalog, playlistId: String, force: Boolean = false): List<SportEvent> = withContext(Dispatchers.Default) {
        val now = System.currentTimeMillis()
        cache?.let { (id, value) -> if (!force && id == playlistId && now - value.first < CACHE_MS) return@withContext value.second }
        val channels = runCatching { catalog.channels(null) }.getOrDefault(emptyList())
        val groups = runCatching { catalog.groups() }.getOrDefault(emptyList()).associate { it.id to it.name }
        val end = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 2); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
        }.timeInMillis

        // Which channels to read: sports channels via the provider (one per quality family),
        // every channel that has the free extra guide (already in memory).
        val sportsChannels = channels.filter { sportsChannel.containsMatchIn(it.name + " " + groups[it.groupId].orEmpty()) }
        val families = sportsChannels.groupBy { baseName(it.name) }
        val representatives = families.values.map { it.first() }.take(MAX_REQUESTS)
        val started = System.currentTimeMillis()
        // The server's schedule in parallel, not after the provider's guide.
        val fixturesJob = async(Dispatchers.IO) { runCatching { SportsFixtures.load(force) }.getOrDefault(emptyList()) }
        // Provider guide of the sports channels: whatever arrived within [GUIDE_BUDGET_MS]
        // (a slow or unreachable provider must not hold up the sport row for minutes).
        val providerGuide = java.util.concurrent.ConcurrentHashMap<String, NowNext>()
        val gate = Semaphore(6)
        // Started outside this coroutine: a blocking request cannot delay the timeout,
        // late answers still warm the EPG cache for the next round.
        val requests = representatives.map { channel ->
            Catalogs.scope.async {
                gate.withPermit { runCatching { catalog.nowNext(channel) }.getOrNull()?.let { providerGuide[channel.key] = it } }
            }
        }
        kotlinx.coroutines.withTimeoutOrNull(GUIDE_BUDGET_MS) { requests.awaitAll() } ?: AppLog.w("Sport", "Anbieter-EPG zu langsam: ${providerGuide.size} von ${representatives.size} Sendern nach ${GUIDE_BUDGET_MS / 1000} s")

        val index = EventIndex()
        for (channel in channels) {
            val family = if (sportsChannel.containsMatchIn(channel.name + " " + groups[channel.groupId].orEmpty()))
                families[baseName(channel.name)]?.firstOrNull() else null
            val guide = family?.let { providerGuide[it.key] } ?: ExtraEpg.nowNext(channel) ?: continue
            val channelText = channel.name + " " + groups[channel.groupId].orEmpty()
            val channelSport = Sport.fromText(channelText)
            val genericSports = family != null
            val programmes = listOfNotNull(guide.now, guide.next) + guide.later
            for (p in programmes.distinctBy { it.title to it.startMs }) {
                if (p.endMs <= now || p.startMs >= end || p.endMs <= p.startMs || p.title.isBlank()) continue
                val sport = classify(p, channelSport, genericSports) ?: continue
                index.add(sport, p, channel, competition("${p.title} ${p.description.orEmpty()}"))
            }
        }
        val fixtures = fixturesJob.await()
        val events = withFixtures(index.events(), fixtures, now, channels, end).filter(SportLeagues::wanted).sortedWith(compareByDescending<SportEvent> { it.isLive(now) }.thenBy { it.startMs }.thenBy { it.title })
        AppLog.i("Sport", "${events.size} Events (${fixtures.size} Spiele, ${providerGuide.size} Sport-Sender mit EPG) in ${System.currentTimeMillis() - started} ms")
        cache = playlistId to (now to events)
        events
    }

    /**
     * Cross-checks the guide with the server's schedule: an event is shown
     * only when a real game/race of that sport starts at that time and the
     * programme on that channel covers the start (teams, tournament or sport
     * fit). Replays of earlier games have no fixture at that time and are
     * dropped. The same game on several channels becomes one event with the
     * official names, kickoff, league, logos and score.
     *
     * Sports the schedule has nothing for at all (e.g. winter sports) are kept
     * only when the guide explicitly marks them live and they run now or
     * within the next two hours.
     */
    internal fun withFixtures(
        events: List<SportEvent>,
        fixtures: List<Fixture>,
        now: Long,
        channels: List<LiveChannel> = emptyList(),
        until: Long = now + 48 * 60 * 60_000L
    ): List<SportEvent> {
        // Without a schedule entry only what the guide itself calls live, running now or within 2 hours.
        val unconfirmed = { e: SportEvent -> e.liveMarked && e.sport != Sport.OTHER && e.startMs < now + 2 * 60 * 60_000L }
        if (fixtures.isEmpty()) return events.filter(unconfirmed)
        val covered = fixtures.map { it.sport }.toSet()
        val byFixture = LinkedHashMap<String, SportEvent>()
        val rest = ArrayList<SportEvent>()
        for (e in events) {
            val f = FixtureMatcher.match(e.sport, e.title, e.description, e.startMs, e.endMs, fixtures)
            if (f == null) {
                if (e.sport !in covered && unconfirmed(e)) rest += e
                continue
            }
            val merged = byFixture[f.id]?.let { old ->
                old.copy(channels = (old.channels + e.channels).distinctBy { it.key }, endMs = maxOf(old.endMs, e.endMs))
            } ?: e.copy(
                id = "fx|" + f.id,
                title = if (f.hasTeams) f.home + " – " + f.away else f.title ?: e.title,
                sport = f.sport,
                startMs = f.startMs,
                endMs = maxOf(e.endMs, f.startMs + 60 * 60_000L),
                competition = f.league ?: e.competition,
                fixture = f
            )
            byFixture[f.id] = merged
        }
        // TV listings: the schedule knows the broadcaster, the playlist has that channel.
        if (channels.isNotEmpty() && fixtures.any { it.tv.isNotEmpty() }) {
            val byName = HashMap<String, MutableList<LiveChannel>>()
            channels.forEach { c -> ExtraEpg.keys(c.name).firstOrNull()?.let { byName.getOrPut(it) { ArrayList() }.add(c) } }
            for (f in fixtures) {
                if (f.tv.isEmpty() || f.finished || f.startMs >= until || f.startMs < now - 3 * 60 * 60_000L) continue
                val tvChannels = f.tv.flatMap { name -> ExtraEpg.keys(name).firstOrNull()?.let { byName[it] }.orEmpty() }
                if (tvChannels.isEmpty()) continue
                val old = byFixture[f.id]
                byFixture[f.id] = old?.copy(channels = (old.channels + tvChannels).distinctBy { it.key }) ?: SportEvent(
                    id = "fx|" + f.id,
                    title = if (f.hasTeams) f.home + " – " + f.away else f.title ?: f.league ?: f.sport.label,
                    sport = f.sport,
                    startMs = f.startMs,
                    endMs = f.startMs + (if (f.sport == Sport.FOOTBALL) 2 else 3) * 60 * 60_000L,
                    competition = f.league,
                    channels = tvChannels.distinctBy { it.key },
                    fixture = f
                )
            }
        }
        return byFixture.values.filter { it.fixture?.finished != true && it.endMs > now } + rest
    }

    /** Sport of a programme, or null when it is not a live event. */
    internal fun classify(p: EpgProgram, channelSport: Sport?, sportsChannel: Boolean): Sport? {
        val title = p.title
        if (nonEvent.containsMatchIn(title) || replayHint.containsMatchIn(title)) return null
        if (replayHint.containsMatchIn(p.description.orEmpty().take(300))) return null
        val bySport = Sport.fromText(title) ?: Sport.fromText(p.description.orEmpty().take(200))
        val eventLike = matchup.containsMatchIn(title) || liveCue.containsMatchIn(title)
        return when {
            // A sport word in the title plus a matchup/live cue: an event on any channel (also ARD/ZDF).
            bySport != null && (eventLike || sportsChannel) -> bySport
            // Generic sports channel: needs a matchup or live cue, sport from the channel if unknown.
            sportsChannel && eventLike -> bySport ?: channelSport ?: Sport.OTHER
            else -> null
        }
    }

    private fun competition(text: String) = competitions.firstOrNull { it.second.containsMatchIn(text) }?.first

    private fun baseName(name: String) = name.lowercase(Locale.ROOT)
        .replace(Regex("^\\s*[a-z]{2,3}\\s*[|:\\-]\\s*"), "")
        .replace(qualityTag, " ").replace(Regex("[^\\p{L}\\p{N}+]+"), " ").trim()

    /** "Fußball: Bundesliga – Bayern München vs. Borussia Dortmund (Live)" → "bayern münchen vs borussia dortmund". */
    internal fun identity(title: String): String {
        var t = title.lowercase(Locale.ROOT)
        t = t.replace(Regex("\\((live|hd|uhd|4k|ov|dt\\.?|de)\\)|\\[(live|hd)]"), " ")
        t = t.replace(Regex("^\\s*live\\s*[:\\-]\\s*"), "")
        // Prefixes like "Fußball: Bundesliga: " – keep the part with the matchup.
        val parts = t.split(':')
        if (parts.size > 1) t = parts.lastOrNull { matchup.containsMatchIn(it) } ?: parts.last()
        t = t.replace(Regex("\\s+(vs\\.?|v\\.?|gegen|–|—|-)\\s+"), " vs ")
        return t.replace(Regex("[^\\p{L}\\p{N} ]+"), " ").replace(Regex("\\s+"), " ").trim()
    }

    /** Merges the same programme on several channels (start ±15 min, at least half overlapping). */
    private class EventIndex {
        private class Entry(var event: SportEvent) { val channels = LinkedHashMap<String, LiveChannel>() }
        private val groups = LinkedHashMap<String, MutableList<Entry>>()

        fun add(sport: Sport, p: EpgProgram, channel: LiveChannel, competition: String?) {
            val key = sport.name + "|" + identity(p.title)
            val list = groups.getOrPut(key) { mutableListOf() }
            val entry = list.firstOrNull {
                val a = it.event
                val overlap = minOf(a.endMs, p.endMs) - maxOf(a.startMs, p.startMs)
                kotlin.math.abs(a.startMs - p.startMs) <= 15 * 60_000L && overlap > 0 &&
                    overlap >= minOf(a.endMs - a.startMs, p.endMs - p.startMs) / 2
            } ?: Entry(SportEvent("$key|${p.startMs}", cleanTitle(p.title), sport, p.startMs, p.endMs, competition, emptyList(),
                description = p.description,
                liveMarked = liveMark.containsMatchIn(p.title) || liveMark.containsMatchIn(p.description.orEmpty().take(120))))
                .also(list::add)
            entry.channels.putIfAbsent(channel.key, channel)
            if (!entry.event.liveMarked && (liveMark.containsMatchIn(p.title) || liveMark.containsMatchIn(p.description.orEmpty().take(120))))
                entry.event = entry.event.copy(liveMarked = true)
            if (entry.event.competition == null && competition != null) entry.event = entry.event.copy(competition = competition)
        }

        fun events() = groups.values.flatten().map { it.event.copy(channels = it.channels.values.toList()) }
    }

    private fun cleanTitle(title: String) = title.replace(Regex("^\\s*live\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s*\\((live|hd)\\)\\s*", RegexOption.IGNORE_CASE), " ").trim()
}
