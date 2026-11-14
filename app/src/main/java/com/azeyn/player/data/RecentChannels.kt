package com.azeyn.player.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class RecentChannel(val playlistId: String, val key: String, val name: String, val logoUrl: String?)

/**
 * The live channels watched most recently, newest first. Only channel id, name
 * and logo are stored; the stream address is rebuilt from the playlist.
 */
object RecentChannels {
    private const val PREFS = "azeyn_recent_channels"
    // Every profile has its own recent channels.
    private val KEY get() = "items" + Profiles.suffix()
    private const val MAX = 12

    fun all(context: Context, playlistId: String): List<RecentChannel> = read(context).filter { it.playlistId == playlistId }

    fun add(context: Context, playlistId: String, channel: LiveChannel) {
        val next = listOf(RecentChannel(playlistId, channel.key, channel.name, channel.logoUrl)) +
            read(context).filterNot { it.playlistId == playlistId && it.key == channel.key }
        val array = JSONArray()
        next.take(MAX * 4).forEach {
            array.put(JSONObject().put("p", it.playlistId).put("k", it.key).put("n", it.name).put("l", it.logoUrl ?: ""))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }

    private fun read(context: Context): List<RecentChannel> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                RecentChannel(o.getString("p"), o.getString("k"), o.getString("n"), o.optString("l").takeIf(String::isNotBlank))
            }
        }.getOrDefault(emptyList())
    }

    fun limit(list: List<RecentChannel>): List<RecentChannel> = list.take(MAX)
}
