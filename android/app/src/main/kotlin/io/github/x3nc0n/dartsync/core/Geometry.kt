package io.github.x3nc0n.dartsync.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Numbers clockwise from the top of the board. */
val ORDER = listOf(20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5)

/** Ring radii as fractions of the scoring radius. */
data class Rings(
    val dblBull: Double,
    val bull: Double,
    val tripleIn: Double,
    val tripleOut: Double,
    val doubleIn: Double,
    val doubleOut: Double,
)

/** Real soft-tip proportions, used by the computer player. */
val REAL = Rings(0.037, 0.094, 0.582, 0.629, 0.953, 1.0)

/** Widened rings so every segment is a usable touch target on a small screen. */
val TOUCH = Rings(0.085, 0.19, 0.52, 0.67, 0.85, 1.0)

/** Angle in radians, clockwise from 12 o'clock, of the middle of a number's wedge. */
private fun angleOf(num: Int) = ORDER.indexOf(num) * PI / 10

/** The segment at (x, y), with y pointing down and the double ring at radius 1. */
fun segmentAt(x: Double, y: Double, r: Rings = REAL): Int {
    val radius = hypot(x, y)
    if (radius <= r.dblBull) return DBL_BULL
    if (radius <= r.bull) return BULL
    if (radius > r.doubleOut) return MISS
    val turn = (atan2(x, -y) / (PI * 2) + 1 + 1.0 / 40) % 1
    val num = ORDER[floor(turn * 20).toInt() % 20]
    return when {
        radius >= r.doubleIn -> double(num)
        radius > r.tripleOut -> single(num)
        radius >= r.tripleIn -> triple(num)
        else -> innerSingle(num)
    }
}

/** Centre point of a segment, the place a player would aim for. */
fun centreOf(id: Int, r: Rings = REAL): Pair<Double, Double> {
    val seg = segment(id)
    if (seg.num == 25 || seg.mult == 0) return 0.0 to 0.0
    val radius = when {
        seg.mult == 3 -> (r.tripleIn + r.tripleOut) / 2
        seg.mult == 2 -> (r.doubleIn + r.doubleOut) / 2
        id == innerSingle(seg.num) -> (r.bull + r.tripleIn) / 2
        else -> (r.tripleOut + r.doubleIn) / 2
    }
    val a = angleOf(seg.num)
    return sin(a) * radius to -cos(a) * radius
}

private val BOT_SPREAD = doubleArrayOf(0.2, 0.1, 0.045)

/** Simulate a computer throw with a normally distributed scatter around the aim point. */
fun botThrow(aim: Int, level: Int, random: () -> Double = { Random.nextDouble() }): Int {
    val (x, y) = centreOf(aim)
    val sigma = BOT_SPREAD[level.coerceIn(1, BOT_SPREAD.size) - 1]
    val magnitude = sigma * sqrt(-2 * ln(1 - random()))
    val theta = 2 * PI * random()
    return segmentAt(x + magnitude * cos(theta), y + magnitude * sin(theta))
}
