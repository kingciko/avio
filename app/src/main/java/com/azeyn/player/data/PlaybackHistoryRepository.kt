package com.azeyn.player.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.azeyn.player.playback.PlaybackItem
import com.azeyn.player.security.SecretStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val Context.playbackHistoryStore by preferencesDataStore(name = "azeyn_playback_history")

data class PlaybackHistoryItem(val title: String, val subtitle: String?, val url: String, val lastPlayed: Long, val positionMs: Long = 0L, val playlistId: String? = null)

class PlaybackHistoryRepository(private val context: Context, private val secrets: SecretStore = SecretStore()) {
    // Every profile has its own history / "Weiterschauen".
    private val key get() = stringPreferencesKey("history_v1" + Profiles.suffix())

    suspend fun all(): List<PlaybackHistoryItem> {
        val raw = context.playbackHistoryStore.data.first()[key] ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val encryptedUrl = runCatching { item.getString("url") }.getOrNull() ?: return@mapNotNull null
            val url = secrets.decrypt(encryptedUrl)
            runCatching {
                PlaybackHistoryItem(item.getString("title"), item.optString("subtitle").takeIf(String::isNotBlank), url, item.getLong("lastPlayed"), item.optLong("positionMs", 0L), item.optString("playlistId").takeIf(String::isNotBlank))
            }.getOrNull()
        }.sortedByDescending { it.lastPlayed }
    }

    suspend fun record(item: PlaybackItem) {
        require(item.title.isNotBlank())
        require(item.url.toHttpUrlOrNull() != null) { "Der Wiedergabelink muss eine gültige HTTP- oder HTTPS-Adresse sein." }
        context.playbackHistoryStore.edit { prefs ->
            val old = runCatching { JSONArray(prefs[key] ?: "[]") }.getOrDefault(JSONArray())
            val next = JSONArray()
            for (index in 0 until old.length()) {
                val entry = old.optJSONObject(index) ?: continue
                val url = secrets.decrypt(entry.getString("url"))
                if (url != item.url) next.put(entry)
            }
            next.put(JSONObject().put("title", item.title).put("subtitle", item.subtitle).put("url", secrets.encrypt(item.url)).put("lastPlayed", System.currentTimeMillis()).put("positionMs", item.startPositionMs).put("playlistId", item.playlistId))
            val trimmed = JSONArray()
            val start = (next.length() - 30).coerceAtLeast(0)
            for (index in start until next.length()) trimmed.put(next.getJSONObject(index))
            prefs[key] = trimmed.toString()
        }
    }


    suspend fun updateProgress(url: String, positionMs: Long) {
        if (url.toHttpUrlOrNull() == null) return
        context.playbackHistoryStore.edit { prefs ->
            val current = runCatching { JSONArray(prefs[key] ?: "[]") }.getOrDefault(JSONArray())
            val next = JSONArray()
            for (index in 0 until current.length()) {
                val entry = current.optJSONObject(index) ?: continue
                val decoded = secrets.decrypt(entry.getString("url"))
                if (decoded == url) entry.put("positionMs", positionMs.coerceAtLeast(0L))
                next.put(entry)
            }
            prefs[key] = next.toString()
        }
    }

    suspend fun clearProgress(url: String) = updateProgress(url, 0L)

    suspend fun clearPlaylist(playlistId: String) {
        context.playbackHistoryStore.edit { prefs ->
            val current = runCatching { JSONArray(prefs[key] ?: "[]") }.getOrDefault(JSONArray())
            val next = JSONArray()
            for (index in 0 until current.length()) {
                val item = current.optJSONObject(index) ?: continue
                if (item.optString("playlistId") != playlistId) next.put(item)
            }
            prefs[key] = next.toString()
        }
    }

    suspend fun clear() { context.playbackHistoryStore.edit { it.remove(key) } }
}
