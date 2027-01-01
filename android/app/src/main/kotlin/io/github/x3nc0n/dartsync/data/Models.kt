package io.github.x3nc0n.dartsync.data

import io.github.x3nc0n.dartsync.core.MatchConfig
import io.github.x3nc0n.dartsync.core.MatchState
import io.github.x3nc0n.dartsync.core.Options
import io.github.x3nc0n.dartsync.core.PlayerInfo
import io.github.x3nc0n.dartsync.core.teamCount
import io.github.x3nc0n.dartsync.core.teamForPlayer

data class GameRecord(val games: Int = 0, val wins: Int = 0)

data class ProfileStats(
    val games: Int = 0,
    /** Matches against at least one other player. */
    val contested: Int = 0,
    val wins: Int = 0,
    val darts: Int = 0,
    val x01Score: Int = 0,
    val x01Darts: Int = 0,
    val cricketMarks: Int = 0,
    val cricketTurns: Int = 0,
    val highTurn: Int = 0,
    val ton: Int = 0,
    val ton40: Int = 0,
    val ton80: Int = 0,
    val bestCheckout: Int = 0,
    val busts: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val hits: Map<Int, Int> = emptyMap(),
    val byGame: Map<String, GameRecord> = emptyMap(),
    val countUpGames: Int = 0,
    val countUpPoints: Int = 0,
) {
    val average: Double get() = if (x01Darts > 0) x01Score.toDouble() / x01Darts * 3 else 0.0
    val ppd: Double get() = if (x01Darts > 0) x01Score.toDouble() / x01Darts else 0.0

    /** Points per game in Count Up. */
    val ppg: Double get() = if (countUpGames > 0) countUpPoints.toDouble() / countUpGames else 0.0
    val mpr: Double get() = if (cricketTurns > 0) cricketMarks.toDouble() / cricketTurns else 0.0
    val winRate: Double get() = if (contested > 0) wins.toDouble() / contested else 0.0
}

data class Profile(
    val id: String,
    val name: String,
    val color: String,
    val avatar: String,
    val createdAt: Long,
    val stats: ProfileStats = ProfileStats(),
) {
    fun toPlayer() = PlayerInfo(id, name, color, avatar)
}

data class HistoryEntry(
    val id: String,
    val gameId: String,
    val at: Long,
    val seconds: Long,
    val options: Options,
    val players: List<PlayerInfo>,
    val winners: List<Int>,
    val results: List<String>,
    val teams: List<Int>? = null,
)

data class Settings(
    val sound: Boolean = true,
    val voice: Boolean = false,
    val volume: Double = 0.7,
    val fullscreen: Boolean = true,
    /** Bluetooth address of the last board, reconnected on launch. */
    val boardAddress: String? = null,
)

data class SavedMatch(val config: MatchConfig, val events: List<Int>)

/** A venue server this device is paired with. [venue] identifies the server's data. */
data class ServerLink(val url: String, val token: String, val board: String, val venue: String)

/** The options and lineup last used for a game. */
data class LastSetup(
    val options: Options,
    val players: List<PlayerInfo>,
    val teamMode: Boolean = false,
    val teamCount: Int = 2,
    val teamByPlayerId: Map<String, Int> = emptyMap(),
)

/** Fold one finished match into a profile's lifetime stats. */
fun addMatch(stats: ProfileStats, config: MatchConfig, match: MatchState, player: Int): ProfileStats {
    val t = match.tally[player]
    val winners = match.winners.orEmpty()
    val team = teamForPlayer(config, player)
    val contested = teamCount(config) > 1
    val won = contested && winners.size == 1 && winners[0] == team

    val record = stats.byGame[config.gameId] ?: GameRecord()
    val hits = stats.hits.toMutableMap()
    for ((id, n) in t.hits) hits[id] = (hits[id] ?: 0) + n

    var s = stats.copy(
        games = stats.games + 1,
        darts = stats.darts + t.darts,
        busts = stats.busts + t.busts,
        hits = hits,
        byGame = stats.byGame + (config.gameId to GameRecord(record.games + 1, record.wins + if (won) 1 else 0)),
    )
    if (contested) {
        val streak = if (won) stats.streak + 1 else 0
        s = s.copy(
            contested = s.contested + 1,
            wins = s.wins + if (won) 1 else 0,
            streak = streak,
            bestStreak = maxOf(s.bestStreak, streak),
        )
    }
    if (config.gameId == "x01") {
        val final = match.turns.lastOrNull()
        val finished = team in winners && match.game.standing(match.data, team, config.options) == 0.0
        s = s.copy(
            x01Score = s.x01Score + t.score,
            x01Darts = s.x01Darts + t.darts,
            highTurn = maxOf(s.highTurn, t.highTurn),
            ton = s.ton + t.ton,
            ton40 = s.ton40 + t.ton40,
            ton80 = s.ton80 + t.ton80,
            bestCheckout = if (finished && final?.player == player) maxOf(s.bestCheckout, final.score) else s.bestCheckout,
        )
    }
    if (config.gameId == "cricket") {
        s = s.copy(cricketMarks = s.cricketMarks + t.marks, cricketTurns = s.cricketTurns + t.turns)
    }
    if (config.gameId == "countup") {
        s = s.copy(countUpGames = s.countUpGames + 1, countUpPoints = s.countUpPoints + t.score)
    }
    return s
}
