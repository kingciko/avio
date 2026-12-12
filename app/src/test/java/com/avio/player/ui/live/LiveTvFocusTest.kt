package com.avio.player.ui.live

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveTvFocusTest {
    @Test fun prefersThePlayingChannelOverTheFirstRow() {
        val keys = listOf("alle-1", "trt-1", "atv")
        assertEquals(1, LiveTvFocus.channelIndex(keys, "trt-1"))
    }

    @Test fun unknownChannelDoesNotStealTheFirstRow() {
        assertEquals(-1, LiveTvFocus.channelIndex(listOf("a", "b"), "missing"))
        assertEquals(-1, LiveTvFocus.channelIndex(listOf("a"), null))
    }
}