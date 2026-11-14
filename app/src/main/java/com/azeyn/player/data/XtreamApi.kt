package com.azeyn.player.data

import com.azeyn.player.data.PlaylistConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class XtreamCategory(val id: String, val name: String)
data class XtreamStream(
    val id: Long,
    val name: String,
    val streamIcon: String?,
    val categoryId: String?,
    val streamType: String?,
    val containerExtension: String? = null,
    val epgChannelId: String? = null,
    /** Days the provider keeps recordings for catch-up (0 = none). */
    val archiveDays: Int = 0
)

class XtreamApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    suspend fun authenticate(playlist: PlaylistConfig): JSONObject = request(playlist)

    suspend fun liveCategories(playlist: PlaylistConfig): List<XtreamCategory> =
        requestArray(playlist, "get_live_categories").mapNotNull { item ->
            item.optString("category_id").takeIf(String::isNotBlank)?.let {
                XtreamCategory(it, item.optString("category_name", "Unbenannt"))
            }
        }

    suspend fun liveStreams(playlist: PlaylistConfig, categoryId: String? = null): List<XtreamStream> =
        requestArray(playlist, "get_live_streams", categoryId).mapNotNull(::streamFromJson)

    suspend fun vodCategories(playlist: PlaylistConfig): List<XtreamCategory> =
        requestArray(playlist, "get_vod_categories").mapNotNull { item ->
            item.optString("category_id").takeIf(String::isNotBlank)?.let {
                XtreamCategory(it, item.optString("category_name", "Unbenannt"))
            }
        }

    suspend fun vodStreams(playlist: PlaylistConfig, categoryId: String? = null): List<XtreamStream> =
        requestArray(playlist, "get_vod_streams", categoryId).mapNotNull(::streamFromJson)

    suspend fun seriesCategories(playlist: PlaylistConfig): List<XtreamCategory> =
        requestArray(playlist, "get_series_categories").mapNotNull { item ->
            item.optString("category_id").takeIf(String::isNotBlank)?.let {
                XtreamCategory(it, item.optString("category_name", "Unbenannt"))
            }
        }

    suspend fun series(playlist: PlaylistConfig, categoryId: String? = null): List<XtreamStream> =
        requestArray(playlist, "get_series", categoryId).mapNotNull(::streamFromJson)

    suspend fun seriesDetails(playlist: PlaylistConfig, seriesId: Long): List<XtreamSeason> {
        require(seriesId > 0) { "Ungültige Serien-ID." }
        val response = JSONObject(execute(buildUrl(playlist, "get_series_info", null, seriesId)))
        val episodeGroups = response.optJSONObject("episodes") ?: JSONObject()
        val seasons = mutableListOf<XtreamSeason>()
        val iterator = episodeGroups.keys()
        while (iterator.hasNext()) {
            val seasonKey = iterator.next()
            val seasonNumber = seasonKey.toIntOrNull() ?: continue
            val array = episodeGroups.optJSONArray(seasonKey) ?: continue
            val parsed = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optLong("id", -1L)
                if (id <= 0) return@mapNotNull null
                XtreamEpisode(id, item.optString("title", item.optString("name", "Episode")),
                    item.optString("container_extension").takeIf(String::isNotBlank),
                    item.optInt("season", seasonNumber).takeIf { it > 0 },
                    item.optInt("episode_num", -1).takeIf { it > 0 })
            }
            seasons += XtreamSeason(seasonNumber, "Staffel $seasonNumber", parsed)
        }
        return seasons.sortedBy { it.seasonNumber }
    }

    private suspend fun requestArray(
        playlist: PlaylistConfig,
        action: String,
        categoryId: String? = null
    ): List<JSONObject> {
        val url = buildUrl(playlist, action, categoryId)
        val body = execute(url)
        val array = JSONArray(body)
        return (0 until array.length()).map { array.getJSONObject(it) }
    }

    private suspend fun request(playlist: PlaylistConfig): JSONObject {
        val body = execute(buildUrl(playlist, null, null))
        return JSONObject(body)
    }

    private fun buildUrl(playlist: PlaylistConfig, action: String?, categoryId: String?, seriesId: Long? = null): String {
        require(playlist.kind == "XTREAM") { "Diese Playlist ist keine Xtream-Codes-Quelle." }
        require(!playlist.username.isNullOrBlank() && !playlist.secret.isNullOrBlank()) {
            "Xtream-Benutzername oder Passwort fehlt."
        }
        val base = playlist.endpoint.trimEnd('/').toHttpUrl()
        val builder = base.newBuilder()
            .addPathSegment("player_api.php")
            .addQueryParameter("username", playlist.username)
            .addQueryParameter("password", playlist.secret)
        action?.let { builder.addQueryParameter("action", it) }
        categoryId?.let { builder.addQueryParameter("category_id", it) }
        seriesId?.let { builder.addQueryParameter("series_id", it.toString()) }
        return builder.build().toString()
    }

    private suspend fun execute(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept", "application/json").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Xtream-Server antwortet mit HTTP ${response.code}.")
            val body = response.body ?: throw IOException("Xtream-Server hat keinen Inhalt geliefert.")
            if (body.contentLength() > MAX_RESPONSE_BYTES) {
                throw IOException("Die Xtream-Antwort überschreitet das erlaubte Größenlimit.")
            }
            val bytes = body.byteStream().use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_RESPONSE_BYTES) {
                        throw IOException("Die Xtream-Antwort überschreitet das erlaubte Größenlimit.")
                    }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            bytes.toString(Charsets.UTF_8).takeIf(String::isNotBlank)
                ?: throw IOException("Xtream-Server hat eine leere Antwort geliefert.")
        }
    }

    private fun streamFromJson(item: JSONObject): XtreamStream? {
        val id = item.optLong("stream_id", item.optLong("series_id", -1L))
        if (id <= 0) return null
        return XtreamStream(
            id = id,
            name = item.optString("name", "Unbenannt"),
            streamIcon = item.optString("stream_icon").takeIf(String::isNotBlank),
            categoryId = item.optString("category_id").takeIf(String::isNotBlank),
            streamType = item.optString("stream_type").takeIf(String::isNotBlank),
            containerExtension = item.optString("container_extension").takeIf(String::isNotBlank),
            epgChannelId = item.optString("epg_channel_id").takeIf(String::isNotBlank),
            archiveDays = if (item.optString("tv_archive") == "1" || item.optInt("tv_archive", 0) == 1)
                item.optString("tv_archive_duration").toIntOrNull()?.coerceAtLeast(1) ?: 1 else 0
        )
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 20L * 1024L * 1024L
    }
}
