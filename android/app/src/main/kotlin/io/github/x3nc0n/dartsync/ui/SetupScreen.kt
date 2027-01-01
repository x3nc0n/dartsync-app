package io.github.x3nc0n.dartsync.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.x3nc0n.dartsync.core.BUTTON
import io.github.x3nc0n.dartsync.core.PlayerInfo
import io.github.x3nc0n.dartsync.core.botThrow
import io.github.x3nc0n.dartsync.core.getGame
import io.github.x3nc0n.dartsync.core.segment
import io.github.x3nc0n.dartsync.core.triple
import io.github.x3nc0n.dartsync.data.LastSetup
import io.github.x3nc0n.dartsync.data.Profile
import kotlinx.coroutines.delay

private val BOT_NAMES = listOf("Easy Bot", "Club Bot", "Pro Bot")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(gameId: String) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val game = getGame(gameId)
    var profiles by remember(app.sync.version) { mutableStateOf(app.store.profiles()) }
    val last = remember { app.store.lastSetup(gameId) }
    var options by remember { mutableStateOf(game.defaultOptions() + last?.options.orEmpty()) }
    var selected by remember {
        mutableStateOf(
            last?.players.orEmpty()
                .mapNotNull { p ->
                    profiles.find { it.id == p.id }?.toPlayer()
                        ?: p.takeIf { it.id.startsWith("guest-") || it.bot != null }
                }
                .take(game.max),
        )
    }
    var teamMode by remember { mutableStateOf(last?.teamMode ?: false) }
    var teamCount by remember { mutableIntStateOf(maxOf(2, last?.teamCount ?: 2, (last?.teamByPlayerId?.values?.maxOrNull() ?: 0) + 1)) }
    var teamByPlayerId by remember { mutableStateOf(last?.teamByPlayerId.orEmpty()) }
    var name by rememberSaveable { mutableStateOf("") }
    var ordering by remember { mutableStateOf(false) }
    var rules by rememberSaveable { mutableStateOf(false) }
    val full = selected.size >= game.max

    fun toggle(p: PlayerInfo) {
        selected = if (selected.any { it.id == p.id }) {
            teamByPlayerId = teamByPlayerId - p.id
            selected.filter { it.id != p.id }
        } else if (selected.size < game.max) {
            teamByPlayerId = teamByPlayerId + (p.id to 0)
            selected + p
        } else {
            selected
        }
    }

    val dismissKeyboard = LocalDismissKeyboard.current

    fun create() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val n = profiles.size
        val profile = app.store.addProfile(trimmed, pick(COLORS, n), pick(AVATARS, n))
        name = ""
        dismissKeyboard()
        if (!full) toggle(profile.toPlayer())
        profiles = app.store.profiles()
    }

    fun addGuest() {
        val n = (1..9).firstOrNull { i -> selected.none { it.name == "Guest $i" } } ?: 1
        toggle(PlayerInfo("guest-$n-${System.currentTimeMillis()}", "Guest $n", pick(COLORS, selected.size + 3), "🙂"))
    }

    fun addBot(level: Int) =
        toggle(PlayerInfo("bot-$level-${System.currentTimeMillis()}", BOT_NAMES[level - 1], "#8d99ae", "🤖", level))

    fun start() {
        val assignments = if (teamMode) selected.map { teamByPlayerId[it.id] ?: 0 } else null
        app.store.saveSetup(gameId, LastSetup(options, selected, teamMode, teamCount, teamByPlayerId.filterKeys { id -> selected.any { it.id == id } }))
        app.store.startMatch(gameId, options, selected, assignments)
        nav("play")
    }
    val teamSizes = List(teamCount) { team -> selected.count { (teamByPlayerId[it.id] ?: 0) == team } }
    val teamsValid = !teamMode || (teamCount >= 2 && teamSizes.all { it > 0 } && teamSizes.any { it > 1 })

    val players: @Composable (Modifier) -> Unit = { modifier ->
        Panel(modifier) {
            Heading("Players")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(if (teamMode) "Teams on" else "Play as teams", { teamMode = !teamMode }, kind = if (teamMode) ButtonKind.Primary else ButtonKind.Normal)
                if (teamMode) {
                    TextButton("+ Add team", { teamCount++ }, enabled = teamCount < selected.size && teamCount < game.max)
                    if (teamCount > 2 && teamSizes.lastOrNull() == 0) {
                        TextButton("Remove empty Team $teamCount", { teamCount-- })
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (profile: Profile in profiles) {
                    val on = selected.any { it.id == profile.id }
                    DButton(
                        onClick = { toggle(profile.toPlayer()) },
                        modifier = Modifier.selectedSemantics(on),
                        kind = if (on) ButtonKind.Selected else ButtonKind.Normal,
                        accent = TextColor,
                        padding = PaddingValues(horizontal = 12.dp),
                    ) {
                        Avatar(profile.avatar, profile.color, 30.dp)
                        Label(profile.name, lines = 1)
                    }
                }
                TextButton("+ Guest", ::addGuest, kind = ButtonKind.Ghost, enabled = !full)
                for (level in 1..3) {
                    TextButton("🤖 ${BOT_NAMES[level - 1]}", { addBot(level) }, kind = ButtonKind.Ghost, enabled = !full)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NameField(name, { name = it }, ::create, Modifier.weight(1f))
                TextButton("Save player", ::create, enabled = name.isNotBlank())
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                selected.forEachIndexed { i, p ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PlayerRow(i + 1, p) {
                            IconButton("↑", "Move ${p.name} up", {
                                selected = selected.toMutableList().apply { add(i - 1, removeAt(i)) }
                            }, enabled = i > 0)
                            IconButton("✕", "Remove ${p.name}", { toggle(p) })
                        }
                        if (teamMode) {
                            Segmented(
                                teamByPlayerId[p.id] ?: 0,
                                (0 until teamCount).map { it to "Team ${it + 1}" },
                                { team -> teamByPlayerId = teamByPlayerId + (p.id to team) },
                                Color(game.accent),
                            )
                        }
                    }
                }
            }
            if (teamMode && !teamsValid) {
                Label("Assign every team at least one player, and put at least two players on one team.", color = Gold, weight = FontWeight.Normal)
            }
            if (selected.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton("🔀 Shuffle", { selected = selected.shuffled() })
                    TextButton("🎯 Throw for order", { ordering = true })
                }
            }
        }
    }

    val settings: @Composable (Modifier) -> Unit = { modifier ->
        Panel(modifier) {
            for (option in game.options) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Label(option.label, color = Muted)
                    Segmented(
                        options[option.key],
                        option.choices.map { (it.value as Any?) to it.label },
                        { value -> if (value != null) options = options + (option.key to value) },
                        Color(game.accent),
                    )
                }
            }
            TextButton(if (rules) "How to play ▴" else "How to play ▾", { rules = !rules }, kind = ButtonKind.Ghost)
            if (rules) {
                game.rules.forEach { Label("• $it", color = Muted, weight = FontWeight.Normal) }
            }
        }
    }

    // Kept outside the scrolling area so it is always on screen.
    val startButton: @Composable () -> Unit = {
        val needed = game.min - selected.size
        TextButton(
            if (needed > 0) "Pick $needed more" else if (!teamsValid) "Set up teams to continue" else "Start game",
            ::start,
            Modifier.fillMaxWidth(),
            kind = ButtonKind.Primary,
            enabled = needed <= 0 && teamsValid,
            minHeight = 64.dp,
            size = 20.sp,
        )
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(game.name)
        Adaptive(Modifier.fillMaxSize()) { wide ->
            if (wide) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1.4f).verticalScroll(rememberScrollState())) { players(Modifier.fillMaxWidth()) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                            settings(Modifier.fillMaxWidth())
                        }
                        startButton()
                    }
                }
            } else {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        players(Modifier.fillMaxWidth())
                        settings(Modifier.fillMaxWidth())
                    }
                    startButton()
                }
            }
        }
    }

    if (ordering) {
        OrderThrow(selected, onClose = { ordering = false }, onDone = {
            selected = it
            ordering = false
        })
    }
}

