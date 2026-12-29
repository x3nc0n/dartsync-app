package io.github.x3nc0n.dartsync.core

@Suppress("UNCHECKED_CAST")
val GAMES: List<Game<GameData>> = listOf(
    X01, Cricket, CountUp, Gotcha, Killer, Shanghai, Baseball, HalveIt, RoundTheClock, Bobs27,
).map { it as Game<GameData> }

fun findGame(id: String): Game<GameData>? = GAMES.find { it.id == id }

fun getGame(id: String): Game<GameData> = requireNotNull(findGame(id)) { "Unknown game: $id" }
