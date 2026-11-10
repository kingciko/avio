package com.azeyn.player.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import com.azeyn.player.security.SecretStore

private val Context.contentCacheStore by preferencesDataStore(name = "azeyn_content_cache")

data class CachedContent(val title: String, val url: String, val logoUrl: String?, val group: String?, val tvgId: String?, val streamId: Long = -1L, val categoryId: String? = null, val streamType: String? = null, val extension: String? = null, val epgChannelId: String? = null)

class ContentCacheRepository(private val context: Context, private val secrets: SecretStore = SecretStore()) {
    private fun key(playlistId: String, section: String, categoryId: String?) = stringPreferencesKey("cache_" + playlistId + "_" + section + "_" + (categoryId ?: "all"))

    suspend fun save(playlistId: String, section: String, categoryId: String?, entries: List<CachedContent>) {
        val array = JSONArray()
        entries.forEach { entry -> array.put(JSONObject().put("title", entry.title).put("url", if (entry.url.isBlank()) "" else secrets.encrypt(entry.url)).put("logo", entry.logoUrl).put("group", entry.group).put("tvgId", entry.tvgId).put("streamId", entry.streamId).put("categoryId", entry.categoryId).put("streamType", entry.streamType).put("extension", entry.extension).put("epgChannelId", entry.epgChannelId)) }
        context.contentCacheStore.edit { it[key(playlistId, section, categoryId)] = JSONObject().put("savedAt", System.currentTimeMillis()).put("entries", array).toString() }
    }

    suspend fun load(playlistId: String, section: String, categoryId: String?): Pair<Long, List<CachedContent>>? {
        val raw = context.contentCacheStore.data.first()[key(playlistId, section, categoryId)] ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val array = root.getJSONArray("entries")
            val entries = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                CachedContent(item.optString("title"), item.optString("url").takeIf(String::isNotBlank)?.let { runCatching { secrets.decrypt(it) }.getOrDefault(it) }.orEmpty(), item.optString("logo").takeIf(String::isNotBlank), item.optString("group").takeIf(String::isNotBlank), item.optString("tvgId").takeIf(String::isNotBlank), item.optLong("streamId", -1L), item.optString("categoryId").takeIf(String::isNotBlank), item.optString("streamType").takeIf(String::isNotBlank), item.optString("extension").takeIf(String::isNotBlank), item.optString("epgChannelId").takeIf(String::isNotBlank))
            }
            root.optLong("savedAt") to entries
        }.getOrNull()
    }

    suspend fun stats(): Pair<Int, Long> {\n        val values = context.contentCacheStore.data.first().asMap().filterKeys { it.name.startsWith("cache_") }.values\n        return values.size to values.sumOf { it.length.toLong() * 2L }\n    }\n\n    suspend fun clearAll() { context.contentCacheStore.edit { prefs -> prefs.asMap().keys.filter { it.name.startsWith("cache_") }.forEach { prefs.remove(it) } } }\n\n    suspend fun clear(playlistId: String, section: String, categoryId: String?) { context.contentCacheStore.edit { it.remove(key(playlistId, section, categoryId)) } }
}
