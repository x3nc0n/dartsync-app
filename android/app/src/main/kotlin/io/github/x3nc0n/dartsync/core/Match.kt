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
    /** Indexes of winning players, or teams when team mode is enabled. */
    var winners: List<Int>? = null
    /** Completed turns, oldest first. */
    val turns = mutableListOf<Turn>()
    var last: LastDart? = null
    /** Announcement produced when a turn ends, such as a halving. */
    var turnNote: String? = null

    fun context(config: MatchConfig): Context {
        val layout = teamLayout(config)
        return Context(layout.gameConfig, layout.playerToTeam[player], round, turn.darts.size)
    }

    fun view(config: MatchConfig, index: Int) = game.view(data, teamForPlayer(config, index), context(config))
}

data class TeamLayout(val playerToTeam: List<Int>, val members: List<List<Int>>, val gameConfig: MatchConfig)

fun teamLayout(config: MatchConfig): TeamLayout {
    val assignments = config.teams ?: config.players.indices.toList()
    require(assignments.size == config.players.size)
    val labels = assignments.distinct().sorted()
    val members = labels.map { label -> assignments.indices.filter { assignments[it] == label } }
    if (config.teams != null) {
        require(assignments.all { it >= 0 })
        require(members.size >= 2 && members.any { it.size > 1 })
    }
    val playerToTeam = assignments.map { labels.indexOf(it) }
    val gameConfig = if (config.teams == null) config else config.copy(players = members.map { config.players[it.first()] }, teams = null)
    return TeamLayout(playerToTeam, members, gameConfig)
}

fun teamIndex(teams: List<Int>?, playerCount: Int, player: Int): Int {
    if (teams == null) return player
    return teams.distinct().sorted().indexOf(teams[player])
}

fun teamCount(config: MatchConfig) = teamLayout(config).members.size

fun teamForPlayer(config: MatchConfig, player: Int) = teamIndex(config.teams, config.players.size, player)

fun teamMembers(config: MatchConfig, team: Int) = teamLayout(config).members[team]

/** Rebuild the whole match from its events, which makes undo simply "drop the last event". */
fun replay(config: MatchConfig, events: List<Int>): MatchState {
    val game = getGame(config.gameId)
    val layout = teamLayout(config)
    val count = layout.members.size
    val limit = game.maxRounds(config.options, count)
    val s = MatchState(game, game.init(layout.gameConfig), Turn(0, 1), List(config.players.size) { Tally() })
    var turnStart = s.data.copy()
    val memberCursors = IntArray(count)

    fun isOut(i: Int) = game.isOut(s.data, i)

    /** The next team still in the game, and whether that starts a new round. */
    fun following(): Pair<Int, Boolean> {
        for (step in 1..count) {
            val current = layout.playerToTeam[s.player]
            val i = (current + step) % count
            if (!isOut(i)) return i to (current + step >= count)
        }
        return layout.playerToTeam[s.player] to true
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
        val currentTeam = layout.playerToTeam[s.player]
        memberCursors[currentTeam] = (memberCursors[currentTeam] + 1) % layout.members[currentTeam].size
        val (nextTeam, wraps) = following()
        s.player = layout.members[nextTeam][memberCursors[nextTeam]]
        if (wraps) s.round++
        s.turn = Turn(s.player, s.round)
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