@Composable
private fun PlayerRow(position: Int, player: PlayerInfo, active: Boolean = false, trailing: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Corner)
            .background(Raised)
            .then(if (active) Modifier.border(2.dp, Gold, Corner) else Modifier)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Label("$position", Modifier.width(22.dp), color = Muted, weight = FontWeight.Bold, align = TextAlign.Center)
        Avatar(player.avatar, player.color, 30.dp)
        Label(player.name, Modifier.weight(1f), lines = 1)
        trailing()
    }
}

/** Each player throws one dart; the highest value goes first. */
@Composable
private fun OrderThrow(players: List<PlayerInfo>, onClose: () -> Unit, onDone: (List<PlayerInfo>) -> Unit) {
    val board = LocalApp.current.board
    var hits by remember { mutableStateOf(emptyList<Int>()) }
    val current = players.getOrNull(hits.size)
    val add by rememberUpdatedState { id: Int ->
        if (id != BUTTON && hits.size < players.size) hits = hits + id
    }

    DisposableEffect(Unit) {
        val remove = board.onHit { add(it) }
        onDispose(remove)
    }
    LaunchedEffect(hits.size) {
        val level = current?.bot ?: return@LaunchedEffect
        delay(800)
        add(botThrow(triple(20), level))
    }

    val entries = players.mapIndexed { i, p -> p to hits.getOrNull(i) }
    val ranked = entries.sortedByDescending { (_, id) -> id?.let { segment(it).value } ?: -1 }

    Overlay(onClose) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading("Throw for order", Modifier.weight(1f))
            IconButton("✕", "Close", onClose)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Dartboard(
                Modifier.weight(1f).widthIn(max = 400.dp).aspectRatio(1f),
                onHit = if (current != null && current.bot == null) ({ add(it) }) else null,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (current != null) "${current.name}, throw one dart" else "Order decided",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                (if (current != null) entries else ranked).forEachIndexed { i, (p, id) ->
                    PlayerRow(i + 1, p, active = current?.id == p.id) {
                        Label(id?.let { segment(it).name } ?: "–", weight = FontWeight.Bold)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton("Undo", { hits = hits.dropLast(1) }, enabled = hits.isNotEmpty())
                    TextButton("Use this order", { onDone(ranked.map { it.first }) }, kind = ButtonKind.Primary, enabled = current == null)
                }
            }
        }
    }
}
