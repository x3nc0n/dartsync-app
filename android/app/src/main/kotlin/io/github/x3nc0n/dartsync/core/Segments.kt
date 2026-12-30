package io.github.x3nc0n.dartsync.core

/* A segment ID is its ring's base plus its number, so D16 is 216. */
private const val OUTER = 100
private const val DOUBLE = 200
private const val TRIPLE = 300
private const val INNER = 400

const val BULL = OUTER + 25
const val DBL_BULL = DOUBLE + 25
const val MISS = 900
const val BUTTON = 901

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

fun single(n: Int) = OUTER + n
fun innerSingle(n: Int) = if (n == 25) BULL else INNER + n
fun triple(n: Int) = if (n == 25) DBL_BULL else TRIPLE + n
fun double(n: Int) = DOUBLE + n

/** Every segment belonging to a number, used for board highlighting. */
fun allOf(n: Int): List<Int> =
    if (n == 25) listOf(BULL, DBL_BULL) else listOf(innerSingle(n), triple(n), single(n), double(n))

private val NONE = Segment(MISS, 0, 0, "MISS")

private val SEGMENTS: Map<Int, Segment> = (
    (1..20).flatMap { n ->
        listOf(
            Segment(innerSingle(n), n, 1, "$n"),
            Segment(single(n), n, 1, "$n"),
            Segment(double(n), n, 2, "D$n"),
            Segment(triple(n), n, 3, "T$n"),
        )
    } + Segment(BULL, 25, 1, "BULL") + Segment(DBL_BULL, 25, 2, "D-BULL") + NONE
    ).associateBy { it.id }

fun segment(id: Int): Segment = SEGMENTS[id] ?: NONE

/** Data saved before the current numbering used 0-84. Other values are returned unchanged. */
fun upgradeSegment(id: Int): Int = when (id) {
    in 0 until 80 -> {
        val num = id / 4 + 1
        when (id % 4) {
            0 -> innerSingle(num)
            1 -> triple(num)
            2 -> single(num)
            else -> double(num)
        }
    }
    80 -> BULL
    81 -> DBL_BULL
    82, 83 -> MISS
    84 -> BUTTON
    else -> id
}
