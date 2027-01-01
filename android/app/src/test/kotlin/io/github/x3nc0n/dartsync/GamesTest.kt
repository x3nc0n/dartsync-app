package io.github.x3nc0n.dartsync

import io.github.x3nc0n.dartsync.core.BUTTON
import io.github.x3nc0n.dartsync.core.DBL_BULL
import io.github.x3nc0n.dartsync.core.GAMES
import io.github.x3nc0n.dartsync.core.KillerData
import io.github.x3nc0n.dartsync.core.MISS
import io.github.x3nc0n.dartsync.core.MatchConfig
import io.github.x3nc0n.dartsync.core.NEXT
import io.github.x3nc0n.dartsync.core.ORDER
import io.github.x3nc0n.dartsync.core.Options
import io.github.x3nc0n.dartsync.core.PlayerInfo
import io.github.x3nc0n.dartsync.core.REAL
import io.github.x3nc0n.dartsync.core.TOUCH
import io.github.x3nc0n.dartsync.core.allOf
import io.github.x3nc0n.dartsync.core.botThrow
import io.github.x3nc0n.dartsync.core.centreOf
import io.github.x3nc0n.dartsync.core.checkout
import io.github.x3nc0n.dartsync.core.double
import io.github.x3nc0n.dartsync.core.getGame
import io.github.x3nc0n.dartsync.core.innerSingle
import io.github.x3nc0n.dartsync.core.replay
import io.github.x3nc0n.dartsync.core.segment
import io.github.x3nc0n.dartsync.core.segmentAt
import io.github.x3nc0n.dartsync.core.single
import io.github.x3nc0n.dartsync.core.teamCount
import io.github.x3nc0n.dartsync.core.teamForPlayer
import io.github.x3nc0n.dartsync.core.triple
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

fun config(gameId: String, options: Options = emptyMap(), players: Int = 2) = MatchConfig(
    gameId = gameId,
    options = getGame(gameId).defaultOptions() + options,
    players = List(players) { PlayerInfo("p$it", "P$it", "#fff", "🎯") },
    seed = 42,
    startedAt = 1000,
)

private fun main(c: MatchConfig, events: List<Int>, player: Int) = replay(c, events).view(c, player).main

private val T20 = triple(20)

class GamesTest {
    private val x01 = config("x01", mapOf("start" to 301, "out" to "double"))

    /** P0 reaches 121, P1 just misses. */
    private val toOneTwentyOne = listOf(T20, T20, T20, NEXT, MISS, NEXT)

    @Test
    fun x01BustRestoresTheWholeTurn() {
        val events = toOneTwentyOne + listOf(single(20), T20, T20)
        val state = replay(x01, events)
        assertTrue(state.turn.bust)
        assertEquals("121", main(x01, events, 0))
        assertEquals(listOf(180, 1, 1), state.tally[0].let { listOf(it.score, it.ton80, it.busts) })
    }

    @Test
    fun x01StraightOutMayLeaveOne() {
        val events = toOneTwentyOne + listOf(T20, T20, NEXT, NEXT)
        val straight = config("x01", mapOf("start" to 301, "out" to "straight"))
        assertEquals("1", main(straight, events, 0))
        assertEquals(listOf(0), replay(straight, events + single(1)).winners)
        assertEquals("121", main(x01, events, 0))
    }

    @Test
    fun x01DoubleOutNeedsADouble() {
        val events = toOneTwentyOne + listOf(T20, single(11), NEXT, NEXT)
        assertEquals("50", main(x01, events, 0))
        assertEquals(listOf(0), replay(x01, events + DBL_BULL).winners)
    }

    @Test
    fun extraDartsAreIgnoredAndTheBoardButtonMeansNext() {
        val state = replay(x01, listOf(T20, T20, T20, T20, BUTTON, single(1)))
        assertEquals(1, state.player)
        assertEquals(listOf(3, 1), state.tally.map { it.darts })
    }

    @Test
    fun roundLimitDecidesOnScoreAndAllowsDraws() {
        val short = config("x01", mapOf("start" to 501, "rounds" to 10))
        val events = List(20) { listOf(single(1), NEXT) }.flatten()
        assertEquals(listOf(0, 1), replay(short, events).winners)
    }

    @Test
    fun teamsShareGameStateAndRotateTheirThrowers() {
        val teams = config("x01", mapOf("start" to 301), 3).copy(teams = listOf(0, 1, 0))
        val events = listOf(T20, NEXT, MISS, NEXT)
        val state = replay(teams, events)
        assertEquals(2, teamCount(teams))
        assertEquals(listOf(2, 2), listOf(state.player, state.round))
        assertEquals(listOf(1, 1, 0), state.tally.map { it.darts })
        assertEquals("241", state.view(teams, 2).main)
        assertEquals("240", replay(teams, events + single(1)).view(teams, 0).main)
        assertEquals(0, teamForPlayer(teams, 2))
        val finish = teams.copy(options = getGame("x01").defaultOptions() + mapOf("start" to 40))
        assertEquals(listOf(0), replay(finish, listOf(double(20))).winners)
    }

