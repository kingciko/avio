package com.avio.player.data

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

    /** The seven accents of the glass theme (darker tones, so white text on buttons stays readable). */
    val presets = listOf(
        "Grau" to Color(0xFF546E7A),
        "Violett" to Color(0xFF5E35B1),
        "Koralle" to Color(0xFFC23A55),
        "Oliv" to Color(0xFF5F7316),
        "Türkis" to Color(0xFF00796B),
        "Marine" to Color(0xFF1A3D8F),
        "Hellblau" to Color(0xFF2F86D1)
    )
    private val default = presets.first { it.first == "Hellblau" }

    /** Colours of older versions mapped to the nearest remaining accent. */
    private val legacy = mapOf(
        // earlier bright presets
        0xFF2196F3.toInt() to "Hellblau", 0xFF00B8B0.toInt() to "Türkis", 0xFF00C8F0.toInt() to "Türkis",
        0xFF6C7CFF.toInt() to "Violett", 0xFFB388FF.toInt() to "Violett", 0xFFFF6B8A.toInt() to "Koralle",
        0xFFF5B942.toInt() to "Oliv", 0xFF3DDC97.toInt() to "Türkis",
        // the larger palette before the glass theme
        0xFF1565C0.toInt() to "Hellblau", 0xFF3949AB.toInt() to "Violett", 0xFF00838F.toInt() to "Türkis",
        0xFF0E5E6A.toInt() to "Türkis", 0xFF1B8A5A.toInt() to "Türkis", 0xFF2E7D32.toInt() to "Oliv",
        0xFFA67C00.toInt() to "Oliv", 0xFFB86E00.toInt() to "Koralle", 0xFFC0501A.toInt() to "Koralle",
        0xFFB71C1C.toInt() to "Koralle", 0xFF8C1D3A.toInt() to "Koralle", 0xFFAD1457.toInt() to "Koralle",
        0xFF9C1F8C.toInt() to "Violett", 0xFF7B1FA2.toInt() to "Violett", 0xFF6D4C41.toInt() to "Grau"
    )

    var color by mutableStateOf(default.second)
        private set

    fun load(context: Context) {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 0)
        if (stored != 0) {
            val found = Color(stored)
            val name = legacy[stored]
            color = presets.firstOrNull { it.second.toArgb() == found.toArgb() || it.first == name }?.second
                ?: default.second
        }
    }

    fun set(context: Context, value: Color) {
        color = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, value.toArgb()).apply()
    }
}
