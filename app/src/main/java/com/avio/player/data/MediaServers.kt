package com.avio.player.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import com.avio.player.security.SecretStore
import java.util.UUID
import kotlinx.coroutines.sync.withLock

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

    private var appContext: Context? = null

    /** Off in the IPTV-only edition: nothing is loaded, connected or restored. */
    val enabled get() = com.avio.player.BuildConfig.MEDIA_SERVERS

    fun load(context: Context) {
        appContext = context.applicationContext
        if (!enabled) return
        MediaServerType.entries.forEach { type ->
            val p = prefs(context, type)
            val server = p.getString("server", null) ?: return@forEach
            val secret = p.getString("password", null)?.let { runCatching { SecretStore().decrypt(it) }.getOrNull() }
            configs[type] = PlaylistConfig(type.id, type.label, type.kind, server, p.getString("user", null), secret)
        }
    }

    /** Jellyfin / Emby: signs in once to check the details, then saves them. */
    suspend fun connect(context: Context, type: MediaServerType, server: String, user: String, password: String) {
        check(enabled) { "Medienserver werden in dieser Version nicht unterstützt." }
        val candidate = PlaylistConfig(type.id, type.label, type.kind, server.trim().trimEnd('/'), user.trim(), password)
        JellyfinClient.forget(type.id)
        JellyfinClient(candidate).session()
        save(context, candidate)
    }

    /**
     * Plex: stores the server address that answered, the server's access token
     * and (encrypted) the account token, so the address can be looked up again
     * later when the network changes.
     */
    fun savePlex(context: Context, serverUrl: String, server: PlexClient.Server, accountToken: String) {
        if (!enabled) return
        save(context, PlaylistConfig(MediaServerType.PLEX.id, "Plex", "PLEX", serverUrl.trimEnd('/'), server.name, server.token))
        prefs(context, MediaServerType.PLEX).edit()
            .putString("account", SecretStore().encrypt(accountToken))
            .putString("server_id", server.id)
            .apply()
    }

    private val plexRefresh = kotlinx.coroutines.sync.Mutex()

    /**
     * Looks up the Plex server's addresses on plex.tv again and keeps the first
     * one that answers from this device. Returns the updated config or null.
     */
    suspend fun refreshPlex(): PlaylistConfig? = plexRefresh.withLock {
        val context = appContext ?: return@withLock null
        val p = prefs(context, MediaServerType.PLEX)
        val account = p.getString("account", null)?.let { runCatching { SecretStore().decrypt(it) }.getOrNull() }
            ?: return@withLock null
        val clientId = plexClientId(context)
        val old = configs[MediaServerType.PLEX] ?: return@withLock null
        val servers = runCatching { PlexClient.servers(clientId, account) }.getOrElse {
            AppLog.e("Plex", "Server-Liste nicht abrufbar", it); return@withLock null
        }
        val server = servers.firstOrNull { it.id == p.getString("server_id", null) }
            ?: servers.firstOrNull { it.name == old.username } ?: return@withLock null
        val url = PlexClient.reachable(clientId, server) ?: return@withLock null
        AppLog.i("Plex", "Neue Adresse gefunden (${server.uris.indexOf(url).coerceAtLeast(0) + 1}. von ${server.uris.size})")
        val updated = old.copy(endpoint = url, secret = server.token)
        p.edit().putString("server", url).putString("password", SecretStore().encrypt(server.token)).apply()
        configs[MediaServerType.PLEX] = updated
        updated
    }

    private fun save(context: Context, config: PlaylistConfig) {
        val type = MediaServerType.entries.first { it.kind == config.kind }
        prefs(context, type).edit()
            .putString("server", config.endpoint)
            .putString("user", config.username)
            .putString("password", SecretStore().encrypt(config.secret.orEmpty()))
            .apply()
        Catalogs.clear()
        configs[type] = config
    }

    /** Connected servers with their (decrypted) access data, for the backup. */
    fun export(context: Context): org.json.JSONArray {
        val array = org.json.JSONArray()
        configs.forEach { (type, c) ->
            val p = prefs(context, type)
            val account = p.getString("account", null)?.let { runCatching { SecretStore().decrypt(it) }.getOrNull() }
            array.put(org.json.JSONObject().put("type", type.name).put("server", c.endpoint).put("user", c.username ?: "")
                .put("secret", c.secret ?: "").put("account", account ?: "").put("serverId", p.getString("server_id", "") ?: ""))
        }
        return array
    }

    /** Restores servers from a backup (replaces the ones of the same type). */
    fun import(context: Context, array: org.json.JSONArray) {
        if (!enabled) return
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val type = runCatching { MediaServerType.valueOf(o.getString("type")) }.getOrNull() ?: continue
            val config = PlaylistConfig(type.id, type.label, type.kind, o.optString("server"), o.optString("user").ifBlank { null }, o.optString("secret"))
            save(context, config)
            if (type == MediaServerType.PLEX) prefs(context, type).edit()
                .putString("account", SecretStore().encrypt(o.optString("account")))
                .putString("server_id", o.optString("serverId")).apply()
        }
    }

    fun disconnect(context: Context, type: MediaServerType) {
        prefs(context, type).edit().clear().apply()
        JellyfinClient.forget(type.id)
        Catalogs.clear()
        configs.remove(type)
    }
}
