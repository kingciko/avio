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

    /**
     * Blue stays first: it is the default when nothing is stored.
     * Darker tones, so white text on buttons stays readable and the UI calmer.
     */
    val presets = listOf(
        "Blau" to Color(0xFF1565C0),
        "Marine" to Color(0xFF1A3D8F),
        "Indigo" to Color(0xFF3949AB),
        "Cyan" to Color(0xFF00838F),
        "Türkis" to Color(0xFF00796B),
        "Petrol" to Color(0xFF0E5E6A),
        "Smaragd" to Color(0xFF1B8A5A),
        "Grün" to Color(0xFF2E7D32),
        "Oliv" to Color(0xFF5F7316),
        "Gold" to Color(0xFFA67C00),
        "Bernstein" to Color(0xFFB86E00),
        "Orange" to Color(0xFFC0501A),
        "Koralle" to Color(0xFFC23A55),
        "Rot" to Color(0xFFB71C1C),
        "Weinrot" to Color(0xFF8C1D3A),
        "Pink" to Color(0xFFAD1457),
        "Magenta" to Color(0xFF9C1F8C),
        "Lila" to Color(0xFF7B1FA2),
        "Violett" to Color(0xFF5E35B1),
        "Braun" to Color(0xFF6D4C41),
        "Grau" to Color(0xFF546E7A)
    )

    /** Colours of older versions, so a stored choice maps to its darker successor. */
    private val legacy = mapOf(
        0xFF2196F3.toInt() to "Blau", 0xFF00B8B0.toInt() to "Türkis", 0xFF00C8F0.toInt() to "Cyan",
        0xFF6C7CFF.toInt() to "Indigo", 0xFFB388FF.toInt() to "Violett", 0xFFFF6B8A.toInt() to "Koralle",
        0xFFF5B942.toInt() to "Bernstein", 0xFF3DDC97.toInt() to "Smaragd"
    )

    var color by mutableStateOf(presets.first().second)
        private set

    fun load(context: Context) {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 0)
        if (stored != 0) {
            val found = Color(stored)
            val name = legacy[stored]
            color = presets.firstOrNull { it.second.toArgb() == found.toArgb() || it.first == name }?.second
                ?: presets.first().second
        }
    }

    fun set(context: Context, value: Color) {
        color = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, value.toArgb()).apply()
    }
}
