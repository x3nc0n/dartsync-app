package io.github.x3nc0n.dartsync.core

class Totals(val total: IntArray) : GameData {
    override fun copy() = Totals(total.copyOf())
}

object CountUp : Game<Totals>(
    id = "countup",
    name = "Count Up",
    tagline = "Eight rounds, highest total wins",
    rules = listOf("Every dart adds its value to your total.", "The highest total after the final round wins."),
    group = Group.Party,
    accent = 0xFFFFB703,
    options = listOf(OptionSpec("rounds", "Rounds", numberChoices(5, 8, 10), 8)),
) {
    override fun init(config: MatchConfig) = Totals(IntArray(config.players.size))

    override fun dart(data: Totals, ctx: Context, seg: Segment): DartResult {
        data.total[ctx.player] += seg.value
        return DartResult(score = seg.value)
    }

    override fun maxRounds(options: Options, players: Int) = options.int("rounds")
    override fun standing(data: Totals, player: Int, options: Options) = data.total[player].toDouble()
    override fun view(data: Totals, player: Int, ctx: Context) = PlayerView(data.total[player].toString())
    override fun aim(data: Totals, ctx: Context) = triple(20)
}

object Gotcha : Game<Totals>(
    id = "gotcha",
    name = "Gotcha",
    tagline = "Hit the target exactly; land on a rival to reset them",
    rules = listOf(
        "Add up your darts to reach the target score exactly.",
        "Going over the target is a bust.",
        "Matching an opponent's score exactly knocks them back to zero.",
    ),
    group = Group.Party,
    accent = 0xFFF15BB5,
    min = 2,
    options = listOf(OptionSpec("target", "Target", numberChoices(201, 301, 501), 301)),
) {
    override fun init(config: MatchConfig) = Totals(IntArray(config.players.size))

    override fun dart(data: Totals, ctx: Context, seg: Segment): DartResult {
        val p = ctx.player
        val target = ctx.config.options.int("target")
        val next = data.total[p] + seg.value
        if (next > target) return DartResult(bust = true, note = "BUST")
        data.total[p] = next
        if (next == target) return DartResult(score = seg.value, winner = p)
        var note: String? = null
        for (i in data.total.indices) {
            if (i != p && seg.value > 0 && data.total[i] == next) {
                data.total[i] = 0
                note = "GOTCHA!"
            }
        }
        return DartResult(score = seg.value, note = note)
    }

    override fun maxRounds(options: Options, players: Int) = 25
    override fun standing(data: Totals, player: Int, options: Options) = data.total[player].toDouble()

    override fun view(data: Totals, player: Int, ctx: Context) = PlayerView(
        main = data.total[player].toString(),
        sub = "${ctx.config.options.int("target") - data.total[player]} to go",
    )

    override fun aim(data: Totals, ctx: Context): Int {
        val need = ctx.config.options.int("target") - data.total[ctx.player]
        return when {
            need > 60 -> triple(20)
            need <= 20 -> single(need)
            need % 3 == 0 -> triple(need / 3)
            need % 2 == 0 && need <= 40 -> double(need / 2)
            else -> single(minOf(20, need - 20))
        }
    }
}

class KillerData(val number: IntArray, val lives: IntArray, val killer: BooleanArray) : GameData {
    override fun copy() = KillerData(number.copyOf(), lives.copyOf(), killer.copyOf())
}

