package com.azeyn.player.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** Accent colour for active nav, buttons, focus rings and status. */
object AccentSetting {
    private const val PREFS = "azeyn_settings"
    private const val KEY = "accent_color"

    /**
     * Blue stays first: it is the default when nothing is stored.
     * Further colours are picked to stay readable on the dark UI.
     */
    val presets = listOf(
        "Blau" to Color(0xFF2196F3),
        "Türkis" to Color(0xFF00B8B0),
        "Cyan" to Color(0xFF00C8F0),
        "Indigo" to Color(0xFF6C7CFF),
        "Violett" to Color(0xFFB388FF),
        "Koralle" to Color(0xFFFF6B8A),
        "Bernstein" to Color(0xFFF5B942),
        "Smaragd" to Color(0xFF3DDC97)
    )

    var color by mutableStateOf(presets.first().second)
        private set

    fun load(context: Context) {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 0)
        if (stored != 0) {
            val found = Color(stored)
            color = presets.firstOrNull { it.second.toArgb() == found.toArgb() }?.second ?: presets.first().second
        }
    }

    fun set(context: Context, value: Color) {
        color = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, value.toArgb()).apply()
    }
}
