package com.azeyn.player.data

import com.azeyn.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Talks to a Plex Media Server: libraries, movies, shows, details and every
 * version (Media/Part) of a title, played directly from the server.
 * [playlist].endpoint is the server address, [playlist].secret the token.
 */
class PlexClient(private val playlist: PlaylistConfig, private val clientId: String) {
    private val base = playlist.endpoint.trim().trimEnd('/')
    private val token = playlist.secret.orEmpty()

    suspend fun get(path: String, vararg params: Pair<String, String>): JSONObject = withContext(Dispatchers.IO) {
        val url = "$base/$path".toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        http.newCall(request(url.toString(), clientId).header("X-Plex-Token", token).get().build()).execute().use { response ->
            if (response.code == 401) throw IllegalStateException("Plex: Zugriff abgelehnt – bitte in den Settings neu verbinden.")
            if (!response.isSuccessful) throw IllegalStateException("Plex antwortet mit HTTP ${response.code}.")
            JSONObject(response.body.string()).optJSONObject("MediaContainer") ?: JSONObject()
        }
    }

    /** Libraries with movies or shows: key, title, type ("movie"/"show"). */
    suspend fun views(): List<Triple<String, String, String>> {
        val dirs = get("library/sections").optJSONArray("Directory") ?: JSONArray()
        return (0 until dirs.length()).mapNotNull { i ->
            val d = dirs.optJSONObject(i) ?: return@mapNotNull null
            val type = d.optString("type")
            if (type != "movie" && type != "show") return@mapNotNull null
            Triple(d.optString("key"), d.optString("title"), if (type == "show") "tvshows" else "movies")
        }
    }

    suspend fun items(sectionKey: String): JSONArray =
        get("library/sections/$sectionKey/all", "sort" to "addedAt:desc").optJSONArray("Metadata") ?: JSONArray()

    suspend fun metadata(ratingKey: String): JSONObject =
        get("library/metadata/$ratingKey").optJSONArray("Metadata")?.optJSONObject(0) ?: JSONObject()

    suspend fun episodes(showKey: String): JSONArray =
        get("library/metadata/$showKey/allLeaves").optJSONArray("Metadata") ?: JSONArray()

    fun image(path: String?): String? = path?.takeIf { it.isNotBlank() }?.let { "$base$it?X-Plex-Token=$token" }

    fun part(key: String): String = "$base$key?X-Plex-Token=$token"

    /** Every version of a title as Plex lists it, with resolution, codec, format and size. */
    fun sources(meta: JSONObject): List<StreamChoice> {
        val media = meta.optJSONArray("Media") ?: return emptyList()
        val list = ArrayList<StreamChoice>()
        for (i in 0 until media.length()) {
            val m = media.optJSONObject(i) ?: continue
            val parts = m.optJSONArray("Part") ?: continue
            for (j in 0 until parts.length()) {
                val p = parts.optJSONObject(j) ?: continue
                val key = p.optString("key").takeIf { it.isNotBlank() } ?: continue
                val label = listOfNotNull(
                    m.optString("videoResolution").takeIf { it.isNotBlank() }?.let { if (it.all(Char::isDigit)) "${it}p" else it.uppercase() },
                    m.optString("videoCodec").takeIf { it.isNotBlank() }?.uppercase(),
                    m.optString("audioCodec").takeIf { it.isNotBlank() }?.uppercase(),
                    (p.optString("container").ifBlank { m.optString("container") }).takeIf { it.isNotBlank() }?.uppercase(),
                    p.optLong("size").takeIf { it > 0 }?.let { "%.1f GB".format(java.util.Locale.ROOT, it / 1_073_741_824.0) }
                ).joinToString(" · ").ifBlank { "Version ${list.size + 1}" }
                list += StreamChoice(label, part(key))
            }
        }
        return list
    }

    companion object {
        private val http = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        private fun request(url: String, clientId: String) = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("X-Plex-Product", "AZEYN Player")
            .header("X-Plex-Version", BuildConfig.VERSION_NAME)
            .header("X-Plex-Client-Identifier", clientId)
            .header("X-Plex-Device-Name", "AZEYN Player")
            .header("X-Plex-Platform", "Android")

        /** Starts linking: returns the pin id and the 4-character code to enter on plex.tv/link. */
        suspend fun requestPin(clientId: String): Pair<Long, String> = withContext(Dispatchers.IO) {
            http.newCall(request("https://plex.tv/api/v2/pins?strong=false", clientId).post(ByteArray(0).toRequestBody()).build())
                .execute().use { response ->
                    if (!response.isSuccessful) throw IllegalStateException("plex.tv antwortet mit HTTP ${response.code}.")
                    val json = JSONObject(response.body.string())
                    json.getLong("id") to json.getString("code")
                }
        }

        /** The account token once the code was entered on plex.tv/link, otherwise null. */
        suspend fun pollPin(clientId: String, pinId: Long): String? = withContext(Dispatchers.IO) {
            http.newCall(request("https://plex.tv/api/v2/pins/$pinId", clientId).get().build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                JSONObject(response.body.string()).optString("authToken").takeIf { it.isNotBlank() && it != "null" }
            }
        }

        /** Plex servers of the account: name and best address (local first, relay last). */
        suspend fun servers(clientId: String, token: String): List<Pair<String, String>> = withContext(Dispatchers.IO) {
            val url = "https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1"
            http.newCall(request(url, clientId).header("X-Plex-Token", token).get().build()).execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("plex.tv antwortet mit HTTP ${response.code}.")
                val all = JSONArray(response.body.string())
                (0 until all.length()).mapNotNull { i ->
                    val r = all.optJSONObject(i) ?: return@mapNotNull null
                    if (!r.optString("provides").contains("server")) return@mapNotNull null
                    val conns = r.optJSONArray("connections") ?: return@mapNotNull null
                    val list = (0 until conns.length()).mapNotNull { conns.optJSONObject(it) }
                    val best = list.sortedWith(compareBy({ it.optBoolean("relay") }, { !it.optBoolean("local") })).firstOrNull()
                        ?: return@mapNotNull null
                    r.optString("name") to best.optString("uri")
                }
            }
        }
    }
}
