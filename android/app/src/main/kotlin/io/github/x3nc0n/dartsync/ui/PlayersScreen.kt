package io.github.x3nc0n.dartsync.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.x3nc0n.dartsync.core.GAMES
import io.github.x3nc0n.dartsync.core.segment
import io.github.x3nc0n.dartsync.data.Profile
import java.util.Locale
import kotlin.math.roundToInt

fun percent(v: Double) = "${(v * 100).roundToInt()}%"

fun decimals(v: Double, places: Int) = "%.${places}f".format(Locale.ROOT, v)

@Composable
fun PlayersScreen() {
    val app = LocalApp.current
    val nav = LocalNav.current
    var profiles by remember(app.sync.version) { mutableStateOf(app.store.profiles()) }
    var name by rememberSaveable { mutableStateOf("") }
    val dismissKeyboard = LocalDismissKeyboard.current

    fun create() {
        if (name.isBlank()) return
        app.store.addProfile(name.trim(), pick(COLORS, profiles.size), pick(AVATARS, profiles.size))
        name = ""
        dismissKeyboard()
        profiles = app.store.profiles()
    }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar("Players")
        LazyColumn(
            Modifier.widthIn(max = 832.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NameField(name, { name = it }, ::create, Modifier.weight(1f))
                    TextButton("Add player", ::create, kind = ButtonKind.Primary, enabled = name.isNotBlank())
                }
            }
            if (profiles.isEmpty()) {
                item { Label("No saved players yet. Add one and every game they play builds their stats and dart heatmap.", color = Muted) }
            }
            items(profiles, key = { it.id }) { p ->
                val s = p.stats
                DButton({ nav("players:${p.id}") }, Modifier.fillMaxWidth(), minHeight = 64.dp) {
                    Avatar(p.avatar, p.color)
                    Column(Modifier.weight(1f).padding(start = 6.dp)) {
                        Label(p.name, size = 17.sp, weight = FontWeight.Bold, lines = 1)
                        val wins = if (s.contested > 0) "${percent(s.winRate)} wins" else "no matches yet"
                        Label("${s.games} games · $wins", size = 13.sp, color = Muted, weight = FontWeight.Normal, lines = 1)
                    }
                    Figure(if (s.x01Darts > 0) decimals(s.average, 1) else "–", "01 avg")
                    Figure(if (s.cricketTurns > 0) decimals(s.mpr, 2) else "–", "MPR")
                    Text("›", fontSize = 20.sp)
                }
            }
        }
    }
}

@Composable
private fun Figure(value: String, label: String) {
    Column(Modifier.width(72.dp), horizontalAlignment = Alignment.End) {
        Text(value, style = display(28.sp), maxLines = 1)
        Label(label, size = 11.sp, color = Muted, lines = 1)
    }
}

private fun favourite(p: Profile) =
    p.stats.hits.maxByOrNull { it.value }?.let { segment(it.key).name } ?: "–"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(id: String) {
    val app = LocalApp.current
    val nav = LocalNav.current
    var profile by remember(id, app.sync.version) { mutableStateOf(app.store.profiles().find { it.id == id }) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val p = profile
    if (p == null) {
        LaunchedEffect(Unit) { nav("players") }
        return
    }
    val s = p.stats
    var name by remember(id) { mutableStateOf(p.name) }

    fun update(change: (Profile) -> Profile) {
        app.store.updateProfile(id, change)
        profile = app.store.profiles().find { it.id == id }
    }

    val figures = listOf(
        "Games" to "${s.games}",
        "Wins" to "${s.wins} (${percent(s.winRate)})",
        "Best streak" to "${s.bestStreak}",
        "01 average (PPR)" to if (s.x01Darts > 0) decimals(s.average, 1) else "–",
        "01 per dart (PPD)" to if (s.x01Darts > 0) decimals(s.ppd, 2) else "–",
        "Count Up (PPG)" to if (s.countUpGames > 0) decimals(s.ppg, 1) else "–",
        "Best 01 turn" to if (s.highTurn > 0) "${s.highTurn}" else "–",
        "Best checkout" to if (s.bestCheckout > 0) "${s.bestCheckout}" else "–",
        "100+ / 140+ / 180" to "${s.ton} / ${s.ton40} / ${s.ton80}",
        "Cricket MPR" to if (s.cricketTurns > 0) decimals(s.mpr, 2) else "–",
        "Darts thrown" to "${s.darts}",
        "Favourite" to favourite(p),
    )

    val heatmap: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Dartboard(Modifier.weight(1f, fill = false).aspectRatio(1f), heat = s.hits)
            Label(
                if (s.darts > 0) "Where your darts have landed" else "Play a game to build a heatmap",
                color = Muted,
                align = TextAlign.Center,
            )
        }
    }

    val stats: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column {
                for (pair in figures.chunked(2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        for ((label, value) in pair) {
                            Row(
                                Modifier
                                    .weight(1f)
                                    .drawBehind {
                                        drawLine(Line, center.copy(x = 0f, y = size.height), center.copy(x = size.width, y = size.height), Stroke.HairlineWidth + 1)
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Label(label, Modifier.weight(1f), color = Muted, lines = 1)
                                Text(value, style = display(22.sp), maxLines = 1)
                            }
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GAMES.forEach { g ->
                    val record = s.byGame[g.id] ?: return@forEach
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(androidx.compose.ui.graphics.Color(g.accent)))
                        Label(g.name, Modifier.weight(1f))
                        Label("${record.games} played, ${record.wins} won", color = Muted)
                    }
                }
            }
            TextButton(if (editing) "Edit player ▴" else "Edit player ▾", { editing = !editing }, kind = ButtonKind.Ghost)
            if (editing) {
                NameField(name, {
                    name = it
                    val trimmed = it.trim()
                    if (trimmed.isNotEmpty()) update { current -> current.copy(name = trimmed) }
                }, {}, Modifier.fillMaxWidth(), label = "Player name")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AVATARS.forEach { a ->
                        DButton(
                            { update { it.copy(avatar = a) } },
                            Modifier.size(48.dp).selectedSemantics(a == p.avatar),
                            kind = if (a == p.avatar) ButtonKind.Selected else ButtonKind.Normal,
                            accent = TextColor,
                            padding = PaddingValues(0.dp),
                        ) { Text(a, fontSize = 22.sp) }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    COLORS.forEach { c ->
                        DButton(
                            { update { it.copy(color = c) } },
                            Modifier.size(48.dp).selectedSemantics(c == p.color).clearAndDescribe("Colour $c"),
                            kind = ButtonKind.Selected,
                            accent = hex(c),
                            padding = PaddingValues(0.dp),
                        ) { if (c == p.color) Text("✓", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                TextButton("Delete player", { deleting = true }, kind = ButtonKind.Danger)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(p.name, back = "players")
        Adaptive(Modifier.fillMaxSize()) { wide ->
            if (wide) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    heatmap(Modifier.weight(1f).fillMaxHeight())
                    stats(Modifier.weight(1.2f).verticalScroll(rememberScrollState()))
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    heatmap(Modifier.fillMaxWidth().height(360.dp))
                    stats(Modifier.fillMaxWidth())
                }
            }
        }
    }

    if (deleting) {
        Confirm("Delete ${p.name} and their stats?", "Delete", {
            app.store.deleteProfile(id)
            nav("players")
        }, { deleting = false })
    }
}
