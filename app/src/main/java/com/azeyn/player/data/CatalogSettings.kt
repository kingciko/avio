package com.azeyn.player.data

import android.content.Context
import java.io.File

/** How often saved playlist data (channels, movies, series) is reloaded. */
enum class RefreshMode(val label: String, val maxAgeMs: Long?) {
    DAILY("Alle 24 Stunden", 24L * 60L * 60L * 1000L),
    WEEKLY("Einmal pro Woche", 7L * 24L * 60L * 60L * 1000L),
    MANUAL("Nur manuell", null)
}

object CatalogSettings {
    private const val PREFS = "azeyn_settings"
    private const val KEY_REFRESH = "refresh_mode"

    fun refreshMode(context: Context): RefreshMode {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_REFRESH, null)
        return RefreshMode.entries.firstOrNull { it.name == raw } ?: RefreshMode.DAILY
    }

    fun setRefreshMode(context: Context, mode: RefreshMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_REFRESH, mode.name).apply()
    }

    /** Maximum age of saved lists; null means they never expire on their own. */
    fun maxAgeMs(context: Context): Long? = refreshMode(context).maxAgeMs

    fun catalogDir(context: Context): File = File(context.filesDir, "catalog")

    /** When the newest saved list was written, or null if nothing is saved. */
    fun lastUpdated(context: Context): Long? =
        catalogDir(context).listFiles()?.maxOfOrNull { it.lastModified() }?.takeIf { it > 0L }

    /** Deletes all saved lists so the next visit reloads them from the provider. */
    fun clearCatalog(context: Context) {
        catalogDir(context).deleteRecursively()
        Catalogs.clear()
    }

    fun introEnabled(context: Context): Boolean =
        context.getSharedPreferences("azeyn_settings", Context.MODE_PRIVATE).getBoolean("intro_enabled", true)

    fun setIntroEnabled(context: Context, enabled: Boolean) =
        context.getSharedPreferences("azeyn_settings", Context.MODE_PRIVATE).edit().putBoolean("intro_enabled", enabled).apply()
}