object Killer : Game<KillerData>(
    id = "killer",
    name = "Killer",
    tagline = "Become a killer, then take everyone's lives",
    rules = listOf(
        "Everyone gets a random number.",
        "Hit the double of your number (or any part, depending on options) to become a killer.",
        "Killers remove lives by hitting a rival's number: double = 2, triple = 3. Hit your own and you lose lives too.",
        "Last player alive wins.",
    ),
    group = Group.Party,
    accent = 0xFF9B5DE5,
    min = 2,
    options = listOf(
        OptionSpec("lives", "Lives", numberChoices(3, 5, 7), 3),
        OptionSpec("arm", "Become killer on", listOf(Choice("double", "Double"), Choice("any", "Any hit")), "double"),
    ),
) {
    override fun init(config: MatchConfig): KillerData {
        val pool = (1..20).toMutableList()
        var state = config.seed.toInt()
        val number = IntArray(config.players.size) {
            state = state * 1664525 + 1013904223
            pool.removeAt((state ushr 8) % pool.size)
        }
        return KillerData(number, IntArray(number.size) { config.options.int("lives") }, BooleanArray(number.size))
    }

    private fun rivals(data: KillerData, p: Int) = data.lives.indices.filter { it != p && data.lives[it] > 0 }

    override fun dart(data: KillerData, ctx: Context, seg: Segment): DartResult {
        val p = ctx.player
        if (!data.killer[p]) {
            if (seg.num == data.number[p] && (ctx.config.options.str("arm") == "any" || seg.mult == 2)) {
                data.killer[p] = true
                return DartResult(note = "KILLER!")
            }
            return DartResult()
        }
        val victim = data.number.indexOf(seg.num)
        if (victim < 0 || data.lives[victim] <= 0) return DartResult()
        val taken = minOf(seg.mult, data.lives[victim])
        data.lives[victim] -= taken
        val alive = data.lives.indices.filter { data.lives[it] > 0 }
        val note = if (data.lives[victim] == 0) "ELIMINATED" else "-$taken LIFE"
        if (alive.size == 1) return DartResult(marks = taken, winner = alive[0], note = note)
        return DartResult(marks = taken, note = note, endTurn = data.lives[p] == 0)
    }

    override fun maxRounds(options: Options, players: Int) = 30

    override fun standing(data: KillerData, player: Int, options: Options) =
        data.lives[player] + if (data.killer[player]) 0.5 else 0.0

    override fun isOut(data: KillerData, player: Int) = data.lives[player] <= 0

    override fun view(data: KillerData, player: Int, ctx: Context) = PlayerView(
        main = if (data.lives[player] > 0) "♥".repeat(data.lives[player]) else "OUT",
        sub = "#${data.number[player]}${if (data.killer[player]) " · KILLER" else ""}",
        out = data.lives[player] <= 0,
    )

    override fun highlight(data: KillerData, ctx: Context): List<Int> {
        val p = ctx.player
        if (!data.killer[p]) {
            return if (ctx.config.options.str("arm") == "any") allOf(data.number[p]) else listOf(double(data.number[p]))
        }
        return rivals(data, p).flatMap { allOf(data.number[it]) }
    }

    override fun aim(data: KillerData, ctx: Context): Int {
        val p = ctx.player
        if (!data.killer[p]) {
            return if (ctx.config.options.str("arm") == "any") single(data.number[p]) else double(data.number[p])
        }
        val victim = rivals(data, p).maxByOrNull { data.lives[it] } ?: p
        return triple(data.number[victim])
    }
}

class ShanghaiData(val total: IntArray, var mults: Int = 0) : GameData {
    override fun copy() = ShanghaiData(total.copyOf(), mults)
}

object Shanghai : Game<ShanghaiData>(
    id = "shanghai",
    name = "Shanghai",
    tagline = "One number per round; S+D+T wins outright",
    rules = listOf(
        "Round 1 targets the 1, round 2 the 2, and so on. Only the round's number scores.",
        "Hit a single, double and triple of it in one turn (a Shanghai) to win immediately.",
        "Otherwise the highest total wins.",
    ),
    group = Group.Party,
    accent = 0xFF00BBF9,
    options = listOf(OptionSpec("rounds", "Rounds", numberChoices(7, 10, 20), 7)),
) {
    override fun init(config: MatchConfig) = ShanghaiData(IntArray(config.players.size))

    override fun dart(data: ShanghaiData, ctx: Context, seg: Segment): DartResult {
        if (ctx.dart == 0) data.mults = 0
        if (seg.num != ctx.round) return DartResult()
        data.total[ctx.player] += seg.value
        data.mults = data.mults or (1 shl seg.mult)
        if (data.mults == 0b1110) return DartResult(score = seg.value, winner = ctx.player, note = "SHANGHAI!")
        return DartResult(score = seg.value)
    }

    override fun maxRounds(options: Options, players: Int) = options.int("rounds")
    override fun standing(data: ShanghaiData, player: Int, options: Options) = data.total[player].toDouble()
    override fun view(data: ShanghaiData, player: Int, ctx: Context) = PlayerView(data.total[player].toString())
    override fun hint(data: ShanghaiData, ctx: Context) = "Target ${ctx.round}"
    override fun highlight(data: ShanghaiData, ctx: Context) = allOf(ctx.round)
    override fun aim(data: ShanghaiData, ctx: Context) = triple(ctx.round)
}

