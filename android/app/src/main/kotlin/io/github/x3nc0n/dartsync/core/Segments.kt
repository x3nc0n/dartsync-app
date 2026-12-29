package io.github.x3nc0n.dartsync.core

/**
 * Segment IDs follow the Granboard layout: four per number (inner single, triple,
 * outer single, double), then bull, double bull, miss and the board button.
 */
const val BULL = 80
const val DBL_BULL = 81
const val MISS = 82
const val BUTTON = 84

/** Match event recorded when the player changes without the board button. */
const val NEXT = -1

data class Segment(
    val id: Int,
    /** 1-20, 25 for the bull, 0 for a miss. */
    val num: Int,
    /** 1 single, 2 double, 3 triple, 0 miss. */
    val mult: Int,
    val name: String,
) {
    val value: Int get() = num * mult
}

private val SEGMENTS: List<Segment> = List(83) { id ->
    when {
        id < 80 -> {
            val num = id / 4 + 1
            val mult = when (id % 4) { 1 -> 3; 3 -> 2; else -> 1 }
            val prefix = when (mult) { 3 -> "T"; 2 -> "D"; else -> "" }
            Segment(id, num, mult, "$prefix$num")
        }
        id == BULL -> Segment(id, 25, 1, "BULL")
        id == DBL_BULL -> Segment(id, 25, 2, "D-BULL")
        else -> Segment(MISS, 0, 0, "MISS")
    }
}

fun segment(id: Int): Segment = SEGMENTS.getOrNull(id) ?: SEGMENTS[MISS]

fun single(n: Int) = if (n == 25) BULL else (n - 1) * 4 + 2
fun innerSingle(n: Int) = if (n == 25) BULL else (n - 1) * 4
fun triple(n: Int) = if (n == 25) DBL_BULL else (n - 1) * 4 + 1
fun double(n: Int) = if (n == 25) DBL_BULL else (n - 1) * 4 + 3

/** Every segment belonging to a number, used for board highlighting. */
fun allOf(n: Int): List<Int> = if (n == 25) listOf(BULL, DBL_BULL) else List(4) { (n - 1) * 4 + it }
