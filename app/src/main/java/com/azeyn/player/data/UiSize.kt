package com.azeyn.player.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Overall size of text, tiles and spacing. */
enum class UiSize(val label: String, val description: String, val factor: Float) {
    SMALL("Klein", "Mehr auf einen Blick", 0.78f),
    MEDIUM("Mittel", "Empfohlen", 0.88f),
    LARGE("Groß", "Aus größerer Entfernung", 1.0f)
}

/** Current size for the whole app; changing it updates every screen at once. */
object UiSizeSetting {
    private const val PREFS = "azeyn_settings"
    private const val KEY = "ui_size"

    var current by mutableStateOf(UiSize.MEDIUM)
        private set

    fun load(context: Context) {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        current = UiSize.entries.firstOrNull { it.name == raw } ?: UiSize.MEDIUM
    }

    fun set(context: Context, size: UiSize) {
        current = size
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, size.name).apply()
    }
}
