package com.azeyn.player.data

import android.content.Context
import java.security.MessageDigest

/** Remembers the length of played titles (keyed by a hash, never the URL itself). */
object DurationStore {
    private const val PREFS = "azeyn_durations"

    private fun id(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    fun put(context: Context, url: String, durationMs: Long) {
        if (durationMs <= 0L) return
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong(id(url), durationMs).apply()
    }

    fun get(context: Context, url: String): Long =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(id(url), 0L)
}
