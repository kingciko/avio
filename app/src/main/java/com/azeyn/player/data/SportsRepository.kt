package com.azeyn.player.data

import com.azeyn.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class Fixture(
    val id: String,
    val sport: String,
    val league: String,
    val home: String,
    val away: String,
    /** Kick-off in epoch millis, 0 if unknown. */
    val startMs: Long,
    val status: String?
) {
    val title: String get() = if (home.isNotBlank() && away.isNotBlank()) "$home – $away" else home + away
    val isLive: Boolean
        get() {
            val s = status?.lowercase(Locale.ROOT) ?: return false
            return s.contains("live") || s == "1h" || s == "2h" || s == "ht"
        }
}

/** Today's fixtures from TheSportsDB and matching of fixtures to live channels. */
object SportsRepository {
    private val sports = listOf("Soccer", "Basketball", "Ice Hockey", "American Football", "Fighting")
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    @Volatile private var cached: Pair<String, List<Fixture>>? = null

    suspend fun today(): List<Fixture> {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date())
        cached?.let { (savedDay, list) -> if (savedDay == day) return list }
        val all = coroutineScope {
            sports.map { sport -> async(Dispatchers.IO) { runCatching { forSport(day, sport) }.getOrDefault(emptyList()) } }
                .awaitAll().flatten()
        }.sortedWith(compareBy({ if (it.startMs == 0L) Long.MAX_VALUE else it.startMs }, { it.title }))
        if (all.isNotEmpty()) cached = day to all
        return all
    }

    private fun forSport(day: String, sport: String): List<Fixture> {
        val key = BuildConfig.SPORTSDB_KEY.ifBlank { "3" }
        val url = HttpUrl.Builder().scheme("https").host("www.thesportsdb.com")
            .addPathSegments("api/v1/json/$key/eventsday.php")
            .addQueryParameter("d", day)
            .addQueryParameter("s", sport)
            .build()
        http.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val events = JSONObject(response.body?.string() ?: return emptyList()).optJSONArray("events") ?: return emptyList()
            return (0 until events.length()).mapNotNull { i ->
                val e = events.optJSONObject(i) ?: return@mapNotNull null
                val home = e.optString("strHomeTeam").trim().takeIf { it != "null" }.orEmpty()
                val away = e.optString("strAwayTeam").trim().takeIf { it != "null" }.orEmpty()
                if (home.isEmpty() && away.isEmpty()) return@mapNotNull null
                Fixture(
                    id = e.optString("idEvent", "$home-$away"),
                    sport = sport,
                    league = e.optString("strLeague").takeIf { it != "null" }.orEmpty(),
                    home = home,
                    away = away,
                    startMs = parseStart(e),
                    status = e.optString("strStatus").takeIf { it.isNotBlank() && it != "null" }
                )
            }
        }
    }

    private fun parseStart(e: JSONObject): Long {
        val utc = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val stamp = e.optString("strTimestamp").takeIf { it.isNotBlank() && it != "null" }
        if (stamp != null) runCatching { return utc.parse(stamp.take(19))!!.time }
        val date = e.optString("dateEvent")
        val time = e.optString("strTime")
        if (date.isNotBlank() && time.isNotBlank() && date != "null" && time != "null") {
            runCatching { return utc.parse("${date}T${time.take(8)}")!!.time }
        }
        return 0L
    }

    // ---- fixture -> channel matching ----

    /** League (lower-case substring) -> typical broadcaster name fragments. Edit for your provider. */
    private val broadcasters: Map<String, List<String>> = mapOf(
        "bundesliga" to listOf("Sky Sport Bundesliga", "Sky Sport Top", "DAZN"),
        "2. bundesliga" to listOf("Sky Sport", "Sat.1"),
        "dfb" to listOf("ARD", "ZDF", "Sky Sport"),
        "champions league" to listOf("DAZN", "Amazon Prime", "Sky Sport"),
        "europa league" to listOf("RTL", "DAZN"),
        "conference league" to listOf("RTL", "DAZN"),
        "premier league" to listOf("Sky Sports", "TNT Sports"),
        "la liga" to listOf("DAZN"),
        "laliga" to listOf("DAZN"),
        "serie a" to listOf("DAZN", "Sky Sport"),
        "ligue 1" to listOf("DAZN"),
        "super lig" to listOf("beIN Sports", "beIN", "Bein Sport"),
        "süper lig" to listOf("beIN Sports", "beIN", "Bein Sport"),
        "nba" to listOf("NBA TV", "DAZN", "Sky Sport"),
        "nfl" to listOf("DAZN", "RTL", "ran", "NFL"),
        "nhl" to listOf("NHL", "DAZN", "Sky Sport"),
        "ufc" to listOf("DAZN", "TNT Sports"),
        "boxing" to listOf("DAZN", "Sky Sport")
    )

    /** Channels that probably show [fixture], best match first. */
    fun matchChannels(fixture: Fixture, channels: List<LiveChannel>, limit: Int = 15): List<LiveChannel> {
        val league = fixture.league.lowercase(Locale.ROOT)
        val hintTokens = broadcasters.filterKeys { league.contains(it) }.values.flatten()
            .flatMap(::tokens).toSet()
        val nameTokens = listOf(fixture.league, fixture.home, fixture.away).flatMap(::tokens).toSet()
        if (hintTokens.isEmpty() && nameTokens.isEmpty()) return emptyList()
        return channels.map { channel ->
            val name = normalize(channel.name)
            val score = hintTokens.count { name.contains(it) } * 3 + nameTokens.count { name.contains(it) }
            channel to score
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    private fun tokens(value: String): List<String> = normalize(value).split(' ').filter { it.length >= 3 }

    private fun normalize(value: String): String = value.lowercase(Locale.ROOT)
        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
        .replace(Regex("[^a-z0-9]+"), " ").trim()
}
