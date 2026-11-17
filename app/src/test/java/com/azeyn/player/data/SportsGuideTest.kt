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

    private val kickoff = 1_800_000_000_000L
    private fun fx(id: String, home: String, away: String, league: String = "Bundesliga", start: Long = kickoff) =
        Fixture(id, Sport.FOOTBALL, league, "Germany", home, away, null, start, "scheduled", null, null, null, null, null, null)
    private val fixtures = listOf(
        fx("1", "Bayern München", "Borussia Dortmund"),
        fx("2", "Borussia Mönchengladbach", "1. FC Köln"),
        fx("3", "Manchester City", "Arsenal", "Premier League"),
        fx("4", "Manchester United", "Chelsea", "Premier League"),
        fx("5", "Galatasaray", "Fenerbahçe", "Süper Lig", kickoff + 3 * 3_600_000L)
    )
    private fun match(title: String, start: Long = kickoff - 30 * 60_000L, end: Long = kickoff + 2 * 3_600_000L, desc: String? = null) =
        FixtureMatcher.match(Sport.FOOTBALL, title, desc, start, end, fixtures)?.id

    @Test fun fixturesMatchDifferentSpellings() {
        assertEquals("1", match("Bundesliga: FC Bayern München - BVB"))
        assertEquals("1", match("Bayern vs. Dortmund (Live)"))
        assertEquals("2", match("Gladbach – Köln"))
        assertEquals("2", match("Borussia Moenchengladbach gegen 1. FC Koeln"))
        assertEquals("3", match("Manchester City - Arsenal"))
        assertEquals("4", match("Man Utd v Chelsea"))
        assertEquals("5", match("Süper Lig: GS - FB", start = kickoff + 2 * 3_600_000L, end = kickoff + 5 * 3_600_000L))
    }

    @Test fun fixturesNeedTheRightTime() {
        // Programme starts after kickoff + 15 min, or ends before half time: not this game.
        assertNull(match("Bayern - Dortmund", start = kickoff + 20 * 60_000L))
        assertNull(match("Bayern - Dortmund", end = kickoff + 10 * 60_000L))
        // Yesterday's game of the same teams.
        assertNull(match("Bayern - Dortmund", start = kickoff - 26 * 3_600_000L, end = kickoff - 23 * 3_600_000L))
    }

    @Test fun leagueAloneOnlyWhenUnique() {
        assertNull(match("Bundesliga: Live"))                 // two Bundesliga games at that time
        assertEquals("5", match("Süper Lig Canlı", start = kickoff + 2 * 3_600_000L, end = kickoff + 5 * 3_600_000L))
        assertNull(match("Bundesliga Konferenz"))
    }

    @Test fun eventsOfOneFixtureAreMerged() {
        val ch = { k: String -> LiveChannel(k, k, null, "g", "http://x/$k", null, 0, null) }
        val events = listOf(
            SportEvent("a", "FC Bayern München - Borussia Dortmund", Sport.FOOTBALL, kickoff - 30 * 60_000L, kickoff + 2 * 3_600_000L, null, listOf(ch("sky"))),
            SportEvent("b", "Bayern vs BVB", Sport.FOOTBALL, kickoff - 15 * 60_000L, kickoff + 2 * 3_600_000L, null, listOf(ch("dazn"))),
            SportEvent("c", "Darts: PDC", Sport.DARTS, kickoff, kickoff + 3_600_000L, null, listOf(ch("sport1")))
        )
        val out = SportsGuide.withFixtures(events, fixtures, kickoff - 3_600_000L)
        assertEquals(2, out.size)
        val game = out.first { it.fixture != null }
        assertEquals("Bayern München – Borussia Dortmund", game.title)
        assertEquals(listOf("sky", "dazn"), game.channels.map { it.key })
        assertEquals(kickoff, game.startMs)
    }
}
