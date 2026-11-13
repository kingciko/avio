package com.azeyn.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** One segment; a missing start means "from the beginning", a missing end "until the end". */
data class Segment(val startMs: Long?, val endMs: Long?)

data class EpisodeSegments(
    val intro: List<Segment>,
    val recap: List<Segment>,
    val credits: List<Segment>,
    val preview: List<Segment>
)

/**
 * Community timestamps for intros, recaps and credits from TheIntroDB
 * (api.theintrodb.org/v4/media). No key needed; results are kept in memory
 * so each episode is asked for only once per app start.
 *
 * Licence note: TheIntroDB allows free use only in non-commercial
 * client-side apps; commercial use needs a separate agreement.
 */
object IntroDbClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
    private val cache = HashMap<String, EpisodeSegments?>()

    suspend fun episode(tmdbId: String, season: Int, episode: Int, durationMs: Long?): EpisodeSegments? {
        val key = "$tmdbId/$season/$episode"
        synchronized(cache) { if (cache.containsKey(key)) return cache[key] }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val url = HttpUrl.Builder().scheme("https").host("api.theintrodb.org")
                    .addPathSegments("v4/media")
                    .addQueryParameter("tmdb_id", tmdbId)
                    .addQueryParameter("season", season.toString())
                    .addQueryParameter("episode", episode.toString())
                    .apply { if (durationMs != null && durationMs > 0) addQueryParameter("duration_ms", durationMs.toString()) }
                    .build()
                http.newCall(Request.Builder().url(url).header("Accept", "application/json").get().build()).execute().use { response ->
                    if (response.code == 404) return@runCatching null
                    if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
                    parse(JSONObject(response.body.string()))
                }
            }
        }
        // Network errors are not cached, so a later try can still succeed.
        if (result.isFailure) return null
        val value = result.getOrNull()
        synchronized(cache) { cache[key] = value }
        return value
    }

    private fun parse(root: JSONObject): EpisodeSegments = EpisodeSegments(
        intro = segments(root.optJSONArray("intro")),
        recap = segments(root.optJSONArray("recap")),
        credits = segments(root.optJSONArray("credits")),
        preview = segments(root.optJSONArray("preview"))
    )

    private fun segments(array: JSONArray?): List<Segment> {
        array ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            fun ms(name: String): Long? = if (o.isNull(name) || !o.has(name)) null else o.optLong(name)
            Segment(ms("start_ms"), ms("end_ms"))
        }
    }
}
