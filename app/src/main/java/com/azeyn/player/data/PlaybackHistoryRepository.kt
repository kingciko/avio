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

private val Context.playbackHistoryStore by preferencesDataStore(name = "azeyn_playback_history")

data class PlaybackHistoryItem(val title: String, val subtitle: String?, val url: String, val lastPlayed: Long)

class PlaybackHistoryRepository(private val context: Context, private val secrets: SecretStore = SecretStore()) {
    private val key = stringPreferencesKey("history_v1")

    suspend fun all(): List<PlaybackHistoryItem> {
        val raw = context.playbackHistoryStore.data.first()[key] ?: return emptyList()
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            runCatching {
                PlaybackHistoryItem(item.getString("title"), item.optString("subtitle").takeIf(String::isNotBlank), secrets.decrypt(item.getString("url")), item.getLong("lastPlayed"))
            }.getOrNull()
        }.sortedByDescending { it.lastPlayed }
    }

    suspend fun record(item: PlaybackItem) {
        require(item.title.isNotBlank() && item.url.startsWith("http", ignoreCase = true))
        context.playbackHistoryStore.edit { prefs ->
            val old = JSONArray(prefs[key] ?: "[]")
            val next = JSONArray()
            for (index in 0 until old.length()) {
                val entry = old.optJSONObject(index) ?: continue
                val url = runCatching { secrets.decrypt(entry.getString("url")) }.getOrNull()
                if (url != item.url) next.put(entry)
            }
            next.put(JSONObject().put("title", item.title).put("subtitle", item.subtitle).put("url", secrets.encrypt(item.url)).put("lastPlayed", System.currentTimeMillis()))
            val trimmed = JSONArray()
            val start = (next.length() - 30).coerceAtLeast(0)
            for (index in start until next.length()) trimmed.put(next.getJSONObject(index))
            prefs[key] = trimmed.toString()
        }
    }

    suspend fun clear() { context.playbackHistoryStore.edit { it.remove(key) } }
}
