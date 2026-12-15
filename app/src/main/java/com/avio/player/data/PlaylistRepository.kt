package com.avio.player.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.avio.player.security.SecretStore
import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.playlistStore by preferencesDataStore(name = "azeyn_playlists")

data class PlaylistConfig(
    val id: String,
    val name: String,
    val kind: String,
    val endpoint: String,
    val username: String? = null,
    val secret: String? = null,
    val epgUrl: String? = null
)

class PlaylistRepository(
    private val context: Context,
    private val secrets: SecretStore = SecretStore()
) {
    private val key = stringPreferencesKey("playlist_metadata_v1")

    /** Decrypting needs the Keystore; the result is kept in memory until a playlist changes. */
    suspend fun all(): List<PlaylistConfig> {
        cached?.let { return it }
        return ContentLayout.sorted(load(), ContentLayout.playlistOrder()) { it.id }.also { cached = it }
    }

    private suspend fun load(): List<PlaylistConfig> {
        val raw = context.playlistStore.data.first()[key] ?: return emptyList()
        val array = JSONArray(raw)
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val kind = item.getString("kind")
            val storedEndpoint = item.getString("endpoint")
            val endpoint = if (kind == KIND_M3U) secrets.decrypt(storedEndpoint) else storedEndpoint
            val storedSecret = item.stringOrNull("secret")
            PlaylistConfig(
                id = item.getString("id"),
                name = item.getString("name"),
                kind = kind,
                endpoint = endpoint,
                username = item.stringOrNull("username"),
                secret = storedSecret?.let(secrets::decrypt),
                epgUrl = item.stringOrNull("epgUrl")?.let(secrets::decrypt)
            )
        }
    }

    /** Moves a playlist up (-1) or down (+1); the first one is the default. */
    suspend fun move(id: String, delta: Int) {
        val ids = all().map { it.id }
        ContentLayout.setPlaylistOrder(ContentLayout.moved(ids, id, delta))
        cached = null
    }

    suspend fun save(config: PlaylistConfig) {
        validate(config)
        val id = config.id.ifBlank { UUID.randomUUID().toString() }
        val normalized = config.copy(id = id, name = config.name.trim())
        cached = null
        Catalogs.clear()
        context.playlistStore.edit { preferences ->
            val current = JSONArray(preferences[key] ?: "[]")
            val next = JSONArray()
            for (index in 0 until current.length()) {
                val item = current.optJSONObject(index) ?: continue
                if (item.optString("id") != id) next.put(item)
            }
            next.put(toJson(normalized))
            preferences[key] = next.toString()
        }
    }

    suspend fun remove(id: String) {
        cached = null
        Catalogs.clear()
        context.playlistStore.edit { preferences ->
            val current = JSONArray(preferences[key] ?: "[]")
            val next = JSONArray()
            for (index in 0 until current.length()) {
                val item = current.optJSONObject(index) ?: continue
                if (item.optString("id") != id) next.put(item)
            }
            preferences[key] = next.toString()
        }
        ContentCacheRepository(context).clearPlaylist(id)
        FavoritesRepository(context).clearPlaylist(id)
        PlaybackHistoryRepository(context).clearPlaylist(id)
    }

    private fun toJson(item: PlaylistConfig): JSONObject {
        val json = JSONObject()
            .put("id", item.id)
            .put("name", item.name)
            .put("kind", item.kind)
            .put("endpoint", if (item.kind == KIND_M3U) secrets.encrypt(item.endpoint) else item.endpoint)
        item.username?.takeIf(String::isNotBlank)?.let { json.put("username", it) }
        if (item.kind == KIND_XTREAM || item.kind == KIND_JELLYFIN) item.secret?.let { json.put("secret", secrets.encrypt(it)) }
        item.epgUrl?.takeIf(String::isNotBlank)?.let { json.put("epgUrl", secrets.encrypt(it)) }
        return json
    }
    private fun validate(config: PlaylistConfig) {
        require(config.name.isNotBlank()) { "Playlist-Name darf nicht leer sein." }
        require(config.kind == KIND_M3U || config.kind == KIND_XTREAM || config.kind == KIND_JELLYFIN) {
            "Nicht unterstützter Playlist-Typ."
        }
        val parsed = runCatching { config.endpoint.trim().toHttpUrl() }.getOrNull()
        require(parsed != null && (parsed.scheme == "https" || parsed.scheme == "http")) {
            "Bitte eine gültige HTTP- oder HTTPS-Adresse eingeben."
        }
        config.epgUrl?.takeIf(String::isNotBlank)?.let { value ->
            val epg = runCatching { value.trim().toHttpUrl() }.getOrNull()
            require(epg != null && (epg.scheme == "https" || epg.scheme == "http")) {
                "Die optionale EPG-Adresse muss eine gültige HTTP- oder HTTPS-URL sein."
            }
        }
        if (config.kind == KIND_XTREAM) {
            require(!config.username.isNullOrBlank()) { "Xtream-Benutzername fehlt." }
            require(!config.secret.isNullOrBlank()) { "Xtream-Passwort fehlt." }
        }
    }

    private fun JSONObject.stringOrNull(name: String): String? {
        if (!has(name) || isNull(name)) return null
        return optString(name).takeIf(String::isNotBlank)
    }

    companion object {
        /** Shared by all repository instances. */
        @Volatile private var cached: List<PlaylistConfig>? = null
        private const val KIND_M3U = "M3U"
        private const val KIND_XTREAM = "XTREAM"
        private const val KIND_JELLYFIN = "JELLYFIN"
    }
}
