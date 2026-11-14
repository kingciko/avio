package com.azeyn.player.data

import com.azeyn.player.BuildConfig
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
    private val base = playlist.endpoint.trim().trimEnd('/')

    data class Session(val token: String, val userId: String)

    private fun authHeader(token: String?): String =
        "MediaBrowser Client=\"AZEYN Player\", Device=\"Android TV\", DeviceId=\"azeyn-${playlist.id}\", " +
            "Version=\"${BuildConfig.VERSION_NAME}\"" + (token?.let { ", Token=\"$it\"" } ?: "")

    suspend fun session(): Session = mutex.withLock {
        sessions[playlist.id]?.let { return@withLock it }
        val body = JSONObject().put("Username", playlist.username.orEmpty()).put("Pw", playlist.secret.orEmpty())
        val json = withContext(Dispatchers.IO) {
            val request = Request.Builder().url("$base/Users/AuthenticateByName")
                .header("Authorization", authHeader(null))
                .header("X-Emby-Authorization", authHeader(null))
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                if (response.code == 401) throw IllegalStateException("Jellyfin: Benutzername oder Passwort falsch.")
                if (!response.isSuccessful) throw IllegalStateException("Jellyfin antwortet mit HTTP ${response.code}.")
                JSONObject(response.body.string())
            }
        }
        val session = Session(json.getString("AccessToken"), json.getJSONObject("User").getString("Id"))
        AppLog.i("Jellyfin", "Angemeldet")
        sessions[playlist.id] = session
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
                    sessions.remove(playlist.id)
                    throw IllegalStateException("Jellyfin-Anmeldung abgelaufen – bitte erneut öffnen.")
                }
                if (!response.isSuccessful) throw IllegalStateException("Jellyfin antwortet mit HTTP ${response.code}.")
                JSONObject(response.body.string())
            }
        }
    }

    /** All movies ("Movie") or series ("Series"), newest first. */
    suspend fun items(type: String): JSONArray {
        val s = session()
        return get(
            "Users/${s.userId}/Items",
            "IncludeItemTypes" to type,
            "Recursive" to "true",
            "Fields" to "Genres,DateCreated,ProductionYear,ProviderIds",
            "SortBy" to "DateCreated",
            "SortOrder" to "Descending",
            "EnableImageTypes" to "Primary",
            "ImageTypeLimit" to "1"
        ).optJSONArray("Items") ?: JSONArray()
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

    companion object {
        private val sessions = HashMap<String, Session>()
        private val mutex = Mutex()
        private val http = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        fun forget(playlistId: String) {
            sessions.remove(playlistId)
        }
    }
}
