package com.azeyn.player.data

import com.azeyn.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class CastMember(val id: Long, val name: String, val role: String?, val photoUrl: String?)

/** Titles an actor played in, as plain names (matched against the library later). */
data class ActorTitles(val movies: List<String>, val series: List<String>)

/**
 * Cast with photos and actors' other titles from TMDB. Works with a v3 API
 * key or a v4 read token (secret TMDB_API_KEY at build time); without one the
 * app falls back to the provider's cast text.
 */
object TmdbClient {
    private val key = BuildConfig.TMDB_KEY.trim()
    /** Via the AVIO server (key stays there) or directly with a built-in key. */
    val available get() = key.isNotEmpty() || AvioCloud.offers("tmdb")

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
    private val cache = HashMap<String, Any?>()

    suspend fun cast(tmdbId: String?, title: String, year: String?, series: Boolean): List<CastMember> {
        if (!available) return emptyList()
        val id = tmdbId ?: findId(title, year, series) ?: return emptyList()
        val path = if (series) "tv/$id/aggregate_credits" else "movie/$id/credits"
        val root = get(path) ?: return emptyList()
        val cast = root.optJSONArray("cast") ?: return emptyList()
        return (0 until minOf(cast.length(), 20)).mapNotNull { i ->
            val o = cast.optJSONObject(i) ?: return@mapNotNull null
            val role = if (series) o.optJSONArray("roles")?.optJSONObject(0)?.optString("character") else o.optString("character")
            CastMember(
                id = o.optLong("id"),
                name = o.optString("name"),
                role = role?.takeIf { it.isNotBlank() },
                photoUrl = o.optString("profile_path").takeIf { it.isNotBlank() && it != "null" }
                    ?.let { "https://image.tmdb.org/t/p/w185$it" }
            )
        }
    }

    suspend fun actorTitles(personId: Long): ActorTitles {
        val root = get("person/$personId/combined_credits") ?: return ActorTitles(emptyList(), emptyList())
        val cast = root.optJSONArray("cast") ?: return ActorTitles(emptyList(), emptyList())
        val movies = ArrayList<String>()
        val series = ArrayList<String>()
        for (i in 0 until cast.length()) {
            val o = cast.optJSONObject(i) ?: continue
            when (o.optString("media_type")) {
                "movie" -> listOf(o.optString("title"), o.optString("original_title")).filter { it.isNotBlank() }.forEach(movies::add)
                "tv" -> listOf(o.optString("name"), o.optString("original_name")).filter { it.isNotBlank() }.forEach(series::add)
            }
        }
        return ActorTitles(movies, series)
    }

    /**
     * YouTube keys of trailers, best first: in the app/system language, then
     * English, then others; trailers before teasers, official ones first.
     */
    suspend fun trailerKeys(tmdbId: String?, title: String, year: String?, series: Boolean): List<String> {
        val id = tmdbId?.takeIf { it.isNotBlank() } ?: findId(title, year, series) ?: return emptyList()
        val lang = AppLanguage.code()
        val root = get(
            (if (series) "tv/" else "movie/") + id + "/videos",
            "language" to AppLanguage.tag(),
            "include_video_language" to listOf(lang, "en", "null").distinct().joinToString(",")
        ) ?: return emptyList()
        val results = root.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { results.optJSONObject(it) }
            .filter { it.optString("site").equals("YouTube", true) && it.optString("key").isNotBlank() }
            .sortedWith(compareBy(
                { when (it.optString("iso_639_1")) { lang -> 0; "en" -> 1; else -> 2 } },
                { when (it.optString("type")) { "Trailer" -> 0; "Teaser" -> 1; else -> 2 } },
                { if (it.optBoolean("official")) 0 else 1 },
                { -it.optInt("size") }
            ))
            .map { it.optString("key") }
            .distinct()
            .also { keys ->
                // Remember each video's language (for subtitles in the trailer player).
                (0 until results.length()).mapNotNull { results.optJSONObject(it) }.forEach { o ->
                    o.optString("iso_639_1").takeIf { it.isNotBlank() && it != "null" }?.let { videoLanguages[o.optString("key")] = it }
                }
            }
    }

    /** Language of a YouTube trailer as listed by TMDB (ISO 639-1), if known. */
    val videoLanguages = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * Age rating in years (German FSK first, else the US rating translated
     * cautiously), or null when unknown.
     */
    suspend fun ageRating(tmdbId: String?, title: String, year: String?, series: Boolean): Int? {
        val id = tmdbId?.takeIf { it.isNotBlank() } ?: findId(title, year, series) ?: return null
        val root = get(if (series) "tv/$id/content_ratings" else "movie/$id/release_dates") ?: return null
        val results = root.optJSONArray("results") ?: return null
        val byCountry = HashMap<String, List<String>>()
        for (i in 0 until results.length()) {
            val r = results.optJSONObject(i) ?: continue
            val country = r.optString("iso_3166_1")
            val ratings = if (series) listOf(r.optString("rating")) else {
                val dates = r.optJSONArray("release_dates")
                (0 until (dates?.length() ?: 0)).mapNotNull { dates?.optJSONObject(it)?.optString("certification") }
            }
            byCountry[country] = ratings.filter { it.isNotBlank() }
        }
        fun german(list: List<String>?) = list?.mapNotNull { it.filter(Char::isDigit).toIntOrNull() }?.maxOrNull()
        fun us(list: List<String>?) = list?.mapNotNull {
            when (it.uppercase().replace(" ", "")) {
                "G", "TV-Y", "TV-G" -> 0
                "PG", "TV-Y7", "TV-PG" -> 6
                "PG-13" -> 12
                "TV-14", "R" -> 16
                "NC-17", "TV-MA" -> 18
                else -> null
            }
        }?.maxOrNull()
        return german(byCountry["DE"]) ?: german(byCountry["AT"]) ?: us(byCountry["US"])
    }

