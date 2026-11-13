package com.azeyn.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistRepositoryTest {
    @Test fun parsesExtendedM3uMetadata() {
        val input="""#EXTM3U
#EXTINF:-1 tvg-id="one" tvg-name="News HD" tvg-logo="https://example.org/logo.png" group-title="News",News HD
https://example.org/live.m3u8
#EXTINF:-1 group-title="Sports",Sports One
https://example.org/sports
"""
        val entries=M3uParser.parse(input)
        assertEquals(2,entries.size)
        assertEquals("News HD",entries[0].title)
        assertEquals("News",entries[0].group)
        assertEquals("one",entries[0].tvgId)
        assertEquals("https://example.org/logo.png",entries[0].logoUrl)
        assertEquals("Sports One",entries[1].title)
        assertTrue(entries.all { it.streamUrl.startsWith("https://") })
    }

    @Test fun ignoresCommentsAndInvalidLines() {
        val entries=M3uParser.parse("#EXTM3U\n# comment\nnot-a-url\n")
        assertTrue(entries.isEmpty())
    }
}
