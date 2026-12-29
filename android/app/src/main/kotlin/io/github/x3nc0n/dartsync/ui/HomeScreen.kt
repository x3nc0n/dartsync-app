package io.github.x3nc0n.dartsync.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.x3nc0n.dartsync.core.GAMES
import io.github.x3nc0n.dartsync.core.Game
import io.github.x3nc0n.dartsync.core.replay

@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val nav = LocalNav.current
    val resume = remember {
        app.store.current()?.let { saved ->
            val match = replay(saved.config, saved.events)
            val detail = if (match.winners != null) {
                "Finished · view result"
            } else {
                "Round ${match.round} · ${saved.config.players[match.player].name} to throw"
            }
            match.game.name to detail
        }
    }

    Column(Modifier.fillMaxSize()) {
        Adaptive { wide ->
            if (wide) {
                TopBar("DartSync", back = null) {
                    TextButton("👥 Players", { nav("players") })
                    TextButton("🏆 History", { nav("history") })
                    IconButton("⚙", "Settings", { nav("settings") })
                }
            } else {
                Column {
                    TopBar("DartSync", back = null) { IconButton("⚙", "Settings", { nav("settings") }) }
                    Row(Modifier.padding(12.dp, 8.dp, 12.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton("👥 Players", { nav("players") }, Modifier.weight(1f))
                        TextButton("🏆 History", { nav("history") }, Modifier.weight(1f))
                    }
                }
            }
        }
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (resume != null) {
                Surface(
                    onClick = { nav("play") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = Corner,
                    color = Raised,
                    border = BorderStroke(2.dp, Gold),
                ) {
                    Row(Modifier.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label("▶ Resume ${resume.first}", size = 18.sp, weight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Label(resume.second, color = Muted)
                    }
                }
            }
            Adaptive(Modifier.weight(1f).fillMaxWidth()) { wide ->
                if (wide) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (row in GAMES.chunked(5)) {
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (game in row) {
                                    GameCard(game, { nav("setup:${game.id}") }, Modifier.weight(1f).fillMaxHeight())
                                }
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        GridCells.Fixed(2),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(GAMES, key = { it.id }) { game ->
                            GameCard(game, { nav("setup:${game.id}") }, Modifier.height(210.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameCard(game: Game<*>, onClick: () -> Unit, modifier: Modifier) {
    Surface(onClick = onClick, modifier = modifier, shape = Corner, color = Color(game.accent), contentColor = Ink) {
        Column(
            Modifier
                .drawBehind {
                    // Board rings peeking from the corner.
                    val centre = Offset(size.width - 8.dp.toPx(), 8.dp.toPx())
                    for (i in 0 until 4) {
                        drawCircle(
                            Ink.copy(alpha = 0.13f),
                            (18 + i * 24).dp.toPx(),
                            centre,
                            style = Stroke(12.dp.toPx()),
                        )
                    }
                }
                .padding(12.dp),
        ) {
            GameIcon(game.id, Ink, Modifier.size(52.dp))
            Spacer(Modifier.weight(1f))
            Text(game.name, style = display(27.sp), maxLines = 2, lineHeight = 28.sp)
            Text(game.tagline, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Label(
                game.group.name,
                Modifier
                    .padding(top = 6.dp)
                    .border(1.5.dp, Ink, Corner)
                    .padding(horizontal = 8.dp, vertical = 1.dp),
                size = 11.sp,
                weight = FontWeight.Bold,
            )
        }
    }
}
