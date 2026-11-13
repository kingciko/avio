package com.azeyn.player.data

import okhttp3.HttpUrl.Companion.toHttpUrl

enum class XtreamMediaType(val path: String) {
    LIVE("live"),
    MOVIE("movie"),
    SERIES_EPISODE("series")
}

/**
 * Builds stream URLs without logging or exposing credentials outside the URL
 * required by the Xtream-compatible server protocol.
 */
object XtreamPlaybackUrlBuilder {
    fun build(
        playlist: PlaylistConfig,
        mediaType: XtreamMediaType,
        streamId: Long,
        containerExtension: String? = null
    ): String {
        require(playlist.kind == "XTREAM") { "Diese Playlist ist keine Xtream-Codes-Quelle." }
        require(streamId > 0) { "Ungültige Stream-ID." }
        val username = playlist.username?.takeIf(String::isNotBlank)
            ?: throw IllegalArgumentException("Xtream-Benutzername fehlt.")
        val password = playlist.secret?.takeIf(String::isNotBlank)
            ?: throw IllegalArgumentException("Xtream-Passwort fehlt.")

        val extension = containerExtension
            ?.trim()
            ?.removePrefix(".")
            ?.takeIf { it.matches(Regex("[A-Za-z0-9]{2,8}")) }
            ?: when (mediaType) {
                XtreamMediaType.LIVE -> "ts"
                XtreamMediaType.MOVIE, XtreamMediaType.SERIES_EPISODE -> "mp4"
            }

        val base = playlist.endpoint.trimEnd('/').toHttpUrl()
        return base.newBuilder()
            .addPathSegment(mediaType.path)
            .addPathSegment(username)
            .addPathSegment(password)
            .addPathSegment("$streamId.$extension")
            .build()
            .toString()
    }
}
