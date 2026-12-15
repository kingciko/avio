package com.avio.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvLogosTest {
    private fun path(name: String, group: String? = null) =
        TvLogos.find(name, group)?.substringAfter("/countries/")

    @Test fun findsLogos() {
        assertEquals("germany/rtl-de.png", path("DE: RTL HD"))
        assertEquals("germany/vox-de.png", path("VOX  HD", "[DE] DEUTSCHLAND"))
        assertEquals("germany/sat-1-gold-de.png", path("SAT 1 GOLD HD", "[DE] DEUTSCHLAND"))
        assertEquals("germany/pro-sieben-de.png", path("DE: Pro7 FHD"))
        assertEquals(true, path("RTL 2 HD 1080P", "[DE] DEUTSCHLAND")?.contains("rtl-zwei"))
        assertEquals(true, path("DE: Sky Sport Bundesliga 1")?.contains("sky-sport-bundesliga-1"))
        assertNull(path("FR: TF1"))
        assertNull(path("DE: Gibtsnicht TV"))
    }
}
