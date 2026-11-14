package com.azeyn.player.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.azeyn.player.security.SecretStore

/**
 * The Jellyfin server, set up in the settings. Once connected, "Jellyfin"
 * appears as its own entry in the side menu.
 */
object JellyfinSettings {
    private const val PREFS = "azeyn_jellyfin"
    const val ID = "jellyfin"

    /** The server as a source for the movie/series catalogs, or null when not connected. */
    var config by mutableStateOf<PlaylistConfig?>(null)
        private set

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val server = p.getString("server", null) ?: return
        val password = p.getString("password", null)?.let { runCatching { SecretStore().decrypt(it) }.getOrNull() }
        config = PlaylistConfig(ID, "Jellyfin", "JELLYFIN", server, p.getString("user", null), password)
    }

    /** Signs in once to check the details, then saves them (password encrypted). */
    suspend fun connect(context: Context, server: String, user: String, password: String) {
        val candidate = PlaylistConfig(ID, "Jellyfin", "JELLYFIN", server.trim().trimEnd('/'), user.trim(), password)
        JellyfinClient.forget(ID)
        JellyfinClient(candidate).session()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("server", candidate.endpoint)
            .putString("user", candidate.username)
            .putString("password", SecretStore().encrypt(password))
            .apply()
        Catalogs.clear()
        config = candidate
    }

    fun disconnect(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        JellyfinClient.forget(ID)
        Catalogs.clear()
        config = null
    }
}
