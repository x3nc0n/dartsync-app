package io.github.x3nc0n.dartsync.ble

import io.github.x3nc0n.dartsync.core.BUTTON
import io.github.x3nc0n.dartsync.core.MISS

/*
 * Granboard notification codes, taken from the protocol mapping in
 * https://github.com/bastiennoel93/granboard-app (MIT).
 * This project is not affiliated with the Granboard maker.
 */

const val GRANBOARD_SERVICE = "442f1570-8a00-9a28-cbe1-e1d4212d53eb"

/** ASCII notification sent for each segment (without the trailing "@"), indexed by segment id. */
private val CODES = (
    "2.3 2.4 2.5 2.6 9.1 9.0 9.2 8.2 7.1 7.0 7.2 8.4 0.1 0.3 0.5 0.6 5.1 5.2 5.4 4.6 " +
        "1.0 1.1 1.3 4.4 11.1 11.2 11.4 8.6 6.2 6.4 6.5 6.6 9.3 9.4 9.5 9.6 2.0 2.1 2.2 4.3 " +
        "7.3 7.4 7.5 7.6 5.0 5.3 5.5 5.6 0.0 0.2 0.4 4.5 10.3 10.4 10.5 10.6 3.0 3.1 3.2 4.2 " +
        "11.0 11.3 11.5 11.6 10.1 10.0 10.2 8.3 1.2 1.4 1.5 1.6 6.1 6.0 6.3 8.5 3.3 3.4 3.5 3.6 " +
        "8.0 4.0"
    ).split(" ")

private val BY_CODE: Map<String, Int> =
    CODES.withIndex().associate { (id, code) -> "$code@" to id } + ("BTN@" to BUTTON)

/** Unrecognised notifications are treated as a miss, as the board reports them for the outer ring. */
fun decodeHit(bytes: ByteArray): Int = BY_CODE[bytes.toString(Charsets.US_ASCII)] ?: MISS