    @Test
    fun checkoutRoutes() {
        assertEquals(listOf("T20", "T20", "D-BULL"), checkout(170, 3, "double")?.map { segment(it).name })
        assertNull(checkout(169, 3, "double"))
        assertEquals(listOf(double(20)), checkout(40, 1, "double"))
    }

    @Test
    fun cricketCountsScoringHitsAsMarks() {
        val c = config("cricket")
        assertEquals(6, replay(c, listOf(T20, T20, NEXT)).tally[0].marks)
        assertEquals("60", main(c, listOf(T20, T20), 0))
    }

    @Test
    fun cricketCutThroatScoresAgainstOpenOpponents() {
        val cut = config("cricket", mapOf("mode" to "cutthroat"))
        assertEquals("0", main(cut, listOf(T20, T20), 0))
        assertEquals("60", main(cut, listOf(T20, T20), 1))
    }

    @Test
    fun cricketWinsOnceEverythingIsClosedWithTheLead() {
        val c = config("cricket")
        val events = listOf(T20, triple(19), triple(18), NEXT, NEXT, triple(17), triple(16), triple(15), NEXT, NEXT, DBL_BULL)
        assertNull(replay(c, events).winners)
        assertEquals(listOf(0), replay(c, events + single(25)).winners)
    }

    @Test
    fun partyGameScoring() {
        assertEquals("115", main(config("countup"), listOf(T20, DBL_BULL, single(5)), 0))
        val gotcha = listOf(T20, NEXT, T20)
        assertEquals("0", main(config("gotcha"), gotcha, 0))
        assertEquals("60", main(config("gotcha"), gotcha, 1))
        assertEquals(listOf(0), replay(config("shanghai"), listOf(single(1), double(1), triple(1))).winners)
        assertEquals("5", main(config("baseball"), listOf(triple(1), T20, double(1)), 0))
        assertEquals("20", main(config("halveit"), listOf(MISS, MISS, MISS), 0))
        assertEquals("3", main(config("clock"), listOf(single(1), single(3), single(2)), 0))
        assertEquals("25", main(config("bobs27"), listOf(MISS, MISS, MISS), 0))
    }

    @Test
    fun killerArmsOnTheDoubleAndEliminates() {
        val c = config("killer")
        val number = (replay(c, emptyList()).data as KillerData).number
        assertEquals(2, number.toSet().size)
        assertEquals(listOf(0), replay(c, listOf(double(number[0]), triple(number[1]))).winners)
    }

    @Test
    fun everyGameCanBePlayedToAResultByTheComputer() {
        var seed = 7L
        val random = {
            seed = seed * 48271 % 2147483647
            seed / 2147483647.0
        }
        for (game in GAMES) {
            val c = config(game.id)
            val events = mutableListOf<Int>()
            var state = replay(c, events)
            while (state.winners == null && events.size < 2000) {
                events += if (state.turnOver) NEXT else botThrow(game.aim(state.data, state.context(c)), 3, random)
                state = replay(c, events)
            }
            assertNotNull(game.id, state.winners)
        }
    }

    @Test
    fun everyGameSupportsSharedTeamProgress() {
        var seed = 7L
        val random = {
            seed = seed * 48271 % 2147483647
            seed / 2147483647.0
        }
        for (game in GAMES) {
            val c = config(game.id, players = 3).copy(teams = listOf(0, 1, 0))
            val events = mutableListOf<Int>()
            var state = replay(c, events)
            while (state.winners == null && events.size < 5000) {
                events += if (state.turnOver) NEXT else botThrow(game.aim(state.data, state.context(c)), 3, random)
                state = replay(c, events)
            }
            assertNotNull("${game.id} in team mode", state.winners)
        }
    }

    @Test
    fun everySegmentCentreMapsBackToItself() {
        for (id in ORDER.flatMap(::allOf)) {
            for (rings in listOf(REAL, TOUCH)) {
                val (x, y) = centreOf(id, rings)
                assertEquals(segment(id).name, id, segmentAt(x, y, rings))
            }
        }
        assertEquals(DBL_BULL, segmentAt(0.0, 0.0))
        assertEquals(MISS, segmentAt(0.0, -1.2))
        assertEquals(innerSingle(20), segmentAt(0.0, -0.3))
    }
}
