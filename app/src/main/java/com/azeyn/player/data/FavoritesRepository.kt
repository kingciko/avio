package com.azeyn.player.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.favoritesStore by preferencesDataStore(name = "azeyn_favorites")

class FavoritesRepository(private val context: Context) {
    private val key = stringSetPreferencesKey("favorite_stream_keys")

    suspend fun all(): Set<String> = context.favoritesStore.data.first()[key] ?: emptySet()

    suspend fun contains(keyValue: String): Boolean = keyValue in all()

    suspend fun setFavorite(keyValue: String, favorite: Boolean) {
        require(keyValue.isNotBlank())
        context.favoritesStore.edit { prefs ->
            val current = prefs[key].orEmpty().toMutableSet()
            if (favorite) current.add(keyValue) else current.remove(keyValue)
            prefs[key] = current
        }
    }

    companion object {
        fun key(playlistId: String, contentId: String): String = "$playlistId:$contentId"
    }
}
