package io.github.x3nc0n.dartsync.ble

import io.github.x3nc0n.dartsync.core.BULL
import io.github.x3nc0n.dartsync.core.BUTTON
import io.github.x3nc0n.dartsync.core.DBL_BULL
import io.github.x3nc0n.dartsync.core.MISS
import io.github.x3nc0n.dartsync.core.double
import io.github.x3nc0n.dartsync.core.innerSingle
import io.github.x3nc0n.dartsync.core.single
import io.github.x3nc0n.dartsync.core.triple

/*
 * Granboard notification codes.
 * This project is not affiliated with the Granboard maker.
 */

const val GRANBOARD_SERVICE = "442f1570-8a00-9a28-cbe1-e1d4212d53eb"

/**
 * The board's notification codes for numbers 1 to 20, each as
 * outer single, double, triple and inner single. Every notification ends in "@".
 */
private val NUMBER_CODES = listOf(
    "2.5 2.6 2.4 2.3", "9.2 8.2 9.0 9.1", "7.2 8.4 7.0 7.1", "0.5 0.6 0.3 0.1", "5.4 4.6 5.2 5.1",
    "1.3 4.4 1.1 1.0", "11.4 8.6 11.2 11.1", "6.5 6.6 6.4 6.2", "9.5 9.6 9.4 9.3", "2.2 4.3 2.1 2.0",
    "7.5 7.6 7.4 7.3", "5.5 5.6 5.3 5.0", "0.4 4.5 0.2 0.0", "10.5 10.6 10.4 10.3", "3.2 4.2 3.1 3.0",
    "11.5 11.6 11.3 11.0", "10.2 8.3 10.0 10.1", "1.5 1.6 1.4 1.2", "6.3 8.5 6.0 6.1", "3.5 3.6 3.4 3.3",
)
private val RINGS = listOf(::single, ::double, ::triple, ::innerSingle)

private val BY_CODE: Map<String, Int> = NUMBER_CODES
    .flatMapIndexed { i, codes -> codes.split(" ").mapIndexed { ring, code -> "$code@" to RINGS[ring](i + 1) } }
    .toMap() + mapOf("8.0@" to BULL, "4.0@" to DBL_BULL, "BTN@" to BUTTON)

/** Unrecognised notifications are treated as a miss, as the board reports them for the outer ring. */
fun decodeHit(bytes: ByteArray): Int = BY_CODE[bytes.toString(Charsets.US_ASCII)] ?: MISS
