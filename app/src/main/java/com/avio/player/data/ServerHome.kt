package com.avio.player.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.launch

/** One tile on a media server's start page. */
data class ServerHomeItem(
    /** Server id of the movie or episode. */
    val id: String,
    /** Movie or series name. */
    val title: String,
    /** "S01E02 · Name" for episodes. */
    val episodeLabel: String?,
    val posterUrl: String?,
    /** 0..1, 0 when not started. */
    val progress: Float,
    val positionMs: Long,
    /** Series id for episodes, null for movies. */
    val seriesId: String?
)

data class ServerHome(val resume: List<ServerHomeItem>, val nextUp: List<ServerHomeItem>)

/** Start page of Jellyfin, Emby and Plex: continue watching and next episodes. */
object ServerHomeLoader {
    suspend fun load(context: Context, type: MediaServerType, server: PlaylistConfig): ServerHome =
        if (type == MediaServerType.PLEX) plex(PlexClient(server, MediaServers.plexClientId(context)))
        else jellyfin(JellyfinClient(server))

    private fun episodeLabel(season: Int, number: Int, name: String?) =
        String.format(java.util.Locale.ROOT, "S%02dE%02d", season, number) + (name?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")

    private suspend fun jellyfin(jf: JellyfinClient): ServerHome {
        fun map(list: JSONArray) = (0 until list.length()).mapNotNull { i ->
            val o = list.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("Id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val episode = o.optString("Type") == "Episode"
            val seriesId = o.optString("SeriesId").takeIf { episode && it.isNotBlank() }
            val ticks = o.optJSONObject("UserData")?.optLong("PlaybackPositionTicks") ?: 0L
            val total = o.optLong("RunTimeTicks")
            ServerHomeItem(
                id = id,
                title = if (episode) o.optString("SeriesName").ifBlank { o.optString("Name") } else o.optString("Name"),
                episodeLabel = if (episode) episodeLabel(o.optInt("ParentIndexNumber", 1), o.optInt("IndexNumber", 1), o.optString("Name")) else null,
                posterUrl = jf.image(seriesId ?: id),
                progress = if (total > 0) (ticks.toFloat() / total).coerceIn(0f, 1f) else 0f,
                positionMs = ticks / 10_000L,
                seriesId = seriesId
            )
        }
        val resume = runCatching { map(jf.resume()) }.getOrElse { AppLog.w("Server", "Weiterschauen nicht lesbar", it); emptyList() }
        val nextUp = runCatching { map(jf.nextUp()) }.getOrElse { AppLog.w("Server", "Nächste Folgen nicht lesbar", it); emptyList() }
        // An episode already in "continue" does not need to show up twice.
        val started = resume.map { it.id }.toSet()
        return ServerHome(resume, nextUp.filter { it.id !in started })
    }

    private suspend fun plex(px: PlexClient): ServerHome {
        val list = px.onDeck()
        val items = (0 until list.length()).mapNotNull { i ->
            val o: JSONObject = list.optJSONObject(i) ?: return@mapNotNull null
            val key = o.optString("ratingKey").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val episode = o.optString("type") == "episode"
            val offset = o.optLong("viewOffset")
            val total = o.optLong("duration")
            ServerHomeItem(
                id = key,
                title = if (episode) o.optString("grandparentTitle").ifBlank { o.optString("title") } else o.optString("title"),
                episodeLabel = if (episode) episodeLabel(o.optInt("parentIndex", 1), o.optInt("index", 1), o.optString("title")) else null,
                posterUrl = px.image(if (episode) o.optString("grandparentThumb").ifBlank { o.optString("thumb") } else o.optString("thumb")),
                progress = if (total > 0) (offset.toFloat() / total).coerceIn(0f, 1f) else 0f,
                positionMs = offset,
                seriesId = o.optString("grandparentRatingKey").takeIf { episode && it.isNotBlank() }
            )
        }
        return ServerHome(items.filter { it.positionMs > 0 }, items.filter { it.positionMs <= 0 })
    }
}

/**
 * Sends the playback position back to Jellyfin, Emby or Plex, so "continue
 * watching" and "next episode" are right there and in their other apps.
 * [key] is "<KIND>:<id>", e.g. "JELLYFIN:abc" or "PLEX:123".
 */
object ServerProgress {
    private val lastSent = ConcurrentHashMap<String, Long>()

    fun key(playlistKind: String, id: String): String? =
        if (playlistKind in setOf("JELLYFIN", "EMBY", "PLEX") && id.isNotBlank()) "$playlistKind:$id" else null

    /** Throttled to one report per 30 s while playing; stop and end always go out. */
    fun report(context: Context, key: String?, positionMs: Long, durationMs: Long, finished: Boolean, force: Boolean) {
        key ?: return
        val now = System.currentTimeMillis()
        if (!force && !finished && now - (lastSent[key] ?: 0L) < 30_000L) return
        if (!finished && positionMs <= 0L) return
        lastSent[key] = now
        val kind = key.substringBefore(':')
        val id = key.substringAfter(':')
        val type = MediaServerType.entries.firstOrNull { it.kind == kind } ?: return
        val server = MediaServers.config(type) ?: return
        val app = context.applicationContext
        Catalogs.scope.launch {
            runCatching {
                if (type == MediaServerType.PLEX) {
                    PlexClient(server, MediaServers.plexClientId(app)).reportPosition(id, positionMs, durationMs, finished)
                } else {
                    JellyfinClient(server).reportPosition(id, positionMs, finished)
                }
            }.onFailure { AppLog.w(type.label, "Position nicht gemeldet", it) }
        }
    }
}
