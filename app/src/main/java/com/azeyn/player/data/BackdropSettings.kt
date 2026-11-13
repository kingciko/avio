package com.azeyn.player.data

import android.content.Context
import org.json.JSONArray

/** What the app shows behind its pages. */
enum class BackdropMode(val label: String, val description: String) {
    AZEYN("AZEYN Standard", "Ruhige blaue Wellen mit sanftem Lichteinfall"),
    AURORA("Aurora", "Animierte Farbverläufe in Blautönen, die langsam wechseln"),
    POSTERS("Filme & Serien", "Wechselnde Poster aus deiner Playlist"),
    CUSTOM("Eigene Bilder", "Bilder vom Gerät oder per Link"),
    PLAIN("Schlicht", "Ruhiger dunkelblauer Hintergrund")
}

/** How often the background changes. */
enum class BackdropInterval(val label: String, val ms: Long) {
    FAST("Alle 20 Sekunden", 20_000L),
    NORMAL("Jede Minute", 60_000L),
    SLOW("Alle 5 Minuten", 300_000L)
}

object BackdropSettings {
    private const val PREFS = "azeyn_settings"
    private const val KEY_MODE = "backdrop_mode"
    private const val KEY_INTERVAL = "backdrop_interval"
    private const val KEY_IMAGES = "backdrop_images"
    private const val MAX_IMAGES = 30

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mode(context: Context): BackdropMode =
        runCatching { BackdropMode.valueOf(prefs(context).getString(KEY_MODE, null) ?: "") }.getOrDefault(BackdropMode.AZEYN)

    fun setMode(context: Context, mode: BackdropMode) = prefs(context).edit().putString(KEY_MODE, mode.name).apply()

    fun interval(context: Context): BackdropInterval =
        runCatching { BackdropInterval.valueOf(prefs(context).getString(KEY_INTERVAL, null) ?: "") }.getOrDefault(BackdropInterval.NORMAL)

    fun setInterval(context: Context, interval: BackdropInterval) =
        prefs(context).edit().putString(KEY_INTERVAL, interval.name).apply()

    /** Own images: content:// URIs from the device or http(s) links. */
    fun images(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_IMAGES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { array.getString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun addImages(context: Context, uris: List<String>) {
        val list = (images(context) + uris.map { it.trim() }.filter { it.isNotBlank() }).distinct().takeLast(MAX_IMAGES)
        save(context, list)
    }

    fun removeImage(context: Context, uri: String) = save(context, images(context) - uri)

    private fun save(context: Context, list: List<String>) {
        val array = JSONArray()
        list.forEach { array.put(it) }
        prefs(context).edit().putString(KEY_IMAGES, array.toString()).apply()
    }
}
