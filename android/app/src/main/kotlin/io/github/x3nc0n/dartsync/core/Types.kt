package io.github.x3nc0n.dartsync.core

data class PlayerInfo(
    /** Profile id; guests and computer players have ids that are never saved. */
    val id: String,
    val name: String,
    val color: String,
    val avatar: String,
    /** Computer skill level 1-3; null for humans. */
    val bot: Int? = null,
)

/** Option values are Int or String. */
typealias Options = Map<String, Any>

fun Options.int(key: String): Int = (getValue(key) as Number).toInt()

fun Options.str(key: String): String = getValue(key).toString()

data class MatchConfig(
    val gameId: String,
    val options: Options,
    val players: List<PlayerInfo>,
    val seed: Long,
    val startedAt: Long,
    /** Team id for each player; null means individual play. */
    val teams: List<Int>? = null,
)

data class Choice(val value: Any, val label: String)

data class OptionSpec(val key: String, val label: String, val choices: List<Choice>, val default: Any)

fun numberChoices(vararg values: Int) = values.map { Choice(it, it.toString()) }

data class Context(
    val config: MatchConfig,
    /** Index of the player throwing. */
    val player: Int,
    /** 1-based round number. */
    val round: Int,
    /** 0-based dart number within the turn. */
    val dart: Int,
)

data class DartResult(
    /** Points this dart is worth in the game, for stats and turn totals. */
    val score: Int = 0,
    /** Cricket-style marks, for MPR. */
    val marks: Int = 0,
    /** Restores the game to the start of the turn and ends it. */
    val bust: Boolean = false,
    /** Player index that won the match with this dart. */
    val winner: Int? = null,
    /** Ends the match now, ranked by standing (allows draws). */
    val finish: Boolean = false,
    val endTurn: Boolean = false,
    /** Short message worth announcing. */
    val note: String? = null,
)

data class PlayerView(
    val main: String,
    val sub: String? = null,
    /** Per-target marks (0-3), for cricket-style scoreboards. */
    val marks: List<Int>? = null,
    val out: Boolean = false,
)

enum class Group { Classic, Party, Practice }

/** Mutable per-match game data; copies are taken so a bust can roll back a turn. */
interface GameData {
    fun copy(): GameData
}

abstract class Game<D : GameData>(
    val id: String,
    val name: String,
    val tagline: String,
    val rules: List<String>,
    val group: Group,
    val accent: Long,
    val min: Int = 1,
    val max: Int = 8,
    val options: List<OptionSpec> = emptyList(),
    /** Column headings for marks-based games. */
    val targets: List<Int>? = null,
) {
    abstract fun init(config: MatchConfig): D

    abstract fun dart(data: D, ctx: Context, seg: Segment): DartResult

    /** Runs once when a turn finishes without a bust or a win. */
    open fun endTurn(data: D, ctx: Context): DartResult? = null

    /** 0 means unlimited. */
    abstract fun maxRounds(options: Options, players: Int): Int

    /** Ranking value used when the round limit ends the match; highest wins. */
    abstract fun standing(data: D, player: Int, options: Options): Double

    abstract fun view(data: D, player: Int, ctx: Context): PlayerView

    /** Segments to highlight for the current thrower. */
    open fun highlight(data: D, ctx: Context): List<Int> = emptyList()

    /** Where a computer player should throw. */
    abstract fun aim(data: D, ctx: Context): Int

    open fun isOut(data: D, player: Int): Boolean = false

    /** One line of help for the current thrower, such as a checkout route. */
    open fun hint(data: D, ctx: Context): String? = null

    fun defaultOptions(): Options = options.associate { it.key to it.default }
}
