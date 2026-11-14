package com.azeyn.player.data

/**
 * Trailer candidates as YouTube video ids, best first: official TMDB trailers
 * in the app/system language, then English, then others; the provider's own
 * trailer last. They are played with the official YouTube player; one that
 * cannot be played (not embeddable, removed, private) is skipped.
 */
object TrailerRepository {
    private val idPattern = Regex("^[A-Za-z0-9_-]{11}$")

    suspend fun candidates(
        title: String,
        trailerRef: String?,
        tmdbId: String? = null,
        year: String? = null,
        series: Boolean = false
    ): List<String> {
        val official = runCatching { TmdbClient.trailerKeys(tmdbId, title, year, series) }
            .onFailure { AppLog.w("Trailer", "TMDB-Trailer nicht abrufbar", it) }
            .getOrDefault(emptyList())
        val list = (official.take(8) + listOfNotNull(videoId(trailerRef))).distinct()
        AppLog.i("Trailer", "${list.size} Kandidat(en) für $title (Sprache ${AppLanguage.code()})")
        return list
    }

    /** Accepts a bare video id or any YouTube link. */
    fun videoId(ref: String?): String? {
        val value = ref?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (idPattern.matches(value)) return value
        Regex("(?:v=|youtu\\.be/|embed/|shorts/)([A-Za-z0-9_-]{11})").find(value)?.let { return it.groupValues[1] }
        return null
    }
}
