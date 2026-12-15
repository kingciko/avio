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
        assertEquals("Ulusal", cat("TR: Kanal D HD"))
        assertEquals("Ulusal", cat("ATV", "TURKIYE ULUSAL"))
        assertEquals("Haber", cat("TR | Habertürk"))
        assertEquals("beIN Sports", cat("TR: beIN Sports 1 HD"))
        assertEquals("Çocuk", cat("TR: TRT Çocuk"))
        assertEquals("Rai", cat("IT: Rai 1 HD"))
        assertEquals("Mediaset", cat("Canale 5"))
        assertEquals("Sky Sport", cat("IT: Sky Sport Calcio"))
        assertEquals("BBC", cat("UK: BBC One London"))
        assertEquals("Sky Sports", cat("UK: Sky Sports Main Event"))
        assertEquals("TNT Sports", cat("TNT Sports 1", "UK SPORTS"))
        assertEquals("Free-TV", cat("ES: Antena 3"))
        assertEquals("Movistar+ Deportes", cat("ES: M+ LaLiga"))
        assertEquals("Kinder", cat("ES: Clan TVE"))
        assertEquals("Weitere", cat("IT: Qualcosa TV"))
        // Foreign and unmarked Sky stays out.
        assertNull(cat("FR: TF1"))
        assertNull(cat("Sky Sport Bundesliga"))
        assertNull(cat("RTL", "BE | Belgique"))
        assertEquals("Österreich", cat("ATV"))
        assertNull(cat("Bravo TV"))
    }
}