    /** Posters found by title (null = nothing found), kept for the app run. */
    private val posterCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * Poster for a title from TMDB, for providers that send none
     * ("DE - Other Mommy (2026)" → search "Other Mommy", year 2026).
     */
    suspend fun posterFor(title: String, series: Boolean): String? {
        if (!available) return null
        val key = (if (series) "s:" else "m:") + title
        posterCache[key]?.let { return it.ifEmpty { null } }
        val year = Regex("\\((19|20)\\d{2}\\)").find(title)?.value?.trim('(', ')')
        val clean = LibraryTitles.clean(title)
        if (clean.isBlank()) return null
        val root = get(if (series) "search/tv" else "search/movie", "query" to clean,
            (if (series) "first_air_date_year" else "year") to year)
        val path = root?.optJSONArray("results")?.optJSONObject(0)?.optString("poster_path")
            ?.takeIf { it.isNotBlank() && it != "null" }
        val url = path?.let { "https://image.tmdb.org/t/p/w342$it" }
        posterCache[key] = url.orEmpty()
        return url
    }

    /** Wide backdrop images of this week's popular films and series (for the dashboard background). */
    suspend fun trendingBackdrops(): List<String> {
        if (!available) return emptyList()
        val results = get("trending/all/week")?.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { results.optJSONObject(it)?.optString("backdrop_path") }
            .filter { it.isNotBlank() && it != "null" }
            .map { "https://image.tmdb.org/t/p/w1280$it" }
    }

    private suspend fun findId(title: String, year: String?, series: Boolean): String? {
        val clean = LibraryTitles.clean(title)
        if (clean.isBlank()) return null
        val root = get(
            if (series) "search/tv" else "search/movie",
            "query" to clean,
            (if (series) "first_air_date_year" else "year") to year?.take(4)
        ) ?: return null
        return root.optJSONArray("results")?.optJSONObject(0)?.optLong("id")?.takeIf { it > 0 }?.toString()
    }

    private suspend fun get(path: String, vararg params: Pair<String, String?>): JSONObject? {
        val cacheKey = path + params.joinToString { "${it.first}=${it.second}" }
        synchronized(cache) { if (cache.containsKey(cacheKey)) return cache[cacheKey] as JSONObject? }
        val all = if (params.none { it.first == "language" }) params.toList() + ("language" to AppLanguage.tag()) else params.toList()
        val viaServer = if (AvioCloud.offers("tmdb")) {
            val p = JSONObject().apply { all.forEach { (k, v) -> if (v != null) put(k, v) } }
            AvioCloud.call("tmdb", JSONObject().put("path", path).put("params", p))
                ?.let { runCatching { JSONObject(it) }.getOrNull() }
        } else null
        if (viaServer != null || key.isEmpty()) {
            synchronized(cache) { cache[cacheKey] = viaServer }
            return viaServer
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val url = HttpUrl.Builder().scheme("https").host("api.themoviedb.org")
                    .addPathSegments("3/$path")
                    .apply {
                        if (params.none { it.first == "language" }) addQueryParameter("language", AppLanguage.tag())
                        params.forEach { (k, v) -> if (v != null) addQueryParameter(k, v) }
                        if (key.length <= 40) addQueryParameter("api_key", key)
                    }
                    .build()
                val request = Request.Builder().url(url).get()
                    .apply { if (key.length > 40) header("Authorization", "Bearer $key") }
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        AppLog.w("TMDB", "$path → HTTP ${response.code}")
                        null
                    } else JSONObject(response.body.string())
                }
            }.onFailure { AppLog.w("TMDB", "$path fehlgeschlagen", it) }.getOrNull()
        }
        synchronized(cache) { cache[cacheKey] = result }
        return result
    }
}

/** Turns provider titles like "NF - Janelle James: How Romantic (2026)" into comparable names. */
object LibraryTitles {
    private val prefix = Regex("^\\s*(\\[[^]]*]|\\|[^|]*\\||[A-Z0-9]{1,6}(-[A-Z0-9]{1,6})?\\s*[-:|])\\s*")
    private val brackets = Regex("[(\\[][^)\\]]*[)\\]]")

    fun clean(title: String): String {
        var t = title
        repeat(3) { t = prefix.replace(t, "") }
        return brackets.replace(t, " ").replace(Regex("\\s+"), " ").trim()
    }

    fun key(title: String): String =
        clean(title).lowercase()
            .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
            .replace(Regex("[^a-z0-9]+"), " ").trim()
}
