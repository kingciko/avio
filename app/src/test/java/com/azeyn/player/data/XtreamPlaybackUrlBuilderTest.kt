package com.azeyn.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class XtreamPlaybackUrlBuilderTest {
    private val playlist = PlaylistConfig(
        id = "test",
        name = "Test",
        kind = "XTREAM",
        endpoint = "https://provider.example:8443",
        username = "user name",
        secret = "p@ss/word"
    )

    @Test fun buildsLiveUrlAndEncodesCredentialsAsPathSegments() {
        val url = XtreamPlaybackUrlBuilder.build(playlist, XtreamMediaType.LIVE, 42)
        assertEquals(
            "https://provider.example:8443/live/user%20name/p%40ss%2Fword/42.ts",
            url
        )
    }

    @Test fun usesProvidedContainerExtension() {
        val url = XtreamPlaybackUrlBuilder.build(
            playlist.copy(username = "u", secret = "p"),
            XtreamMediaType.MOVIE,
            77,
            ".mkv"
        )
        assertEquals("https://provider.example:8443/movie/u/p/77.mkv", url)
    }

    @Test fun rejectsInvalidStreamIds() {
        assertThrows(IllegalArgumentException::class.java) {
            XtreamPlaybackUrlBuilder.build(playlist, XtreamMediaType.LIVE, 0)
        }
    }

    @Test fun rejectsNonXtreamPlaylists() {
        assertThrows(IllegalArgumentException::class.java) {
            XtreamPlaybackUrlBuilder.build(playlist.copy(kind = "M3U"), XtreamMediaType.LIVE, 1)
        }
    }
}
