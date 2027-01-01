package io.github.x3nc0n.dartsync.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.x3nc0n.dartsync.core.findGame
import io.github.x3nc0n.dartsync.core.teamIndex
import io.github.x3nc0n.dartsync.data.HistoryEntry
import io.github.x3nc0n.dartsync.data.Profile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Ranking(val label: String) { Wins("Wins"), Rate("Win rate"), Average("01 avg"), Mpr("MPR") }

private fun Ranking.value(p: Profile): Double = when (this) {
    Ranking.Wins -> p.stats.wins.toDouble()
    Ranking.Rate -> p.stats.winRate
    Ranking.Average -> p.stats.average
    Ranking.Mpr -> p.stats.mpr
}

private fun Ranking.show(p: Profile): String = when (this) {
    Ranking.Wins -> "${p.stats.wins}"
    Ranking.Rate -> percent(p.stats.winRate)
    Ranking.Average -> decimals(p.stats.average, 1)
    Ranking.Mpr -> decimals(p.stats.mpr, 2)
}

private fun Ranking.has(p: Profile): Boolean = when (this) {
    Ranking.Wins, Ranking.Rate -> p.stats.contested > 0
    Ranking.Average -> p.stats.x01Darts > 0
    Ranking.Mpr -> p.stats.cricketTurns > 0
}

private fun describe(h: HistoryEntry): String {
    if (h.players.size == 1) return "${h.players[0].name} · ${h.results.firstOrNull().orEmpty()}"
    if (h.teams != null) {
        val winners = h.winners.map { team ->
            "Team ${team + 1} (${h.players.indices.filter { teamIndex(h.teams, h.players.size, it) == team }.joinToString(", ") { h.players[it].name }})"
        }
        return if (winners.size != 1) "Draw between ${winners.joinToString(" and ")}" else "${winners[0]} wins"
    }
    val winners = h.winners.mapNotNull { h.players.getOrNull(it) }
    if (winners.size != 1) return "Draw between ${winners.joinToString(" and ") { it.name }}"
    val winner = winners[0]
    return "${winner.name} beat ${h.players.filter { it !== winner }.joinToString(", ") { it.name }}"
}

@Composable
fun HistoryScreen() {
    val app = LocalApp.current
    val nav = LocalNav.current
    var ranking by rememberSaveable { mutableStateOf(Ranking.Wins) }
    val profiles = remember(app.sync.version) { app.store.profiles() }
    val history = remember(app.sync.version) { app.store.history().take(40) }
    val format = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
    val ranked = profiles.filter(ranking::has).sortedByDescending(ranking::value)

    val leaderboard: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading("Leaderboard")
            Segmented(ranking, Ranking.entries.map { it to it.label }, { ranking = it })
            if (ranked.isEmpty()) Label("Finish a game with saved players to start the leaderboard.", color = Muted)
            ranked.forEachIndexed { i, p ->
                DButton({ nav("players:${p.id}") }, Modifier.fillMaxWidth(), minHeight = 56.dp) {
                    Label("${i + 1}", Modifier.width(24.dp), color = Muted, weight = FontWeight.Bold, align = TextAlign.Center)
                    Avatar(p.avatar, p.color, 30.dp)
                    Label(p.name, Modifier.weight(1f), lines = 1)
                    Text(ranking.show(p), style = display(26.sp))
                }
            }
        }
    }

    val recent: @Composable (Modifier) -> Unit = { modifier ->
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { Heading("Recent games") }
            if (history.isEmpty()) item { Label("Finished games appear here.", color = Muted) }
            items(history, key = { it.id }) { h ->
                Row(
                    Modifier.fillMaxWidth().clip(Corner).background(SurfaceColor).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(findGame(h.gameId)?.name ?: h.gameId, weight = FontWeight.Bold, lines = 1)
                    Label(describe(h), Modifier.weight(1f), weight = FontWeight.Normal)
                    Label(format.format(Date(h.at)), size = 13.sp, color = Muted, lines = 1)
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("History")
        Adaptive(Modifier.fillMaxSize()) { wide ->
            if (wide) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    leaderboard(Modifier.weight(1f).verticalScroll(rememberScrollState()))
                    recent(Modifier.weight(1.3f))
                }
            } else {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    leaderboard(Modifier.weight(1f).verticalScroll(rememberScrollState()))
                    recent(Modifier.weight(1f))
                }
            }
        }
    }
}
