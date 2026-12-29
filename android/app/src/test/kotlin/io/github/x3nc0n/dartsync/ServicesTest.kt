package io.github.x3nc0n.dartsync

import io.github.x3nc0n.dartsync.ble.decodeHit
import io.github.x3nc0n.dartsync.core.BUTTON
import io.github.x3nc0n.dartsync.core.DBL_BULL
import io.github.x3nc0n.dartsync.core.MISS
import io.github.x3nc0n.dartsync.core.MatchConfig
import io.github.x3nc0n.dartsync.core.NEXT
import io.github.x3nc0n.dartsync.core.double
import io.github.x3nc0n.dartsync.core.replay
import io.github.x3nc0n.dartsync.core.triple
import io.github.x3nc0n.dartsync.data.BackupException
import io.github.x3nc0n.dartsync.data.KeyValue
import io.github.x3nc0n.dartsync.data.SavedMatch
import io.github.x3nc0n.dartsync.data.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private class Memory(private val limit: Int = Int.MAX_VALUE) : KeyValue {
    val data = mutableMapOf<String, String>()

    override fun get(key: String) = data[key]

    override fun set(key: String, value: String): Boolean {
        if (value.length > limit) return false
        data[key] = value
        return true
    }

    override fun remove(key: String) {
        data.remove(key)
    }
}

/** A 301 game Ann wins with a 121 checkout. */
private fun finished(store: Store): Pair<MatchConfig, List<Int>> {
    val ann = store.addProfile("Ann", "#fff", "🎯")
    val base = config("x01", mapOf("start" to 301))
    val c = base.copy(players = listOf(ann.toPlayer(), base.players[1]))
    val t20 = triple(20)
    return c to listOf(t20, t20, t20, NEXT, MISS, NEXT, t20, triple(19), double(2))
}

class ServicesTest {
    @Test
    fun recordsLifetimeStatsAndHistoryOnce() {
        val store = Store(Memory())
        val (c, events) = finished(store)
        assertTrue(store.record(c, replay(c, events)))
        assertFalse(store.record(c, replay(c, events)))
        assertEquals(1, store.history().size)
        val s = store.profiles()[0].stats
        assertEquals(listOf(1, 1, 6, 301, 121, 1), listOf(s.games, s.wins, s.x01Darts, s.x01Score, s.bestCheckout, s.ton80))
    }

    @Test
    fun resumesASavedMatch() {
        val store = Store(Memory())
        val saved = SavedMatch(config("cricket"), listOf(triple(20), NEXT))
        store.saveCurrent(saved)
        assertEquals(saved, store.current())
    }

    @Test
    fun roundTripsABackupAndRejectsOtherFiles() {
        val store = Store(Memory())
        val (c, events) = finished(store)
        store.record(c, replay(c, events))
        val copy = Store(Memory())
        copy.restore(store.backup())
        assertEquals(store.profiles(), copy.profiles())
        assertEquals(store.history(), copy.history())
        assertThrows(BackupException::class.java) { copy.restore("""{"app":"other"}""") }
        assertThrows(BackupException::class.java) { copy.restore("not json") }
        assertEquals(1, copy.profiles().size)
    }

    @Test
    fun reportsAFullDeviceInsteadOfThrowing() {
        val store = Store(Memory(10))
        assertFalse(store.saveCurrent(SavedMatch(config("x01"), emptyList())))
    }

    @Test
    fun decodesBoardNotifications() {
        fun decode(text: String) = decodeHit(text.encodeToByteArray())
        assertEquals(triple(1), decode("2.4@"))
        assertEquals(triple(20), decode("3.4@"))
        assertEquals(DBL_BULL, decode("4.0@"))
        assertEquals(BUTTON, decode("BTN@"))
        assertEquals(MISS, decode("??"))
    }
}
