package com.avio.player.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The user's own arrangement of the content: playlist order, renamed and
 * re-ordered live groups and re-ordered channels within a group.
 * Changes bump [ContentFilter.version] so open screens reload.
 */
object ContentLayout {
    private const val PREFS = "rlim_layout"
    private var appContext: Context? = null

    fun load(context: Context) { appContext = context.applicationContext }

    private fun prefs() = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun list(key: String): List<String> = runCatching {
        val a = JSONArray(prefs()?.getString(key, null) ?: return emptyList())
        (0 until a.length()).map { a.getString(it) }
    }.getOrDefault(emptyList())

    private fun putList(key: String, value: List<String>) {
        prefs()?.edit()?.putString(key, JSONArray(value).toString())?.apply()
        ContentFilter.touch()
    }

    /** Sorts [items] by a saved id order; unknown items keep their place after the known ones. */
    fun <T> sorted(items: List<T>, order: List<String>, id: (T) -> String?): List<T> {
        if (order.isEmpty()) return items
        val rank = order.withIndex().associate { it.value to it.index }
        return items.withIndex().sortedWith(compareBy({ rank[id(it.value)] ?: Int.MAX_VALUE }, { it.index })).map { it.value }
    }

    /** Moves [id] one step in [delta] direction within [current] ids and returns the new order. */
    fun moved(current: List<String>, id: String, delta: Int): List<String> {
        val i = current.indexOf(id)
        val j = i + delta
        if (i < 0 || j !in current.indices) return current
        return current.toMutableList().apply { add(j, removeAt(i)) }
    }

    // Playlists
    fun playlistOrder(): List<String> = list("playlists")
    fun setPlaylistOrder(ids: List<String>) = putList("playlists", ids)

    // Groups
    fun groupOrder(playlistId: String): List<String> = list("$playlistId|groups")
    fun setGroupOrder(playlistId: String, ids: List<String>) = putList("$playlistId|groups", ids)

    private fun names(playlistId: String): JSONObject =
        runCatching { JSONObject(prefs()?.getString("$playlistId|names", null) ?: "{}") }.getOrDefault(JSONObject())

    fun groupName(playlistId: String, groupId: String): String? =
        names(playlistId).optString(groupId).takeIf { it.isNotBlank() }

    fun renameGroup(playlistId: String, groupId: String, name: String?) {
        val n = names(playlistId)
        if (name.isNullOrBlank()) n.remove(groupId) else n.put(groupId, name.trim())
        prefs()?.edit()?.putString("$playlistId|names", n.toString())?.apply()
        ContentFilter.touch()
    }

    // Channels
    fun channelOrder(playlistId: String, groupId: String): List<String> = list("$playlistId|ch|$groupId")
    fun setChannelOrder(playlistId: String, groupId: String, keys: List<String>) = putList("$playlistId|ch|$groupId", keys)

    // Smart groups and clean names (both on unless switched off)
    fun smartGroups(playlistId: String): Boolean = prefs()?.getBoolean("$playlistId#smart", true) ?: true
    fun setSmartGroups(playlistId: String, on: Boolean) { prefs()?.edit()?.putBoolean("$playlistId#smart", on)?.apply(); ContentFilter.touch() }
    fun cleanNames(playlistId: String): Boolean = prefs()?.getBoolean("$playlistId#clean", true) ?: true
    fun setCleanNames(playlistId: String, on: Boolean) { prefs()?.edit()?.putBoolean("$playlistId#clean", on)?.apply(); ContentFilter.touch() }

    // Clean logos from the free collection (global, on unless switched off)
    fun cleanLogos(): Boolean = prefs()?.getBoolean("#logos", true) ?: true
    fun setCleanLogos(on: Boolean) { prefs()?.edit()?.putBoolean("#logos", on)?.apply(); ContentFilter.touch() }

    fun reset(playlistId: String) {
        val p = prefs() ?: return
        val e = p.edit()
        p.all.keys.filter { it.startsWith("$playlistId|") }.forEach { e.remove(it) }
        e.apply()
        ContentFilter.touch()
    }
}
