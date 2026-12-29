package io.github.x3nc0n.dartsync.core

class Tally {
    var darts = 0
    var turns = 0
    var score = 0
    var marks = 0
    var highTurn = 0
    /** Turns of 100-139, 140-179 and 180. */
    var ton = 0
    var ton40 = 0
    var ton80 = 0
    var busts = 0
    /** Darts thrown per segment id, for heatmaps. */
    val hits = mutableMapOf<Int, Int>()
}

class Turn(val player: Int, val round: Int) {
    val darts = mutableListOf<Int>()
    var score = 0
    var marks = 0
    var bust = false
}

data class LastDart(val segment: Segment, val result: DartResult, val player: Int)

class MatchState(
    val game: Game<GameData>,
    var data: GameData,
    var turn: Turn,
    val tally: List<Tally>,
) {
    var player = 0
    var round = 1
    var turnOver = false
    /** Indexes of the winners once finished; more than one is a draw. */
    var winners: List<Int>? = null
    /** Completed turns, oldest first. */
    val turns = mutableListOf<Turn>()
    var last: LastDart? = null
    /** Announcement produced when a turn ends, such as a halving. */
    var turnNote: String? = null

    fun context(config: MatchConfig) = Context(config, player, round, turn.darts.size)

    fun view(config: MatchConfig, index: Int) = game.view(data, index, context(config))
}

/** Rebuild the whole match from its events, which makes undo simply "drop the last event". */
fun replay(config: MatchConfig, events: List<Int>): MatchState {
    val game = getGame(config.gameId)
    val count = config.players.size
    val limit = game.maxRounds(config.options, count)
    val s = MatchState(game, game.init(config), Turn(0, 1), List(count) { Tally() })
    var turnStart = s.data.copy()

    fun isOut(i: Int) = game.isOut(s.data, i)

    /** The next player still in the game, and whether that starts a new round. */
    fun following(): Pair<Int, Boolean> {
        for (step in 1..count) {
            val i = (s.player + step) % count
            if (!isOut(i)) return i to (s.player + step >= count)
        }
        return s.player to true
    }

    fun finishByStanding() {
        val values = List(count) { if (isOut(it)) Double.NEGATIVE_INFINITY else game.standing(s.data, it, config.options) }
        val best = values.max()
        s.winners = values.indices.filter { values[it] == best }
    }

    fun completeTurn() {
        s.turnOver = true
        val t = s.tally[s.player]
        if (!s.turn.bust && s.winners == null) {
            game.endTurn(s.data, s.context(config))?.let { end ->
                if (end.winner != null) s.winners = listOf(end.winner) else if (end.finish) finishByStanding()
                if (end.note != null) s.turnNote = end.note
            }
        }
        val total = if (s.turn.bust) 0 else s.turn.score
        t.turns++
        t.score += total
        if (!s.turn.bust) t.marks += s.turn.marks
        t.highTurn = maxOf(t.highTurn, total)
        when {
            total >= 180 -> t.ton80++
            total >= 140 -> t.ton40++
            total >= 100 -> t.ton++
        }
        s.turns += s.turn
        if (s.winners != null) return
        val (_, wraps) = following()
        if (limit > 0 && wraps && s.round >= limit) finishByStanding()
    }

    fun advance() {
        if (!s.turnOver) completeTurn()
        if (s.winners != null) return
        val (next, wraps) = following()
        s.player = next
        if (wraps) s.round++
        s.turn = Turn(next, s.round)
        s.turnOver = false
        s.last = null
        s.turnNote = null
        turnStart = s.data.copy()
    }

    for (event in events) {
        if (s.winners != null) break
        if (event == NEXT || event == BUTTON) {
            advance()
            continue
        }
        // Darts registered after the turn ended are ignored until NEXT.
        if (s.turnOver) continue

        val seg = segment(event)
        val result = game.dart(s.data, s.context(config), seg)
        val t = s.tally[s.player]
        t.darts++
        t.hits[seg.id] = (t.hits[seg.id] ?: 0) + 1
        s.turn.darts += seg.id
        s.turn.score += result.score
        s.turn.marks += result.marks
        s.last = LastDart(seg, result, s.player)

        if (result.bust) {
            s.turn.bust = true
            t.busts++
            s.data = turnStart.copy()
        }
        if (result.winner != null) s.winners = listOf(result.winner) else if (result.finish) finishByStanding()
        if (s.winners != null || result.bust || result.endTurn || s.turn.darts.size >= 3) completeTurn()
    }
    return s
}
