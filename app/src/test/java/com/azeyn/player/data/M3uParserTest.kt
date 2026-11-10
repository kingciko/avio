package com.azeyn.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {
    @Test fun parsesQuotedAttributesAndTitlesContainingCommas() {
        val entries = M3uParser.parse(
            """#EXTM3U
#EXTINF:-1 tvg-id="channel.1" tvg-logo="https://cdn.example/logo.png" group-title="News, World",News, World HD
https://cdn.example/live/1.m3u8
"""
        )
        assertEquals(1, entries.size)
        assertEquals("News, World HD", entries.single().title)
        assertEquals("channel.1", entries.single().tvgId)
        assertEquals("News, World", entries.single().group)
    }

    @Test fun fallsBackToTvgNameWhenDisplayTitleIsEmpty() {
        val entry = M3uParser.parse(
            """#EXTM3U
#EXTINF:-1 tvg-name="Fallback", 
https://cdn.example/stream
"""
        ).single()
        assertEquals("Fallback", entry.title)
        assertNull(entry.logoUrl)
    }

    @Test fun ignoresNonHttpStreamLines() {
        val entries = M3uParser.parse(
            """#EXTM3U
#EXTINF:-1,Invalid
file:///local/video.ts
#EXTINF:-1,Valid
https://cdn.example/valid.ts
"""
        )
        assertEquals(1, entries.size)
        assertTrue(entries.single().streamUrl.startsWith("https://"))
    }
}
