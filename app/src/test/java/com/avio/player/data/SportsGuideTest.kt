package com.avio.player.data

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
            // Darts has no schedule here: kept only because the guide says "live" and it starts soon.
            SportEvent("c", "Darts: PDC live", Sport.DARTS, kickoff, kickoff + 3_600_000L, null, listOf(ch("sport1")), liveMarked = true),
            // Same without "live", or something unknown: dropped.
            SportEvent("d", "Darts: PDC", Sport.DARTS, kickoff, kickoff + 3_600_000L, null, listOf(ch("sport2"))),
            SportEvent("e", "Live: Team A - Team B", Sport.OTHER, kickoff, kickoff + 3_600_000L, null, listOf(ch("sport3")), liveMarked = true)
        )
        val out = SportsGuide.withFixtures(events, fixtures, kickoff - 3_600_000L)
        assertEquals(2, out.size)
        val game = out.first { it.fixture != null }
        assertEquals("Bayern München – Borussia Dortmund", game.title)
        assertEquals(listOf("sky", "dazn"), game.channels.map { it.key })
        assertEquals(kickoff, game.startMs)
    }

    @Test fun replaysWithoutFixtureAreDropped() {
        val ch = LiveChannel("dazn", "DAZN 1", null, "g", "http://x/dazn", null, 0, null)
        val now = kickoff
        // Running now, but no game of these teams starts now: yesterday's Nations League, a Serie A replay.
        val replay1 = SportEvent("r1", "UEFA Nations League: Deutschland - Italien", Sport.FOOTBALL, now - 30 * 60_000L, now + 90 * 60_000L, null, listOf(ch))
        val replay2 = SportEvent("r2", "Serie A: Inter - Milan", Sport.FOOTBALL, now - 10 * 60_000L, now + 100 * 60_000L, null, listOf(ch))
        val out = SportsGuide.withFixtures(listOf(replay1, replay2), fixtures, now)
        assertEquals(emptyList<SportEvent>(), out)
        // Without any schedule from the server nothing unconfirmed is shown as running.
        assertEquals(emptyList<SportEvent>(), SportsGuide.withFixtures(listOf(replay2), emptyList(), now))
        assertEquals(false, replay2.isLive(now))
        assertEquals(true, replay2.copy(liveMarked = true).isLive(now))
    }

    @Test fun replayHintsInTheGuideAreNotEvents() {
        assertNull(SportsGuide.classify(EpgProgram("Serie A: Inter - Milan", 0L, 1L, "Wiederholung vom Sonntag"), null, true))
        assertNull(SportsGuide.classify(p("Nations League: Deutschland - Italien (Wdh.)"), null, true))
    }

    @Test fun golfAndTennisMatchByTournamentAndTime() {
        // Sole golf event at that time, title without tour name: only with "live".
        val only = listOf(Fixture("g2", Sport.GOLF, "PGA Tour", null, null, null, "RSM Classic", kickoff, "scheduled", null, null, null, null, null, null))
        assertNull(FixtureMatcher.match(Sport.GOLF, "Golf: Training mit Profis", null, kickoff, kickoff + 2 * 3_600_000L, only))
        assertEquals("g2", FixtureMatcher.match(Sport.GOLF, "Golf live", null, kickoff, kickoff + 2 * 3_600_000L, only)?.id)
        val golf = Fixture("g", Sport.GOLF, "PGA Tour", null, null, null, "RSM Classic", kickoff, "scheduled", null, null, null, null, null, null)
        val atp = Fixture("t", Sport.TENNIS, "ATP Finals", null, null, null, "Sinner vs Alcaraz", kickoff, "scheduled", null, null, null, null, null, null)
        val list = listOf(golf, atp)
        assertEquals("g", FixtureMatcher.match(Sport.GOLF, "Golf: PGA Tour live", null, kickoff + 60 * 60_000L, kickoff + 5 * 3_600_000L, list)?.id)
        assertEquals("t", FixtureMatcher.match(Sport.TENNIS, "Tennis: ATP Finals Turin", null, kickoff - 15 * 60_000L, kickoff + 3 * 3_600_000L, list)?.id)
        // Golf at a time no round is played: no match.
        assertNull(FixtureMatcher.match(Sport.GOLF, "Golf: PGA Tour", null, kickoff + 20 * 3_600_000L, kickoff + 22 * 3_600_000L, list))
    }

    @Test fun tvListingsFindThePlaylistChannel() {
        val sky = LiveChannel("s1", "DE: Sky Sport Bundesliga 1 HD", null, "g", "http://x/s1", null, 0, null)
        val other = LiveChannel("s2", "DE: Sky Sport News HD", null, "g", "http://x/s2", null, 0, null)
        val game = fx("1", "Bayern München", "Borussia Dortmund").copy(tv = listOf("Sky Sport Bundesliga 1"))
        // The provider's guide has nothing for it – the TV listing alone puts it on the right channel.
        val out = SportsGuide.withFixtures(emptyList(), listOf(game), kickoff - 3_600_000L, listOf(sky, other))
        assertEquals(1, out.size)
        assertEquals(listOf("s1"), out[0].channels.map { it.key })
        assertEquals(kickoff, out[0].startMs)
    }

    private fun league(sport: Sport, league: String, country: String?) = SportLeagues.wanted(
        SportEvent("x", "A – B", sport, 0L, 1L, null, emptyList(),
            Fixture("x", sport, league, country, "A", "B", null, 0L, "scheduled", null, null, null, null, null, null))
    )

    @Test fun onlyWantedLeagues() {
        assertEquals(true, league(Sport.FOOTBALL, "Premier League", "England"))
        assertEquals(false, league(Sport.FOOTBALL, "Premier League", "Russia"))
        assertEquals(false, league(Sport.FOOTBALL, "Serie A", "Brazil"))
        assertEquals(false, league(Sport.FOOTBALL, "2. Bundesliga", "Germany"))
        assertEquals(true, league(Sport.FOOTBALL, "Süper Lig", "Turkey"))
        assertEquals(true, league(Sport.FOOTBALL, "UEFA Champions League", "World"))
        assertEquals(true, league(Sport.FOOTBALL, "Friendlies", "World"))
        assertEquals(false, league(Sport.FOOTBALL, "Friendlies Clubs", "World"))
        assertEquals(true, league(Sport.BASKETBALL, "NBA", "USA"))
        assertEquals(true, league(Sport.BASKETBALL, "Euroleague", "Europe"))
        assertEquals(true, league(Sport.ICE_HOCKEY, "DEL", "Germany"))
        assertEquals(false, league(Sport.ICE_HOCKEY, "NHL", "USA"))
        assertEquals(true, league(Sport.AMERICAN_FOOTBALL, "NFL", "USA"))
        assertEquals(false, league(Sport.TENNIS, "ATP Finals", "World"))
        assertEquals(true, league(Sport.FOOTBALL, "DFB Pokal", "Germany"))
        assertEquals(true, league(Sport.FOOTBALL, "Cup", "Turkey"))
        assertEquals(false, league(Sport.FOOTBALL, "Cup", "Brazil"))
        assertEquals(false, league(Sport.FOOTBALL, "Copa Libertadores", "World"))
    }
}
