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
        cleanupExpired()
        val raw = context.contentCacheStore.data.first()[key(playlistId, section, categoryId)] ?: return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val savedAt = root.optLong("savedAt")
        if (savedAt <= 0L || System.currentTimeMillis() - savedAt > CACHE_TTL_MS) return null
        val array = runCatching { root.getJSONArray("entries") }.getOrNull() ?: return null
        val entries = (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val encryptedUrl = item.optString("url")
            val decryptedUrl = if (encryptedUrl.isBlank()) "" else secrets.decrypt(encryptedUrl)
            runCatching {
                CachedContent(item.optString("title"), decryptedUrl, item.optString("logo").takeIf(String::isNotBlank), item.optString("group").takeIf(String::isNotBlank), item.optString("tvgId").takeIf(String::isNotBlank), item.optLong("streamId", -1L), item.optString("categoryId").takeIf(String::isNotBlank), item.optString("streamType").takeIf(String::isNotBlank), item.optString("extension").takeIf(String::isNotBlank), item.optString("epgChannelId").takeIf(String::isNotBlank))
            }.getOrNull()
        }
        return savedAt to entries
    }

    suspend fun stats(): Pair<Int, Long> {
        cleanupExpired()
        val values = context.contentCacheStore.data.first().asMap().filterKeys { it.name.startsWith("cache_") }.values.filterIsInstance<String>()
        return values.size to values.sumOf { it.length.toLong() * 2L }
    }

    suspend fun cleanupExpired() {
        val snapshot = context.contentCacheStore.data.first().asMap()
        val expired = snapshot.filterKeys { it.name.startsWith("cache_") }.filterValues { raw ->
            runCatching { val text = raw as? String ?: return@runCatching true; val savedAt = JSONObject(text).optLong("savedAt"); savedAt <= 0L || System.currentTimeMillis() - savedAt > CACHE_TTL_MS }.getOrDefault(true)
        }.keys
        if (expired.isNotEmpty()) context.contentCacheStore.edit { prefs -> expired.forEach { prefs.remove(it) } }
        return Unit
    }

    suspend fun clearAll() { context.contentCacheStore.edit { prefs -> prefs.asMap().keys.filter { it.name.startsWith("cache_") }.forEach { prefs.remove(it) } } }

    suspend fun clear(playlistId: String, section: String, categoryId: String?) { context.contentCacheStore.edit { it.remove(key(playlistId, section, categoryId)) } }

    suspend fun clearPlaylist(playlistId: String) {
        val prefix = "cache_" + playlistId + "_"
        context.contentCacheStore.edit { prefs -> prefs.asMap().keys.filter { it.name.startsWith(prefix) }.forEach { prefs.remove(it) } }
    }

    companion object { const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L }
}