object Baseball : Game<Totals>(
    id = "baseball",
    name = "Baseball",
    tagline = "Nine innings, most runs wins",
    rules = listOf("Inning N targets number N.", "Single = 1 run, double = 2, triple = 3.", "Most runs after nine innings wins."),
    group = Group.Party,
    accent = 0xFF80ED99,
) {
    override fun init(config: MatchConfig) = Totals(IntArray(config.players.size))

    override fun dart(data: Totals, ctx: Context, seg: Segment): DartResult {
        if (seg.num != ctx.round) return DartResult()
        data.total[ctx.player] += seg.mult
        return DartResult(score = seg.mult, marks = seg.mult)
    }

    override fun maxRounds(options: Options, players: Int) = 9
    override fun standing(data: Totals, player: Int, options: Options) = data.total[player].toDouble()
    override fun view(data: Totals, player: Int, ctx: Context) = PlayerView(data.total[player].toString(), sub = "runs")
    override fun hint(data: Totals, ctx: Context) = "Inning ${ctx.round}: hit ${ctx.round}"
    override fun highlight(data: Totals, ctx: Context) = allOf(ctx.round)
    override fun aim(data: Totals, ctx: Context) = triple(ctx.round)
}

/** Totals plus whether the current turn has hit its target yet. */
class DrillData(val total: IntArray, var hit: Boolean = false) : GameData {
    override fun copy() = DrillData(total.copyOf(), hit)
}

private const val ANY_DOUBLE = -2
private const val ANY_TRIPLE = -3
private val HALVE = listOf(15, 16, ANY_DOUBLE, 17, 18, ANY_TRIPLE, 19, 20, 25)

private fun halveTarget(round: Int) = HALVE[minOf(round, HALVE.size) - 1]

private fun halveLabel(t: Int) = when (t) {
    25 -> "Bull"
    ANY_DOUBLE -> "Any double"
    ANY_TRIPLE -> "Any triple"
    else -> t.toString()
}

object HalveIt : Game<DrillData>(
    id = "halveit",
    name = "Halve It",
    tagline = "Miss the target and your score is halved",
    rules = listOf(
        "Targets in order: 15, 16, any double, 17, 18, any triple, 19, 20, bull.",
        "Hits add their value. Miss with all three darts and your score is halved.",
        "Highest score after the bull round wins.",
    ),
    group = Group.Party,
    accent = 0xFFFB5607,
) {
    override fun init(config: MatchConfig) = DrillData(IntArray(config.players.size) { 40 })

    override fun dart(data: DrillData, ctx: Context, seg: Segment): DartResult {
        val t = halveTarget(ctx.round)
        val hit = when (t) {
            ANY_DOUBLE -> seg.mult == 2
            ANY_TRIPLE -> seg.mult == 3
            else -> seg.num == t
        }
        if (!hit) return DartResult()
        data.hit = true
        data.total[ctx.player] += seg.value
        return DartResult(score = seg.value)
    }

    override fun endTurn(data: DrillData, ctx: Context): DartResult? {
        val halve = !data.hit
        data.hit = false
        if (!halve) return null
        data.total[ctx.player] = (data.total[ctx.player] + 1) / 2
        return DartResult(note = "HALVED")
    }

    override fun maxRounds(options: Options, players: Int) = HALVE.size
    override fun standing(data: DrillData, player: Int, options: Options) = data.total[player].toDouble()
    override fun view(data: DrillData, player: Int, ctx: Context) = PlayerView(data.total[player].toString())
    override fun hint(data: DrillData, ctx: Context) = "Target: ${halveLabel(halveTarget(ctx.round))}"

    override fun highlight(data: DrillData, ctx: Context): List<Int> = when (val t = halveTarget(ctx.round)) {
        ANY_DOUBLE -> (1..20).map(::double)
        ANY_TRIPLE -> (1..20).map(::triple)
        else -> allOf(t)
    }

    override fun aim(data: DrillData, ctx: Context): Int = when (val t = halveTarget(ctx.round)) {
        ANY_DOUBLE -> double(16)
        ANY_TRIPLE -> triple(20)
        25 -> DBL_BULL
        else -> triple(t)
    }
}

