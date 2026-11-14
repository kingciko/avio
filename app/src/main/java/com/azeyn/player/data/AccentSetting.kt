package com.azeyn.player.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** Neon accent colour of the whole app (menu line, focus, glow behind posters). */
object AccentSetting {
    private const val PREFS = "azeyn_settings"
    private const val KEY = "accent_color"

    /** Ready-made neon colours. */
    val presets = listOf(
        "AVIO-Cyan" to Color(0xFF00C8F0),
        "Neonblau" to Color(0xFF00B4FF),
        "Neonrot" to Color(0xFFFF2D55),
        "Neongrün" to Color(0xFF39FF14),
        "Cyan" to Color(0xFF00F0FF),
        "Magenta" to Color(0xFFFF2BD6),
        "Orange" to Color(0xFFFF8A00)
    )

    /** Free choice: a full colour wheel in 24 steps. */
    val palette: List<Color> = (0 until 24).map { i -> Color.hsv(i * 15f, 0.9f, 1f) }

    var color by mutableStateOf(presets.first().second)
        private set

    fun load(context: Context) {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 0)
        if (stored != 0) color = Color(stored)
    }

    fun set(context: Context, value: Color) {
        color = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, value.toArgb()).apply()
    }
}
