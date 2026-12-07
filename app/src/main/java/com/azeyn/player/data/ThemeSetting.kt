package com.azeyn.player.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Light or dark appearance for the whole app (Settings → Darstellung). */
enum class AppThemeMode(val label: String) {
    DARK("Dunkel"),
    LIGHT("Hell")
}

object ThemeSetting {
    private const val PREFS = "azeyn_settings"
    private const val KEY = "theme_mode"

    var mode by mutableStateOf(AppThemeMode.DARK)
        private set

    val isDark: Boolean get() = mode == AppThemeMode.DARK

    fun load(context: Context) {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        mode = AppThemeMode.entries.firstOrNull { it.name == raw } ?: AppThemeMode.DARK
    }

    fun set(context: Context, value: AppThemeMode) {
        mode = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, value.name).apply()
    }
}
