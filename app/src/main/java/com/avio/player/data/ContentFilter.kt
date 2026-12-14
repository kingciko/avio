package com.avio.player.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** How a group appears: normal, only with the parental PIN, or not at all. */
enum class GroupState(val label: String) { VISIBLE("Sichtbar"), LOCKED("Mit PIN"), HIDDEN("Ausgeblendet") }

/**
 * Groups switched off or locked per playlist and section (live, movies,
 * series). Hidden groups disappear everywhere (lists, "Alle", search, Home);
 * locked ones stay visible but need the parental PIN to play.
 */
object ContentFilter {
    private const val PREFS = "azeyn_groups"
    const val LIVE = "live"
    const val MOVIES = "movies"
    const val SERIES = "series"

    /** Bumped on every change so screens can reload. */
    var version by mutableIntStateOf(0)
        private set

    private var appContext: Context? = null
    private val cache = HashMap<String, Set<String>>()

    fun load(context: Context) { appContext = context.applicationContext }

    private fun prefs() = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun ids(playlistId: String, section: String, state: GroupState): Set<String> {
        val key = "$playlistId|$section|${state.name}"
        synchronized(cache) { cache[key]?.let { return it } }
        val set = prefs()?.getStringSet(key, null)?.toSet() ?: emptySet()
        synchronized(cache) { cache[key] = set }
        return set
    }

    fun hidden(playlistId: String, section: String): Set<String> = ids(playlistId, section, GroupState.HIDDEN)
    fun locked(playlistId: String, section: String): Set<String> = ids(playlistId, section, GroupState.LOCKED)

    fun state(playlistId: String, section: String, groupId: String?): GroupState = when {
        groupId == null -> GroupState.VISIBLE
        groupId in hidden(playlistId, section) -> GroupState.HIDDEN
        groupId in locked(playlistId, section) -> GroupState.LOCKED
        else -> GroupState.VISIBLE
    }

    fun isLocked(playlistId: String, section: String, groupId: String?) = state(playlistId, section, groupId) == GroupState.LOCKED

    fun set(playlistId: String, section: String, groupId: String, state: GroupState) {
        val p = prefs() ?: return
        val edit = p.edit()
        listOf(GroupState.HIDDEN, GroupState.LOCKED).forEach { s ->
            val key = "$playlistId|$section|${s.name}"
            val current = (p.getStringSet(key, null) ?: emptySet()).toMutableSet()
            if (s == state) current.add(groupId) else current.remove(groupId)
            edit.putStringSet(key, current)
            synchronized(cache) { cache[key] = current.toSet() }
        }
        edit.apply()
        version++
    }

    /** Lets other settings (e.g. [ContentLayout]) trigger a reload. */
    fun touch() { version++ }
}