class ClockData(val position: IntArray) : GameData {
    override fun copy() = ClockData(position.copyOf())
}

/** 1-20 then the bull (25). */
private fun clockNumber(position: Int) = if (position >= 20) 25 else position + 1

object RoundTheClock : Game<ClockData>(
    id = "clock",
    name = "Round the Clock",
    tagline = "Hit 1 to 20 in order, then the bull",
    rules = listOf(
        "Hit 1, then 2, and so on up to 20, then the bull.",
        "With skips on, doubles move you 2 places and triples 3 (never past 20).",
    ),
    group = Group.Practice,
    accent = 0xFF4CC9F0,
    options = listOf(OptionSpec("skip", "Double/triple skips", listOf(Choice("off", "Off"), Choice("on", "On")), "off")),
) {
    override fun init(config: MatchConfig) = ClockData(IntArray(config.players.size))

    override fun dart(data: ClockData, ctx: Context, seg: Segment): DartResult {
        val p = ctx.player
        val at = data.position[p]
        if (seg.num != clockNumber(at)) return DartResult()
        if (at >= 20) {
            data.position[p] = 21
            return DartResult(marks = 1, winner = p)
        }
        data.position[p] = minOf(20, at + if (ctx.config.options.str("skip") == "on") seg.mult else 1)
        return DartResult(marks = 1)
    }

    override fun maxRounds(options: Options, players: Int) = 0
    override fun standing(data: ClockData, player: Int, options: Options) = data.position[player].toDouble()

    override fun view(data: ClockData, player: Int, ctx: Context): PlayerView {
        val target = clockNumber(data.position[player])
        return PlayerView(if (target == 25) "Bull" else target.toString(), sub = "${data.position[player]}/21")
    }

    override fun highlight(data: ClockData, ctx: Context) = allOf(clockNumber(data.position[ctx.player]))

    override fun aim(data: ClockData, ctx: Context): Int {
        val n = clockNumber(data.position[ctx.player])
        return when {
            n == 25 -> DBL_BULL
            ctx.config.options.str("skip") == "on" -> triple(n)
            else -> single(n)
        }
    }
}

private fun bobTarget(round: Int) = double(if (round > 20) 25 else round)

object Bobs27 : Game<DrillData>(
    id = "bobs27",
    name = "Bob's 27",
    tagline = "The classic doubles practice drill",
    rules = listOf(
        "Start on 27. Each round targets the next double, D1 to D20 then double bull.",
        "Each hit adds the double's value; a turn with no hits subtracts it.",
        "Drop to zero or below and you're out. Highest score wins.",
    ),
    group = Group.Practice,
    accent = 0xFFC77DFF,
) {
    override fun init(config: MatchConfig) = DrillData(IntArray(config.players.size) { 27 })

    override fun dart(data: DrillData, ctx: Context, seg: Segment): DartResult {
        if (seg.id != bobTarget(ctx.round)) return DartResult()
        data.hit = true
        data.total[ctx.player] += seg.value
        return DartResult(score = seg.value, marks = 1)
    }

    override fun endTurn(data: DrillData, ctx: Context): DartResult? {
        val missed = !data.hit
        data.hit = false
        if (!missed) return null
        data.total[ctx.player] -= segment(bobTarget(ctx.round)).value
        if (data.total.all { it <= 0 }) return DartResult(finish = true)
        return if (data.total[ctx.player] <= 0) DartResult(note = "OUT") else null
    }

    override fun maxRounds(options: Options, players: Int) = 21
    override fun standing(data: DrillData, player: Int, options: Options) = data.total[player].toDouble()
    override fun isOut(data: DrillData, player: Int) = data.total[player] <= 0

    override fun view(data: DrillData, player: Int, ctx: Context) =
        PlayerView(data.total[player].toString(), out = data.total[player] <= 0)

    override fun hint(data: DrillData, ctx: Context) = "Hit ${segment(bobTarget(ctx.round)).name}"
    override fun highlight(data: DrillData, ctx: Context) = listOf(bobTarget(ctx.round))
    override fun aim(data: DrillData, ctx: Context) = bobTarget(ctx.round)
}
