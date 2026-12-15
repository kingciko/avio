package com.avio.player.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject

/** A programme the user wants to be reminded of. */
data class Reminder(
    val playlistId: String,
    val channelKey: String,
    val channelName: String,
    val title: String,
    val startMs: Long,
    /** How long before the start the reminder comes (sport: 5 minutes). */
    val leadMs: Long = 60_000L
) {
    val id get() = "$playlistId|$channelKey|$startMs"
}

/**
 * EPG reminders: shortly before a marked programme starts, AVIO asks whether
 * to switch to the channel (while the app is open).
 */
object Reminders {
    private const val PREFS = "azeyn_reminders"
    val items = mutableStateListOf<Reminder>()
    private var appContext: Context? = null

    fun load(context: Context) {
        appContext = context.applicationContext
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", null) ?: return
        val now = System.currentTimeMillis()
        items.clear()
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                val r = Reminder(o.getString("p"), o.getString("c"), o.getString("n"), o.getString("t"), o.getLong("s"), o.optLong("l", 60_000L))
                if (r.startMs > now - 5 * 60_000L) items.add(r)
            }
        }
    }

    private fun save() {
        val array = JSONArray()
        items.forEach {
            array.put(JSONObject().put("p", it.playlistId).put("c", it.channelKey).put("n", it.channelName).put("t", it.title).put("s", it.startMs).put("l", it.leadMs))
        }
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString("list", array.toString())?.apply()
    }

    fun has(playlistId: String, channelKey: String, startMs: Long) = items.any { it.id == "$playlistId|$channelKey|$startMs" }

    /** Adds or removes the reminder; returns true when it is now set. */
    fun toggle(reminder: Reminder): Boolean {
        val existing = items.firstOrNull { it.id == reminder.id }
        if (existing != null) items.remove(existing) else items.add(reminder)
        save()
        return existing == null
    }

    /** The next reminder that is due (starts within a minute), removed from the list. */
    fun takeDue(now: Long = System.currentTimeMillis()): Reminder? {
        val due = items.filter { it.startMs - now <= it.leadMs }.minByOrNull { it.startMs } ?: return null
        items.remove(due)
        save()
        return if (now - due.startMs < 10 * 60_000L) due else takeDue(now)
    }
}
