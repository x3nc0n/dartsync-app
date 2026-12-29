package io.github.x3nc0n.dartsync.data

import io.github.x3nc0n.dartsync.core.MatchConfig
import io.github.x3nc0n.dartsync.core.MatchState
import io.github.x3nc0n.dartsync.core.Options
import io.github.x3nc0n.dartsync.core.PlayerInfo
import io.github.x3nc0n.dartsync.core.findGame
import io.github.x3nc0n.dartsync.core.replay
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID
import kotlin.random.Random

const val HISTORY_LIMIT = 300

interface KeyValue {
    fun get(key: String): String?

    /** Returns false when the device refuses the write, for example when storage is full. */
    fun set(key: String, value: String): Boolean

    fun remove(key: String)
}

class BackupException(message: String) : Exception(message)

class Store(private val kv: KeyValue, private val now: () -> Long = System::currentTimeMillis) {
    private fun <T> read(key: String, fallback: T, parse: (String) -> T): T = try {
        kv.get(key)?.let(parse) ?: fallback
    } catch (_: JSONException) {
        fallback
    } catch (_: IllegalArgumentException) {
        fallback
    }

    fun profiles(): List<Profile> =
        read("profiles", emptyList()) { JSONArray(it).objects().map(::profileFromJson) }

    fun saveProfiles(profiles: List<Profile>): Boolean =
        kv.set("profiles", JSONArray(profiles.map { it.toJson() }).toString())

    fun history(): List<HistoryEntry> =
        read("history", emptyList()) { JSONArray(it).objects().map(::historyFromJson) }

    private fun saveHistory(history: List<HistoryEntry>): Boolean =
        kv.set("history", JSONArray(history.take(HISTORY_LIMIT).map { it.toJson() }).toString())

    fun settings(): Settings = read("settings", Settings()) { settingsFromJson(JSONObject(it)) }

    fun saveSettings(settings: Settings): Boolean = kv.set("settings", settings.toJson().toString())

    fun current(): SavedMatch? = read("current", null) { text ->
        savedMatchFromJson(JSONObject(text)).takeIf { findGame(it.config.gameId) != null }
    }

    fun saveCurrent(match: SavedMatch): Boolean = kv.set("current", match.toJson().toString())

    fun clearCurrent() = kv.remove("current")

    fun startMatch(gameId: String, options: Options, players: List<PlayerInfo>): SavedMatch {
        // A finished match still on screen must not be lost when starting another.
        current()?.let { record(it.config, replay(it.config, it.events)) }
        val config = MatchConfig(gameId, options, players, Random.nextLong(0, 1L shl 32), now())
        return SavedMatch(config, emptyList()).also(::saveCurrent)
    }

    fun lastSetup(gameId: String): LastSetup? =
        read("setup.$gameId", null) { lastSetupFromJson(JSONObject(it)) }

    fun saveSetup(gameId: String, setup: LastSetup) = kv.set("setup.$gameId", setup.toJson().toString())

    fun addProfile(name: String, color: String, avatar: String): Profile {
        val profile = Profile(UUID.randomUUID().toString(), name, color, avatar, now())
        saveProfiles(profiles() + profile)
        return profile
    }

    fun updateProfile(id: String, change: (Profile) -> Profile) {
        saveProfiles(profiles().map { if (it.id == id) change(it) else it })
    }

    fun deleteProfile(id: String) {
        saveProfiles(profiles().filter { it.id != id })
    }

    /** Update lifetime stats and history. Recording the same match twice has no effect. */
    fun record(config: MatchConfig, match: MatchState): Boolean {
        val winners = match.winners ?: return false
        val id = "${config.startedAt}-${config.seed}"
        val history = history()
        if (history.any { it.id == id }) return false

        saveProfiles(
            profiles().map { profile ->
                val i = config.players.indexOfFirst { it.id == profile.id }
                if (i < 0) profile else profile.copy(stats = addMatch(profile.stats, config, match, i))
            },
        )

        val entry = HistoryEntry(
            id = id,
            gameId = config.gameId,
            at = config.startedAt,
            seconds = (now() - config.startedAt + 500) / 1000,
            options = config.options,
            players = config.players,
            winners = winners,
            results = config.players.indices.map { match.view(config, it).main },
        )
        return saveHistory(listOf(entry) + history)
    }

    fun backup(): String = JSONObject()
        .put("app", "dartsync")
        .put("version", 1)
        .put("profiles", JSONArray(profiles().map { it.toJson() }))
        .put("history", JSONArray(history().map { it.toJson() }))
        .toString()

    /** Replace profiles and history with the contents of a backup file. */
    fun restore(text: String) {
        val data = try {
            JSONObject(text)
        } catch (_: JSONException) {
            throw BackupException("Not a DartSync backup file")
        }
        val rawProfiles = data.optJSONArray("profiles")
        val rawHistory = data.optJSONArray("history")
        if (data.optString("app") != "dartsync" || data.optInt("version") != 1 || rawProfiles == null || rawHistory == null) {
            throw BackupException("Not a DartSync backup file")
        }
        val profiles = parse("Backup has damaged player data") { rawProfiles.objects().map(::profileFromJson) }
        val history = parse("Backup has damaged history") { rawHistory.objects().map(::historyFromJson) }
        if (!saveProfiles(profiles) || !saveHistory(history)) {
            throw BackupException("Not enough storage to restore this backup")
        }
    }

    private fun <T> parse(error: String, block: () -> T): T = try {
        block()
    } catch (_: JSONException) {
        throw BackupException(error)
    } catch (_: IllegalArgumentException) {
        throw BackupException(error)
    }

    fun resetStats() {
        kv.remove("history")
        saveProfiles(profiles().map { it.copy(stats = ProfileStats()) })
    }

    /** Approximate bytes used by the app's data. */
    fun usage(): Int = listOf("profiles", "history", "settings", "current")
        .sumOf { kv.get(it)?.toByteArray()?.size ?: 0 }
}
