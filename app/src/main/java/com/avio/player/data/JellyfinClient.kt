package com.avio.player.data

import com.avio.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Talks to a Jellyfin server: signs in with user name and password, lists
 * movies and series, reads details and episodes, and builds image and stream
 * links (the original file is played directly).
 */
class JellyfinClient(private val playlist: PlaylistConfig) {
    // Emby serves its API under /emby; Jellyfin at the root.
    private val base = playlist.endpoint.trim().trimEnd('/').let {
        if (playlist.kind == "EMBY" && !it.endsWith("/emby", ignoreCase = true)) "$it/emby" else it
    }
    /** One sign-in per server and user, shared by all libraries. */
    private val sessionKey = base + "|" + playlist.username.orEmpty()

    data class Session(val token: String, val userId: String)

    private fun authHeader(token: String?): String =
        "MediaBrowser Client=\"AVIO\", Device=\"Android TV\", DeviceId=\"azeyn-${playlist.id}\", " +
            "Version=\"${BuildConfig.VERSION_NAME}\"" + (token?.let { ", Token=\"$it\"" } ?: "")

    suspend fun session(): Session = mutex.withLock {
        sessions[sessionKey]?.let { return@withLock it }
        val body = JSONObject().put("Username", playlist.username.orEmpty()).put("Pw", playlist.secret.orEmpty())
            .apply { if (playlist.kind == "EMBY") put("Password", playlist.secret.orEmpty()) }
        val json = withContext(Dispatchers.IO) {
            val request = Request.Builder().url("$base/Users/AuthenticateByName")
                .header("Authorization", authHeader(null))
                .header("X-Emby-Authorization", authHeader(null))
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                if (response.code == 401) throw IllegalStateException("${playlist.name}: Benutzername oder Passwort falsch.")
                if (!response.isSuccessful) throw IllegalStateException("${playlist.name} antwortet mit HTTP ${response.code}.")
                JSONObject(response.body.string())
            }
        }
        val session = Session(json.getString("AccessToken"), json.getJSONObject("User").getString("Id"))
        AppLog.i(playlist.name, "Angemeldet")
        sessions[sessionKey] = session
        session
    }

    suspend fun get(path: String, vararg params: Pair<String, String>): JSONObject {
        val s = session()
        return withContext(Dispatchers.IO) {
            val url = "$base/$path".toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
            val request = Request.Builder().url(url)
                .header("Authorization", authHeader(s.token))
                .header("X-Emby-Authorization", authHeader(s.token))
                .get().build()
            http.newCall(request).execute().use { response ->
                if (response.code == 401) {
                    sessions.remove(sessionKey)
                    throw IllegalStateException("Jellyfin-Anmeldung abgelaufen – bitte erneut öffnen.")
                }
                if (!response.isSuccessful) throw IllegalStateException("Jellyfin antwortet mit HTTP ${response.code}.")
                JSONObject(response.body.string())
            }
        }
    }

    /** POST without an interesting answer (playback reports). */
    suspend fun post(path: String, body: JSONObject) {
        val s = session()
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url("$base/$path")
                .header("Authorization", authHeader(s.token))
                .header("X-Emby-Authorization", authHeader(s.token))
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) AppLog.w(playlist.name, "$path → HTTP ${response.code}")
            }
        }
    }

    /** Started but not finished: movies and episodes, last watched first. */
    suspend fun resume(): JSONArray {
        val s = session()
        return get(
            "Users/${s.userId}/Items/Resume", "Limit" to "24", "MediaTypes" to "Video", "Recursive" to "true",
            "Fields" to "ProviderIds,ProductionYear", "EnableImageTypes" to "Primary"
        ).optJSONArray("Items") ?: JSONArray()
    }

    /** The next unwatched episode of each series being watched. */
    suspend fun nextUp(): JSONArray {
        val s = session()
        return get("Shows/NextUp", "UserId" to s.userId, "Limit" to "24", "Fields" to "ProviderIds,ProductionYear")
            .optJSONArray("Items") ?: JSONArray()
    }

    /** Where playback stopped (or that it was watched to the end), so every app shows the same. */
    suspend fun reportPosition(id: String, positionMs: Long, finished: Boolean) {
        val s = session()
        if (finished) {
            post("Users/${s.userId}/PlayedItems/$id", JSONObject())
        } else {
            post("Sessions/Playing/Stopped", JSONObject().put("ItemId", id).put("PositionTicks", positionMs * 10_000L))
        }
    }

    /** The server's libraries / categories as it offers them: id, name, collection type. */
    suspend fun views(): List<Triple<String, String, String>> {
        val s = session()
        val items = get("Users/${s.userId}/Views").optJSONArray("Items") ?: JSONArray()
        return (0 until items.length()).mapNotNull { i ->
            val o = items.optJSONObject(i) ?: return@mapNotNull null
            val type = o.optString("CollectionType")
            if (type in setOf("music", "musicvideos", "photos", "books", "livetv", "playlists")) return@mapNotNull null
            Triple(o.optString("Id"), o.optString("Name"), type)
        }
    }

    /** All movies ("Movie") or series ("Series") of a library (or the whole server), newest first. */
    suspend fun items(type: String, parentId: String? = null): JSONArray {
        val s = session()
        // Fetched in pages: some servers answer with only the first 100 otherwise.
        val all = JSONArray()
        var start = 0
        while (true) {
            val page = get(
                "Users/${s.userId}/Items",
                *(if (parentId != null) arrayOf("ParentId" to parentId) else emptyArray()),
                "IncludeItemTypes" to type,
                "Recursive" to "true",
                "Fields" to "Genres,DateCreated,ProductionYear,ProviderIds",
                "SortBy" to "DateCreated",
                "SortOrder" to "Descending",
                "EnableImageTypes" to "Primary",
                "ImageTypeLimit" to "1",
                "StartIndex" to start.toString(),
                "Limit" to "500",
                "EnableTotalRecordCount" to "true"
            )
            val items = page.optJSONArray("Items") ?: JSONArray()
            for (i in 0 until items.length()) all.put(items.get(i))
            start += items.length()
            val total = page.optInt("TotalRecordCount", -1)
            if (items.length() == 0 || (total in 0..start) || (total < 0 && items.length() < 500)) break
        }
        return all
    }

    /**
     * Search on the server itself. On a normal Jellyfin it searches the library; on an
     * AIOStreams server (which speaks the Jellyfin API) it searches its online catalogs,
     * so titles appear that are not in any library yet (torrent / Usenet sources).
     */
    suspend fun search(term: String, types: String = "Movie,Series", limit: Int = 40): JSONArray {
        val s = session()
        val page = get(
            "Users/${s.userId}/Items",
            "SearchTerm" to term,
            "IncludeItemTypes" to types,
            "Recursive" to "true",
            "Fields" to "Genres,DateCreated,ProductionYear,ProviderIds",
            "EnableImageTypes" to "Primary",
            "ImageTypeLimit" to "1",
            "Limit" to limit.toString()
        )
        return page.optJSONArray("Items") ?: JSONArray()
    }

    suspend fun item(id: String): JSONObject {
        val s = session()
        return get("Users/${s.userId}/Items/$id")
    }

    suspend fun episodes(seriesId: String): JSONArray {
        val s = session()
        return get("Shows/$seriesId/Episodes", "UserId" to s.userId, "Fields" to "Overview")
            .optJSONArray("Items") ?: JSONArray()
    }

    fun image(id: String, type: String = "Primary", maxHeight: Int = 450): String =
        "$base/Items/$id/Images/$type?maxHeight=$maxHeight&quality=90"

    fun stream(id: String, token: String): String = "$base/Videos/$id/stream?static=true&api_key=$token"

    /**
     * Every playable version of an item as the server lists it (PlaybackInfo),
     * labelled with name, resolution, format and size.
     */
    suspend fun sources(id: String): List<StreamChoice> {
        val s = session()
        val info = get("Items/$id/PlaybackInfo", "UserId" to s.userId)
        val list = info.optJSONArray("MediaSources") ?: JSONArray()
        return (0 until list.length()).mapNotNull { i ->
            val src = list.optJSONObject(i) ?: return@mapNotNull null
            val sourceId = src.optString("Id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val streams = src.optJSONArray("MediaStreams") ?: JSONArray()
            val video = (0 until streams.length()).mapNotNull { streams.optJSONObject(it) }.firstOrNull { it.optString("Type") == "Video" }
            val parts = listOfNotNull(
                src.optString("Name").takeIf { it.isNotBlank() },
                video?.optString("DisplayTitle")?.takeIf { it.isNotBlank() },
                src.optString("Container").takeIf { it.isNotBlank() }?.uppercase(),
                src.optLong("Size").takeIf { it > 0 }?.let { "%.1f GB".format(java.util.Locale.ROOT, it / 1_073_741_824.0) }
            ).distinct()
            StreamChoice(
                label = parts.joinToString(" · ").ifBlank { "Quelle ${i + 1}" },
                url = "$base/Videos/$id/stream?static=true&mediaSourceId=${java.net.URLEncoder.encode(sourceId, "UTF-8")}&api_key=${s.token}"
            )
        }
    }

    companion object {
        private val sessions = HashMap<String, Session>()
        private val mutex = Mutex()
        private val http = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        fun forget(@Suppress("UNUSED_PARAMETER") playlistId: String) {
            sessions.clear()
        }

        /** Library of a per-library source ("jellyfin/<libraryId>"), null for the whole server. */
        fun viewOf(playlist: PlaylistConfig): String? = playlist.id.substringAfter("/", "").ifBlank { null }
    }
}
