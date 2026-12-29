package io.github.x3nc0n.dartsync.core

val CRICKET_NUMBERS = listOf(20, 19, 18, 17, 16, 15, 25)

class CricketData(val marks: List<IntArray>, val points: IntArray) : GameData {
    override fun copy() = CricketData(marks.map { it.copyOf() }, points.copyOf())
}

object Cricket : Game<CricketData>(
    id = "cricket",
    name = "Cricket",
    tagline = "Close 15-20 and bull before your rivals",
    rules = listOf(
        "Hit 15-20 and the bull three times each to close them (double = 2, triple = 3).",
        "Standard: extra hits on your closed numbers score for you while any opponent is still open. Close everything with the most points.",
        "Cut throat: extra hits give points to opponents who are still open. Fewest points wins.",
        "No score: first to close everything wins.",
    ),
    group = Group.Classic,
    accent = 0xFF2EC4B6,
    options = listOf(
        OptionSpec(
            "mode", "Scoring",
            listOf(Choice("standard", "Standard"), Choice("cutthroat", "Cut throat"), Choice("noscore", "No score")),
            "standard",
        ),
        OptionSpec("rounds", "Round limit", numberChoices(15, 20, 25) + Choice(0, "None"), 20),
    ),
    targets = CRICKET_NUMBERS,
) {
    override fun init(config: MatchConfig) = CricketData(
        marks = config.players.map { IntArray(CRICKET_NUMBERS.size) },
        points = IntArray(config.players.size),
    )

    private fun closedAll(data: CricketData, p: Int) = data.marks[p].all { it >= 3 }

    private fun winnerOf(data: CricketData, current: Int, mode: String): Int? {
        val order = listOf(current) + data.points.indices.filter { it != current }
        return order.find { p ->
            closedAll(data, p) && (
                mode == "noscore" ||
                    data.points.all { other -> if (mode == "cutthroat") data.points[p] <= other else data.points[p] >= other }
                )
        }
    }

    override fun dart(data: CricketData, ctx: Context, seg: Segment): DartResult {
        val index = CRICKET_NUMBERS.indexOf(seg.num)
        if (index < 0) return DartResult()
        val p = ctx.player
        val mode = ctx.config.options.str("mode")
        val closing = minOf(3 - data.marks[p][index], seg.mult)
        data.marks[p][index] += closing

        var extra = seg.mult - closing
        var score = 0
        val open = data.marks.indices.filter { it != p && data.marks[it][index] < 3 }
        if (extra > 0 && mode != "noscore" && open.isNotEmpty()) {
            score = extra * seg.num
            if (mode == "standard") data.points[p] += score else open.forEach { data.points[it] += score }
        } else {
            extra = 0
        }

        val marks = closing + extra
        val note = if (closing > 0 && data.marks[p][index] == 3) "CLOSED" else null
        val winner = winnerOf(data, p, mode)
        if (winner != null) return DartResult(marks = marks, score = score, winner = winner)
        // Nobody can score any more, so the points decide.
        if (data.marks.all { m -> m.all { it >= 3 } }) return DartResult(marks = marks, score = score, finish = true)
        return DartResult(marks = marks, score = score, note = note)
    }

    override fun maxRounds(options: Options, players: Int) = options.int("rounds")

    /** Higher is better in every mode. */
    override fun standing(data: CricketData, player: Int, options: Options): Double {
        val marks = data.marks[player].sum()
        return when (options.str("mode")) {
            "noscore" -> marks.toDouble()
            "cutthroat" -> -data.points[player] + marks / 1000.0
            else -> data.points[player] + marks / 1000.0
        }
    }

    override fun view(data: CricketData, player: Int, ctx: Context) = PlayerView(
        main = if (ctx.config.options.str("mode") == "noscore") "${data.marks[player].sum()}/21" else data.points[player].toString(),
        marks = data.marks[player].toList(),
    )

    private fun openNumbers(data: CricketData, ctx: Context): List<Int> {
        val mine = data.marks[ctx.player]
        val unclosed = CRICKET_NUMBERS.filterIndexed { i, _ -> mine[i] < 3 }
        if (ctx.config.options.str("mode") == "noscore") return unclosed
        val scoring = CRICKET_NUMBERS.filterIndexed { i, _ -> mine[i] >= 3 && data.marks.any { it[i] < 3 } }
        return unclosed + scoring
    }

    override fun highlight(data: CricketData, ctx: Context) = openNumbers(data, ctx).flatMap(::allOf)

    override fun aim(data: CricketData, ctx: Context): Int {
        val next = openNumbers(data, ctx).firstOrNull() ?: 20
        return if (next == 25) DBL_BULL else triple(next)
    }
}
