package com.avio.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class SmartGroupsTest {
    private val rules = SmartGroups.parse(File("src/main/resources/avio/smart_groups.tsv").readText())

    private fun cat(name: String, group: String? = null) = SmartGroups.classify(rules, name, group)?.second

    @Test fun cleansNames() {
        assertEquals("Sat.1", SmartGroups.cleanName("DE: Sat.1"))
        assertEquals("Sat.1 HD", SmartGroups.cleanName("|DE| Sat.1 HD"))
        assertEquals("ProSieben", SmartGroups.cleanName("[DE] ProSieben"))
        assertEquals("RTL", SmartGroups.cleanName("DE - RTL"))
        assertEquals("ARD", SmartGroups.cleanName("ARD"))
        assertEquals("sat1", SmartGroups.normalize("DE: Sat.1 FHD"))
    }

    @Test fun classifies() {
        assertEquals("Öffentlich-Rechtlich", cat("DE: Das Erste HD"))
        assertEquals("Öffentlich-Rechtlich", cat("ZDF"))
        assertEquals("Öffentlich-Rechtlich", cat("DE: NDR Hamburg"))
        assertEquals("Privat", cat("DE: Sat.1 HD"))
        assertEquals("Privat", cat("Pro7 FHD", "DEUTSCHLAND"))
        assertEquals("Privat", cat("RTL", "DE | Vollprogramm"))
        assertEquals("Sky Bundesliga", cat("DE: Sky Sport Bundesliga 1 HD"))
        assertEquals("Sky Sport", cat("DE: Sky Sport F1"))
        assertEquals("Sky Cinema", cat("Sky Cinema Premieren", "DE SKY"))
        assertEquals("DAZN", cat("DAZN 1 FHD"))
        assertEquals("Kinder", cat("DE: Super RTL"))
        assertEquals("Nachrichten", cat("DE: n-tv"))
        assertEquals("Doku", cat("DE: DMAX"))
        assertEquals("Österreich", cat("AT: ORF 1"))
        assertEquals("Weitere", cat("DE: Irgendwas TV"))
        // Foreign and unmarked Sky stays out.
        assertNull(cat("UK: Sky Sports Main Event"))
        assertNull(cat("Sky Sport Bundesliga"))
        assertNull(cat("RTL", "BE | Belgique"))
        assertNull(cat("Bravo TV"))
    }
}
