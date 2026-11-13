package com.azeyn.player.data

import android.content.Context

/**
 * Where the intro of a series ends. Starts with a common default; when you
 * skip and then correct the position, the corrected point is remembered for
 * that series.
 */
object IntroStore {
    private const val PREFS = "azeyn_intro"
    const val DEFAULT_SKIP_MS = 80_000L
    /** The skip button is offered during the first minutes of an episode. */
    const val WINDOW_MS = 6L * 60_000L

    private fun key(series: String) = series.trim().lowercase()

    fun introEnd(context: Context, series: String): Long? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(key(series), -1L).takeIf { it > 0 }

    fun remember(context: Context, series: String, endMs: Long) {
        if (endMs !in 10_000L..WINDOW_MS) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(key(series), endMs).apply()
    }
}
