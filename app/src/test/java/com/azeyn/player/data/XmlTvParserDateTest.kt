package com.azeyn.player.data

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class XmlTvParserDateTest {
    @Test fun xmltvOffsetPatternIsAccepted() {
        val parser = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        val parsed = parser.parse("20261110183000 +0100")
        assertNotNull(parsed)
        assertTrue(parsed!!.time > 0)
    }
}
