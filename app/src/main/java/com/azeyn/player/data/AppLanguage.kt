package com.azeyn.player.data

import java.util.Locale

/**
 * Language the app is shown in (the app's own language or else the system's).
 * Used for trailers and TMDB texts; anything without content in that language
 * falls back to English.
 */
object AppLanguage {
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
