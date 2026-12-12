package com.avio.player.data

import com.avio.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
class PlexClient(playlist: PlaylistConfig, private val clientId: String) {
    // Always the address that last worked (it can change when the network changes).
    private val current get() = MediaServers.configs[MediaServerType.PLEX]
    private var base = (current?.endpoint ?: playlist.endpoint).trim().trimEnd('/')
    private var token = current?.secret ?: playlist.secret.orEmpty()

    suspend fun get(path: String, vararg params: Pair<String, String>): JSONObject = withContext(Dispatchers.IO) {
        try {
            fetch(path, params)
        } catch (e: java.io.IOException) {
            // Address not reachable from here (e.g. home IP while on mobile data):
            // ask plex.tv for the server's addresses again and use one that answers.
            AppLog.w("Plex", "Adresse nicht erreichbar, suche neu: ${e.javaClass.simpleName}")
            val fresh = MediaServers.refreshPlex() ?: throw IllegalStateException(
                "Der Plex-Server ist von diesem Gerät aus nicht erreichbar. Ist er eingeschaltet und im gleichen Netz (oder Fernzugriff aktiv)? " +
                    "Sonst in den Settings bei Plex „Neu verbinden“.", e)
            base = fresh.endpoint.trimEnd('/'); token = fresh.secret.orEmpty()
            fetch(path, params)
        }
    }

