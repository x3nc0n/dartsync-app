package io.github.x3nc0n.dartsync.core

private val NUMBERS = (20 downTo 1).toList()
private val SETUP = NUMBERS.map(::triple) + NUMBERS.map(::single) + listOf(BULL, DBL_BULL) + NUMBERS.map(::double)
private val FAVOURITE_DOUBLES = listOf(20, 16, 18, 12, 10, 8, 4, 2, 6, 14, 19, 17, 15, 13, 11, 9, 7, 5, 3, 1).map(::double)

private fun finishers(out: String): List<Int> = when (out) {
    "double" -> FAVOURITE_DOUBLES + DBL_BULL
    "master" -> FAVOURITE_DOUBLES + DBL_BULL + NUMBERS.map(::triple)
    else -> NUMBERS.map(::single) + BULL + FAVOURITE_DOUBLES + DBL_BULL + NUMBERS.map(::triple)
}

private fun canFinish(seg: Segment, out: String) =
    out == "straight" || seg.mult == 2 || (out == "master" && seg.mult == 3)

/** Shortest way to finish [remaining] with at most [darts] darts. */
fun checkout(remaining: Int, darts: Int, out: String): List<Int>? {
    if (remaining < 1 || darts < 1 || remaining > darts * 60) return null
    val last = finishers(out)
    for (length in 1..darts) {
        search(remaining, length, last)?.let { return it }
    }
    return null
}

private fun search(remaining: Int, length: Int, finishers: List<Int>): List<Int>? {
    for (last in finishers) {
        val left = remaining - segment(last).value
        if (length == 1) {
            if (left == 0) return listOf(last)
            continue
        }
        if (left < 1 || left > (length - 1) * 60) continue
        search(left, length - 1, SETUP)?.let { return it + last }
    }
    return null
}

class X01Data(val score: IntArray, val open: BooleanArray) : GameData {
    override fun copy() = X01Data(score.copyOf(), open.copyOf())
}

object X01 : Game<X01Data>(
    id = "x01",
    name = "01",
    tagline = "Race from 301, 501 or 701 down to zero",
    rules = listOf(
        "Each dart is subtracted from your score.",
        "First to reach exactly zero wins.",
        "Going below zero (or leaving 1 when you must finish on a double or triple) is a bust: your score returns to where the turn began.",
    ),
    group = Group.Classic,
    accent = 0xFFFF5A5F,
    options = listOf(
        OptionSpec("start", "Start score", numberChoices(301, 501, 701), 501),
        OptionSpec("in", "Start on", listOf(Choice("straight", "Any"), Choice("double", "Double in")), "straight"),
        OptionSpec(
            "out", "Finish on",
            listOf(Choice("straight", "Any"), Choice("double", "Double out"), Choice("master", "Master out")),
            "straight",
        ),
        OptionSpec("rounds", "Round limit", numberChoices(10, 15, 20) + Choice(0, "None"), 20),
    ),
) {
    override fun init(config: MatchConfig) = X01Data(
        score = IntArray(config.players.size) { config.options.int("start") },
        open = BooleanArray(config.players.size) { config.options.str("in") != "double" },
    )

    override fun dart(data: X01Data, ctx: Context, seg: Segment): DartResult {
        val p = ctx.player
        if (!data.open[p]) {
            if (seg.mult != 2) return DartResult(note = "Double in")
            data.open[p] = true
        }
        val out = ctx.config.options.str("out")
        val left = data.score[p] - seg.value
        if (left < 0 || (left == 0 && !canFinish(seg, out)) || (left == 1 && out != "straight")) {
            val why = when {
                left < 0 -> "BUST"
                left == 1 -> "Can't leave 1"
                out == "master" -> "Finish on a double or triple"
                else -> "Finish on a double"
            }
            return DartResult(bust = true, note = why)
        }
        data.score[p] = left
        return DartResult(score = seg.value, winner = if (left == 0) p else null)
    }

    override fun maxRounds(options: Options, players: Int) = options.int("rounds")

    override fun standing(data: X01Data, player: Int, options: Options) = -data.score[player].toDouble()

    override fun view(data: X01Data, player: Int, ctx: Context) = PlayerView(data.score[player].toString())

    private fun route(data: X01Data, ctx: Context) =
        if (data.open[ctx.player]) checkout(data.score[ctx.player], 3 - ctx.dart, ctx.config.options.str("out")) else null

    override fun hint(data: X01Data, ctx: Context): String? {
        if (!data.open[ctx.player]) return "Hit any double to start scoring"
        return route(data, ctx)?.joinToString("  ") { segment(it).name }
    }

    override fun highlight(data: X01Data, ctx: Context) = listOfNotNull(route(data, ctx)?.first())

    override fun aim(data: X01Data, ctx: Context): Int {
        if (!data.open[ctx.player]) return double(20)
        route(data, ctx)?.first()?.let { return it }
        val left = data.score[ctx.player]
        if (left > 61) return triple(20)
        // Set up a comfortable double for later.
        val setup = listOf(32, 40, 16, 8, 4, 2).find { left - it in 1..20 }
        return single(if (setup == null) 1 else left - setup)
    }
}
