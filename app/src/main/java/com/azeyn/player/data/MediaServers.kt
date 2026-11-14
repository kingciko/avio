package com.azeyn.player.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import com.azeyn.player.security.SecretStore
import java.util.UUID

/** Media servers that can be added in the settings; each gets its own menu entry. */
enum class MediaServerType(val label: String, val kind: String, val id: String) {
    JELLYFIN("Jellyfin", "JELLYFIN", "jellyfin"),
    EMBY("Emby", "EMBY", "emby"),
    PLEX("Plex", "PLEX", "plex");

    companion object {
        fun ofLabel(label: String) = entries.firstOrNull { it.label == label }
    }
}

/**
 * Connected Jellyfin, Emby and Plex servers. Jellyfin and Emby sign in with
 * user name and password (stored encrypted); Plex is linked with a code on
 * plex.tv/link and keeps the access token (encrypted).
 */
object MediaServers {
    private fun prefs(context: Context, type: MediaServerType) =
        context.applicationContext.getSharedPreferences(
            if (type == MediaServerType.JELLYFIN) "azeyn_jellyfin" else "azeyn_server_" + type.id, Context.MODE_PRIVATE
        )

    /** Connected servers, as sources for the movie/series catalogs. */
    val configs = mutableStateMapOf<MediaServerType, PlaylistConfig>()

    fun config(type: MediaServerType): PlaylistConfig? = configs[type]

    /** Stable id of this installation for Plex. */
    fun plexClientId(context: Context): String {
        val p = context.applicationContext.getSharedPreferences("azeyn_settings", Context.MODE_PRIVATE)
        return p.getString("plex_client_id", null) ?: ("azeyn-" + UUID.randomUUID()).also {
            p.edit().putString("plex_client_id", it).apply()
        }
    }

    fun load(context: Context) {
        MediaServerType.entries.forEach { type ->
            val p = prefs(context, type)
            val server = p.getString("server", null) ?: return@forEach
            if (configs.isNotEmpty()) return@forEach // only one media library at a time
            val secret = p.getString("password", null)?.let { runCatching { SecretStore().decrypt(it) }.getOrNull() }
            configs[type] = PlaylistConfig(type.id, type.label, type.kind, server, p.getString("user", null), secret)
        }
    }

    /** Jellyfin / Emby: signs in once to check the details, then saves them. */
    suspend fun connect(context: Context, type: MediaServerType, server: String, user: String, password: String) {
        val candidate = PlaylistConfig(type.id, type.label, type.kind, server.trim().trimEnd('/'), user.trim(), password)
        JellyfinClient.forget(type.id)
        JellyfinClient(candidate).session()
        save(context, candidate)
    }

    /** Plex: stores the chosen server and the account token. */
    fun savePlex(context: Context, serverUrl: String, serverName: String, token: String) {
        save(context, PlaylistConfig(MediaServerType.PLEX.id, "Plex", "PLEX", serverUrl.trimEnd('/'), serverName, token))
    }

    private fun save(context: Context, config: PlaylistConfig) {
        // Only one media library at a time: connecting one removes any other.
        MediaServerType.entries.filter { it.id != config.id && configs.containsKey(it) }
            .forEach { disconnect(context, it) }
        val type = MediaServerType.entries.first { it.kind == config.kind }
        prefs(context, type).edit()
            .putString("server", config.endpoint)
            .putString("user", config.username)
            .putString("password", SecretStore().encrypt(config.secret.orEmpty()))
            .apply()
        Catalogs.clear()
        configs[type] = config
    }

    fun disconnect(context: Context, type: MediaServerType) {
        prefs(context, type).edit().clear().apply()
        JellyfinClient.forget(type.id)
        Catalogs.clear()
        configs.remove(type)
    }
}
