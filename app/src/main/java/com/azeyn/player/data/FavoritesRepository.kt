package com.azeyn.player.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.azeyn.player.security.SecretStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val Context.favoritesStore by preferencesDataStore(name = "azeyn_favorites")

data class FavoriteItem(
    val key: String,
    val playlistId: String,
    val title: String,
    val subtitle: String?,
    val streamUrl: String
)

class FavoritesRepository(
    private val context: Context,
    private val secrets: SecretStore = SecretStore()
) {
    // Every profile has its own favourites.
    private val key get() = stringPreferencesKey("favorite_items_v2" + Profiles.suffix())

    suspend fun all(): List<FavoriteItem> {
        val raw = context.favoritesStore.data.first()[key] ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val encryptedUrl = runCatching { item.getString("url") }.getOrNull() ?: return@mapNotNull null
            val streamUrl = secrets.decrypt(encryptedUrl)
            if (streamUrl.toHttpUrlOrNull() == null) return@mapNotNull null
            runCatching {
                FavoriteItem(
                    key = item.getString("key"),
                    playlistId = item.getString("playlistId"),
                    title = item.getString("title"),
                    subtitle = item.optString("subtitle").takeIf(String::isNotBlank),
                    streamUrl = streamUrl
                )
            }.getOrNull()
        }
    }

    suspend fun setFavorite(item: FavoriteItem, favorite: Boolean) {
        require(item.key.isNotBlank() && item.title.isNotBlank() && item.playlistId.isNotBlank())
        require(item.streamUrl.toHttpUrlOrNull() != null) { "Favoriten benötigen eine gültige HTTP- oder HTTPS-Adresse." }
        context.favoritesStore.edit { prefs ->
            val current = runCatching { JSONArray(prefs[key] ?: "[]") }.getOrDefault(JSONArray())
            val next = JSONArray()
            for (index in 0 until current.length()) {
                val old = current.optJSONObject(index) ?: continue
                if (old.optString("key") != item.key) next.put(old)
            }
            if (favorite) {
                next.put(JSONObject()
                    .put("key", item.key)
                    .put("playlistId", item.playlistId)
                    .put("title", item.title)
                    .put("subtitle", item.subtitle)
                    .put("url", secrets.encrypt(item.streamUrl)))
            }
            prefs[key] = next.toString()
        }
    }

    suspend fun clearPlaylist(playlistId: String) {
        context.favoritesStore.edit { prefs ->
            val current = runCatching { JSONArray(prefs[key] ?: "[]") }.getOrDefault(JSONArray())
            val next = JSONArray()
            for (index in 0 until current.length()) {
                val item = current.optJSONObject(index) ?: continue
                if (item.optString("playlistId") != playlistId) next.put(item)
            }
            prefs[key] = next.toString()
        }
    }

    companion object {
        fun key(playlistId: String, contentId: String): String = "$playlistId:$contentId"
    }
}
