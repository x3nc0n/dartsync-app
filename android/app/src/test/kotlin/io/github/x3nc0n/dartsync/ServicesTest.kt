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
import io.github.x3nc0n.dartsync.data.LastSetup
import io.github.x3nc0n.dartsync.data.Reply
import io.github.x3nc0n.dartsync.data.SavedMatch
import io.github.x3nc0n.dartsync.data.ServerLink
import io.github.x3nc0n.dartsync.data.Store
import io.github.x3nc0n.dartsync.data.Sync
import io.github.x3nc0n.dartsync.data.SyncStatus
import org.json.JSONArray
import org.json.JSONObject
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

private val venue = ServerLink("http://venue:8080", "token", "Lane 1", "venue-1")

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
        assertTrue(store.record(c, replay(c, events), events))
        assertFalse(store.record(c, replay(c, events), events))
        assertEquals(1, store.history().size)
        val s = store.profiles()[0].stats
        assertEquals(listOf(1, 1, 6, 301, 121, 1), listOf(s.games, s.wins, s.x01Darts, s.x01Score, s.bestCheckout, s.ton80))
    }

    @Test
    fun recordsSharedTeamWinnersAndRemembersTeamAssignments() {
        val store = Store(Memory())
        val players = listOf("Ann", "Bo", "Cal").map { store.addProfile(it, "#fff", "🎯").toPlayer() }
        val c = config("x01", mapOf("start" to 40), 3).copy(players = players, teams = listOf(0, 1, 0))
        val events = listOf(double(20))
        val match = replay(c, events)

        assertEquals(listOf(0), match.winners)
        assertTrue(store.record(c, match, events))
        assertEquals(listOf(1, 0, 1), store.profiles().map { it.stats.wins })
        assertEquals(listOf(0, 1, 0), store.history().first().teams)
        val setup = LastSetup(c.options, players, true, 2, players.mapIndexed { i, p -> p.id to listOf(0, 1, 0)[i] }.toMap())
        store.saveSetup("x01", setup)
        assertEquals(setup, store.lastSetup("x01"))
        val copy = Store(Memory())
        copy.restore(store.backup())
        assertEquals(store.history(), copy.history())
    }

    @Test
    fun queuesChangesOnlyWhilePairedAndOffersExistingDataOnPairing() {
        val store = Store(Memory())
        val (c, events) = finished(store)
        store.record(c, replay(c, events), events)
        assertTrue(store.outbox().isEmpty())

        store.link(venue)
        assertEquals(listOf("player", "history"), store.outbox().map { it.getString("type") })
        assertTrue(store.outbox()[0].getBoolean("initial"))

        // Waiting changes survive re-pairing with the same venue, ahead of the initial offer.
        store.addProfile("Ben", "#000", "🦊")
        store.link(venue)
        assertEquals(6, store.outbox().size)
        assertFalse(store.outbox()[2].optBoolean("initial"))
        store.link(venue.copy(venue = "another"))
        assertEquals(3, store.outbox().size)
    }

    @Test
    fun sendsAFinishedMatchThenAdoptsTheVenuesData() {
        val requests = mutableListOf<Pair<String, JSONObject>>()
        var reply = Reply(500, "")
        val store = Store(Memory())
        val sync = Sync(store, background = { it() }, main = { it() }) { _, url, _, body ->
            requests += url to JSONObject(body)
            reply
        }
        store.link(venue)
        val (c, events) = finished(store)
        store.record(c, replay(c, events), events)
        assertEquals(SyncStatus.OFFLINE, sync.status)
        assertEquals(listOf("player", "match"), store.outbox().map { it.getString("type") })

        reply = Reply(401, "{}")
        sync.now()
        assertEquals(SyncStatus.UNAUTHORISED, sync.status)
        assertEquals(2, store.outbox().size)

        reply = Reply(200, """{"players":[],"history":[]}""")
        sync.now()
        val (url, body) = requests.last()
        assertEquals("http://venue:8080/api/v1/sync", url)
        val match = body.getJSONArray("ops").getJSONObject(1)
        assertEquals(events.size, match.getJSONArray("events").length())
        assertEquals("x01", match.getJSONObject("config").getString("gameId"))
        assertEquals(SyncStatus.OK, sync.status)
        assertEquals(1, sync.version)
        assertTrue(store.outbox().isEmpty())
        assertTrue(store.profiles().isEmpty())
    }

    @Test
    fun keepsLocalDataUntilEveryQueuedChangeIsSent() {
        val store = Store(Memory())
        store.link(venue)
        store.addProfile("Ann", "#fff", "🎯")
        store.addProfile("Ben", "#000", "🦊")
        assertFalse(store.applySync(1, JSONArray(), JSONArray()))
        assertEquals(2, store.profiles().size)
        assertEquals(1, store.outbox().size)
    }

    @Test
    fun pairsWithAnAddressTypedWithoutAScheme() {
        val store = Store(Memory())
        var paired: String? = null
        val sync = Sync(store, background = { it() }, main = { it() }) { _, url, token, _ ->
            when {
                url.endsWith("/pair") && token == null -> {
                    paired = url
                    Reply(200, """{"token":"t","board":"Lane 1","venue":"v"}""")
                }
                else -> Reply(200, """{"players":[],"history":[]}""")
            }
        }
        var error: String? = "not called"
        sync.pair(" venue:8080/ ", "123456", "Lane 1") { error = it }
        assertEquals(null, error)
        assertEquals("http://venue:8080/api/v1/pair", paired)
        assertEquals(ServerLink("http://venue:8080", "t", "Lane 1", "v"), store.server())

        val refused = Sync(Store(Memory()), background = { it() }, main = { it() }) { _, _, _, _ ->
            Reply(400, """{"error":"That code is wrong or has expired"}""")
        }
        refused.pair("venue", "000000", "x") { error = it }
        assertEquals("That code is wrong or has expired", error)
    }

    @Test
    fun resumesASavedMatch() {
        val store = Store(Memory())
        val saved = SavedMatch(config("cricket", players = 3).copy(teams = listOf(0, 1, 0)), listOf(triple(20), NEXT))
        store.saveCurrent(saved)
        assertEquals(saved, store.current())
    }

    @Test
    fun roundTripsABackupAndRejectsOtherFiles() {
        val store = Store(Memory())
        val (c, events) = finished(store)
        store.record(c, replay(c, events), events)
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
    fun convertsDataSavedWithTheOldSegmentNumbers() {
        val kv = Memory()
        val store = Store(kv)
        // Old 79 was D20; 216 is D16 under the current numbering.
        kv.set("profiles", """[{"id":"a","name":"Dad","stats":{"hits":{"79":2,"220":1,"216":4,"81":3}}}]""")
        assertEquals(mapOf(double(20) to 3, double(16) to 4, DBL_BULL to 3), store.profiles()[0].stats.hits)
        store.saveCurrent(SavedMatch(config("x01"), listOf(1, 82, NEXT, 84)))
        assertEquals(listOf(triple(1), MISS, NEXT, BUTTON), store.current()?.events)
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
