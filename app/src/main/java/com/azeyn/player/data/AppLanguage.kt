package com.azeyn.player.data

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Language the app is shown in (the app's own language or else the system's).
 * Used for trailers and TMDB texts; anything without content in that language
 * falls back to English.
 */
object AppLanguage {
    private const val PREFS = "azeyn_settings"
    private const val KEY = "app_language"

    /** Choices in Settings → Darstellung → Sprache ("" = system). */
    val choices = listOf(
        "" to "Systemsprache",
        "de" to "Deutsch",
        "en" to "English",
        "it" to "Italiano",
        "es" to "Español",
        "tr" to "Türkçe",
        "ar" to "العربية",
        "fr" to "Français",
    )

    private var systemLocale: Locale? = null

    fun chosen(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""

    fun setChosen(context: Context, code: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, code).apply()
    }

    /** Context in the chosen language; call from attachBaseContext. */
    fun wrap(base: Context): Context {
        if (systemLocale == null) systemLocale = base.resources.configuration.locales[0] ?: Locale.getDefault()
        val code = chosen(base)
        val locale = if (code.isBlank()) systemLocale!! else Locale.Builder()
            .setLanguage(code)
            .apply { systemLocale?.country?.takeIf { it.isNotBlank() }?.let { runCatching { setRegion(it) } } }
            .build()
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    /** Two-letter code, e.g. "de", "en", "tr". */
    fun code(): String = Locale.getDefault().language.ifBlank { "en" }

    /** Country for the language, e.g. "DE", "US", "TR". */
    fun country(): String = Locale.getDefault().country.ifBlank {
        when (code()) { "en" -> "US"; "de" -> "DE"; "tr" -> "TR"; else -> code().uppercase(Locale.ROOT) }
    }

    /** Tag like "de-DE" for APIs. */
    fun tag(): String = code() + "-" + country()

    /** Search words for a trailer in this language on YouTube. */
    fun trailerQuery(): String = when (code()) {
        "de" -> "Trailer Deutsch"
        "tr" -> "Fragman Türkçe"
        "fr" -> "bande annonce VF"
        "es" -> "tráiler español"
        "it" -> "trailer italiano"
        "nl" -> "trailer Nederlands"
        "pl" -> "zwiastun PL"
        "ar" -> "الإعلان الرسمي"
        else -> "official trailer"
    }
}
