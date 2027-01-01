package io.github.x3nc0n.dartsync.data

import io.github.x3nc0n.dartsync.core.MatchConfig
import io.github.x3nc0n.dartsync.core.Options
import io.github.x3nc0n.dartsync.core.PlayerInfo
import io.github.x3nc0n.dartsync.core.teamCount
import io.github.x3nc0n.dartsync.core.teamLayout
import io.github.x3nc0n.dartsync.core.upgradeSegment
import org.json.JSONArray
import org.json.JSONObject

/* The layout matches the web app, so backups move between the two. */

private fun <T> JSONArray.map(transform: (JSONArray, Int) -> T): List<T> = List(length()) { transform(this, it) }

fun JSONArray.objects(): List<JSONObject> = map { a, i -> a.getJSONObject(i) }

private fun JSONArray.ints(): List<Int> = map { a, i -> a.getInt(i) }

private fun JSONObject.keyList(): List<String> = keys().asSequence().toList()

private fun Options.toJson() = JSONObject().also { o -> forEach { (k, v) -> o.put(k, v) } }

private fun JSONObject.toOptions(): Options = keyList().associateWith { key ->
    when (val v = get(key)) {
        is Number -> v.toInt()
        else -> v.toString()
    }
}

fun PlayerInfo.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("color", color)
    .put("avatar", avatar)
    .apply { bot?.let { put("bot", it) } }

fun playerFromJson(o: JSONObject) = PlayerInfo(
    id = o.getString("id"),
    name = o.getString("name"),
    color = o.optString("color", "#8d99ae"),
    avatar = o.optString("avatar", "🎯"),
    bot = if (o.has("bot")) o.getInt("bot") else null,
)

private fun ProfileStats.toJson(): JSONObject = JSONObject()
    .put("games", games)
    .put("contested", contested)
    .put("wins", wins)
    .put("darts", darts)
    .put("x01Score", x01Score)
    .put("x01Darts", x01Darts)
    .put("cricketMarks", cricketMarks)
    .put("cricketTurns", cricketTurns)
    .put("highTurn", highTurn)
    .put("ton", ton)
    .put("ton40", ton40)
    .put("ton80", ton80)
    .put("bestCheckout", bestCheckout)
    .put("busts", busts)
    .put("streak", streak)
    .put("bestStreak", bestStreak)
    .put("hits", JSONObject().also { o -> hits.forEach { (id, n) -> o.put(id.toString(), n) } })
    .put(
        "byGame",
        JSONObject().also { o -> byGame.forEach { (g, r) -> o.put(g, JSONObject().put("games", r.games).put("wins", r.wins)) } },
    )
    .put("countUpGames", countUpGames)
    .put("countUpPoints", countUpPoints)

private fun statsFromJson(o: JSONObject): ProfileStats {
    val hits = o.optJSONObject("hits")
    val byGame = o.optJSONObject("byGame")
    return ProfileStats(
        games = o.optInt("games"),
        contested = o.optInt("contested"),
        wins = o.optInt("wins"),
        darts = o.optInt("darts"),
        x01Score = o.optInt("x01Score"),
        x01Darts = o.optInt("x01Darts"),
        cricketMarks = o.optInt("cricketMarks"),
        cricketTurns = o.optInt("cricketTurns"),
        highTurn = o.optInt("highTurn"),
        ton = o.optInt("ton"),
        ton40 = o.optInt("ton40"),
        ton80 = o.optInt("ton80"),
        bestCheckout = o.optInt("bestCheckout"),
        busts = o.optInt("busts"),
        streak = o.optInt("streak"),
        bestStreak = o.optInt("bestStreak"),
        // Old and new numbers for one segment can both be present after a sync, so add them up.
        hits = hits?.keyList()?.groupingBy { upgradeSegment(it.toInt()) }
            ?.fold(0) { sum, key -> sum + hits.getInt(key) }.orEmpty(),
        byGame = byGame?.keyList()?.associateWith { key ->
            val r = byGame.getJSONObject(key)
            GameRecord(r.optInt("games"), r.optInt("wins"))
        }.orEmpty(),
        countUpGames = o.optInt("countUpGames"),
        countUpPoints = o.optInt("countUpPoints"),
    )
}

fun ServerLink.toJson(): JSONObject = JSONObject()
    .put("url", url)
    .put("token", token)
    .put("board", board)
    .put("venue", venue)