    private fun fetch(path: String, params: Array<out Pair<String, String>>): JSONObject {
        val url = "$base/$path".toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        return http.newCall(request(url.toString(), clientId).header("X-Plex-Token", token).get().build()).execute().use { response ->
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

    /** Every title of a library, newest first, fetched in pages. */
    suspend fun items(sectionKey: String): JSONArray {
        val all = JSONArray()
        var start = 0
        while (true) {
            val page = get(
                "library/sections/$sectionKey/all", "sort" to "addedAt:desc",
                "X-Plex-Container-Start" to start.toString(), "X-Plex-Container-Size" to PAGE.toString()
            )
            val items = page.optJSONArray("Metadata") ?: JSONArray()
            for (i in 0 until items.length()) all.put(items.get(i))
            start += items.length()
            val total = page.optInt("totalSize", -1)
            if (items.length() < PAGE || (total in 0..start)) break
        }
        return all
    }

    suspend fun metadata(ratingKey: String): JSONObject =
        get("library/metadata/$ratingKey").optJSONArray("Metadata")?.optJSONObject(0) ?: JSONObject()

    suspend fun episodes(showKey: String): JSONArray =
        get("library/metadata/$showKey/allLeaves").optJSONArray("Metadata") ?: JSONArray()

    /** Continue watching and next episodes ("On Deck"). */
    suspend fun onDeck(): JSONArray =
        get("library/onDeck", "X-Plex-Container-Start" to "0", "X-Plex-Container-Size" to "40").optJSONArray("Metadata") ?: JSONArray()

    /** Where playback stopped, or that the title was watched to the end. */
    suspend fun reportPosition(ratingKey: String, positionMs: Long, durationMs: Long, finished: Boolean) = withContext(Dispatchers.IO) {
        val path = if (finished) "$base/:/scrobble?identifier=com.plexapp.plugins.library&key=$ratingKey"
        else "$base/:/timeline?ratingKey=$ratingKey&key=%2Flibrary%2Fmetadata%2F$ratingKey&state=stopped" +
            "&time=$positionMs" + (if (durationMs > 0) "&duration=$durationMs" else "")
        runCatching {
            http.newCall(request(path, clientId).header("X-Plex-Token", token).get().build()).execute().use { response ->
                if (!response.isSuccessful) AppLog.w("Plex", "Position → HTTP ${response.code}")
            }
        }.onFailure { AppLog.w("Plex", "Position nicht gemeldet", it) }
        Unit
    }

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

    /** A Plex server of the account with its addresses, best first (local, remote, relay). */
    data class Server(val name: String, val id: String, val token: String, val owned: Boolean, val uris: List<String>)

    companion object {
        private const val PAGE = 500
        private val http = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        private fun request(url: String, clientId: String) = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("X-Plex-Product", "AVIO")
            .header("X-Plex-Version", BuildConfig.VERSION_NAME)
            .header("X-Plex-Client-Identifier", clientId)
            .header("X-Plex-Device-Name", "AVIO")
            .header("X-Plex-Platform", "Android")

        /** Starts linking: returns the pin id and the 4-character code to enter on plex.tv/link. */
        suspend fun requestPin(clientId: String, strong: Boolean = false): Pair<Long, String> = withContext(Dispatchers.IO) {
            http.newCall(request("https://plex.tv/api/v2/pins?strong=$strong", clientId).post(ByteArray(0).toRequestBody()).build())
                .execute().use { response ->
                    if (!response.isSuccessful) throw IllegalStateException("plex.tv antwortet mit HTTP ${response.code}.")
                    val json = JSONObject(response.body.string())
                    json.getLong("id") to json.getString("code")
                }
        }

        /** Sign-in page that confirms [code] directly (for the QR code: scan, sign in, done). */
        fun authUrl(clientId: String, code: String): String =
            "https://app.plex.tv/auth#?clientID=" + java.net.URLEncoder.encode(clientId, "UTF-8") +
                "&code=" + java.net.URLEncoder.encode(code, "UTF-8") +
                "&context%5Bdevice%5D%5Bproduct%5D=AVIO"

        /**
         * The account token once the code was entered on plex.tv/link, otherwise null.
         * Network hiccups count as "not yet" so linking keeps waiting.
         */
        suspend fun pollPin(clientId: String, pinId: Long): String? = withContext(Dispatchers.IO) {
            runCatching {
                http.newCall(request("https://plex.tv/api/v2/pins/$pinId", clientId).get().build()).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    JSONObject(response.body.string()).optString("authToken").takeIf { it.isNotBlank() && it != "null" }
                }
            }.getOrNull()
        }

        private val probe = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .build()

        /**
         * Tries all addresses of [server] at once and returns the best one that
         * answers from this device (local before remote before relay), or null.
         */
        suspend fun reachable(clientId: String, server: Server): String? = kotlinx.coroutines.coroutineScope {
            val checks = server.uris.map { uri ->
                async(Dispatchers.IO) {
                    runCatching {
                        probe.newCall(request("${uri.trimEnd('/')}/identity", clientId).header("X-Plex-Token", server.token).get().build())
                            .execute().use { it.isSuccessful }
                    }.getOrDefault(false)
                }
            }
            server.uris.zip(checks.awaitAll()).firstOrNull { it.second }?.first?.trimEnd('/')
        }

        /** Plex servers of the account (own servers first), each with its own access token and addresses. */
        suspend fun servers(clientId: String, token: String): List<Server> = withContext(Dispatchers.IO) {
            val url = "https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1"
            http.newCall(request(url, clientId).header("X-Plex-Token", token).get().build()).execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("plex.tv antwortet mit HTTP ${response.code}.")
                val all = JSONArray(response.body.string())
                (0 until all.length()).mapNotNull { i ->
                    val r = all.optJSONObject(i) ?: return@mapNotNull null
                    if (!r.optString("provides").contains("server")) return@mapNotNull null
                    val conns = r.optJSONArray("connections") ?: return@mapNotNull null
                    val list = (0 until conns.length()).mapNotNull { conns.optJSONObject(it) }
                    val uris = list.sortedWith(compareBy({ it.optBoolean("relay") }, { !it.optBoolean("local") }))
                        .map { it.optString("uri") }.filter { it.startsWith("http") }.distinct()
                    if (uris.isEmpty()) return@mapNotNull null
                    Server(
                        name = r.optString("name"),
                        id = r.optString("clientIdentifier"),
                        // Shared servers need their own token, the account token only works for own servers.
                        token = r.optString("accessToken").takeIf { it.isNotBlank() && it != "null" } ?: token,
                        owned = r.optBoolean("owned"),
                        uris = uris
                    )
                }.sortedBy { !it.owned }
            }
        }
    }
}
