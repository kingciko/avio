package com.azeyn.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SportsGuideTest {
    private fun p(title: String, description: String? = null) = EpgProgram(title, 0L, 3_600_000L, description)

    @Test fun recognisesMatchesOnAnyChannel() {
        assertEquals(Sport.FOOTBALL, SportsGuide.classify(p("Fußball: DFB-Pokal – FC Bayern München vs. Holstein Kiel"), null, false))
        assertEquals(Sport.FOOTBALL, SportsGuide.classify(p("Süper Lig: Galatasaray - Fenerbahçe"), null, false))
        assertEquals(Sport.ICE_HOCKEY, SportsGuide.classify(p("PENNY DEL: Eisbären Berlin - Adler Mannheim"), null, false))
        assertEquals(Sport.AMERICAN_FOOTBALL, SportsGuide.classify(p("NFL: Chiefs vs. Bills"), null, false))
        assertEquals(Sport.BASKETBALL, SportsGuide.classify(p("NBA Live: Lakers vs. Celtics"), null, false))
        // "Copa del Rey" is football, not ice hockey.
        assertEquals(Sport.FOOTBALL, SportsGuide.classify(p("Copa del Rey: Real Madrid - Sevilla"), null, false))
    }

    @Test fun ignoresHighlightsAndNonSport() {
        assertNull(SportsGuide.classify(p("Bundesliga Highlights"), null, true))
        assertNull(SportsGuide.classify(p("Fußball: Zusammenfassung 12. Spieltag"), null, true))
        assertNull(SportsGuide.classify(p("Tatort - Der letzte Schuss"), null, false))
        assertNull(SportsGuide.classify(p("Sportschau"), null, false))
        assertNull(SportsGuide.classify(p("NBA Action"), null, false))
    }

    @Test fun genericSportsChannelsNeedAMatchOrLiveCue() {
        assertEquals(Sport.OTHER, SportsGuide.classify(p("Live: Team A - Team B"), null, true))
        assertEquals(Sport.FOOTBALL, SportsGuide.classify(p("Team A - Team B"), Sport.FOOTBALL, true))
        assertNull(SportsGuide.classify(p("Sport-Talk am Abend"), null, true))
    }

    @Test fun identityMergesDifferentWritingsOfTheSameMatch() {
        val a = SportsGuide.identity("Fußball: Bundesliga: FC Bayern München – Borussia Dortmund (Live)")
        val b = SportsGuide.identity("Live: FC Bayern München vs. Borussia Dortmund")
        assertEquals(a, b)
    }
}