fun serverLinkFromJson(o: JSONObject) =
    ServerLink(o.getString("url"), o.getString("token"), o.getString("board"), o.getString("venue"))

fun Profile.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("color", color)
    .put("avatar", avatar)
    .put("createdAt", createdAt)
    .put("stats", stats.toJson())

fun profileFromJson(o: JSONObject) = Profile(
    id = o.getString("id"),
    name = o.getString("name"),
    color = o.optString("color", "#8d99ae"),
    avatar = o.optString("avatar", "🎯"),
    createdAt = o.optLong("createdAt"),
    stats = statsFromJson(o.getJSONObject("stats")),
)

fun HistoryEntry.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("gameId", gameId)
    .put("at", at)
    .put("seconds", seconds)
    .put("options", options.toJson())
    .put("players", JSONArray(players.map { it.toJson() }))
    .put("winners", JSONArray(winners))
    .put("results", JSONArray(results))
    .apply { teams?.let { put("teams", JSONArray(it)) } }

fun historyFromJson(o: JSONObject): HistoryEntry {
    val players = o.getJSONArray("players").objects().map(::playerFromJson)
    val teams = o.optJSONArray("teams")?.ints()
    val config = MatchConfig("x01", emptyMap(), players, 0, 0, teams)
    teamLayout(config)
    val winners = o.getJSONArray("winners").ints()
    require(winners.all { it in 0 until teamCount(config) })
    return HistoryEntry(
        id = o.getString("id"),
        gameId = o.getString("gameId"),
        at = o.optLong("at"),
        seconds = o.optLong("seconds"),
        options = o.optJSONObject("options")?.toOptions().orEmpty(),
        players = players,
        winners = winners,
        results = o.optJSONArray("results")?.map { a, i -> a.getString(i) }.orEmpty(),
        teams = teams,
    )
}

fun Settings.toJson(): JSONObject = JSONObject()
    .put("sound", sound)
    .put("voice", voice)
    .put("volume", volume)
    .put("fullscreen", fullscreen)
    .apply { boardAddress?.let { put("boardAddress", it) } }

fun settingsFromJson(o: JSONObject) = Settings(
    sound = o.optBoolean("sound", true),
    voice = o.optBoolean("voice", false),
    volume = o.optDouble("volume", 0.7),
    fullscreen = o.optBoolean("fullscreen", true),
    boardAddress = o.optString("boardAddress").ifEmpty { null },
)

fun SavedMatch.toJson(): JSONObject = JSONObject()
    .put(
        "config",
        JSONObject()
            .put("gameId", config.gameId)
            .put("options", config.options.toJson())
            .put("players", JSONArray(config.players.map { it.toJson() }))
            .put("seed", config.seed)
            .put("startedAt", config.startedAt),
    )
    .apply { config.teams?.let { getJSONObject("config").put("teams", JSONArray(it)) } }
    .put("events", JSONArray(events))

fun savedMatchFromJson(o: JSONObject): SavedMatch {
    val c = o.getJSONObject("config")
    val config = MatchConfig(
        gameId = c.getString("gameId"),
        options = c.getJSONObject("options").toOptions(),
        players = c.getJSONArray("players").objects().map(::playerFromJson),
        seed = c.getLong("seed"),
        startedAt = c.getLong("startedAt"),
        teams = c.optJSONArray("teams")?.ints(),
    )
    require(config.players.isNotEmpty())
    teamLayout(config)
    return SavedMatch(config, o.getJSONArray("events").ints().map(::upgradeSegment))
}

fun LastSetup.toJson(): JSONObject = JSONObject()
    .put("options", options.toJson())
    .put("players", JSONArray(players.map { it.toJson() }))
    .put("teamMode", teamMode)
    .put("teamCount", teamCount)
    .put("teamByPlayerId", JSONObject().also { o -> teamByPlayerId.forEach { (id, team) -> o.put(id, team) } })

fun lastSetupFromJson(o: JSONObject) = LastSetup(
    options = o.getJSONObject("options").toOptions(),
    players = o.getJSONArray("players").objects().map(::playerFromJson),
    teamMode = o.optBoolean("teamMode", false),
    teamCount = o.optInt("teamCount", 2).coerceAtLeast(2),
    teamByPlayerId = o.optJSONObject("teamByPlayerId")?.let { teams ->
        teams.keyList().associateWith { teams.getInt(it) }
    }.orEmpty(),
)
