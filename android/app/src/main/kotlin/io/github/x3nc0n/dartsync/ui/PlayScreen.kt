package io.github.x3nc0n.dartsync.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import io.github.x3nc0n.dartsync.core.BULL
import io.github.x3nc0n.dartsync.core.BUTTON
import io.github.x3nc0n.dartsync.core.DBL_BULL
import io.github.x3nc0n.dartsync.core.MISS
import io.github.x3nc0n.dartsync.core.MatchConfig
import io.github.x3nc0n.dartsync.core.MatchState
import io.github.x3nc0n.dartsync.core.NEXT
import io.github.x3nc0n.dartsync.core.PlayerInfo
import io.github.x3nc0n.dartsync.core.botThrow
import io.github.x3nc0n.dartsync.core.int
import io.github.x3nc0n.dartsync.core.replay
import io.github.x3nc0n.dartsync.core.segment
import io.github.x3nc0n.dartsync.core.str
import io.github.x3nc0n.dartsync.data.SavedMatch
import io.github.x3nc0n.dartsync.sound.Effect
import io.github.x3nc0n.dartsync.sound.Sounds
import kotlinx.coroutines.delay
import java.util.Locale

private data class Popup(val key: Int, val title: String, val detail: String? = null, val big: Boolean = false)

private val SPOKEN = listOf("", "", "Double", "Triple")

/** Play the sounds for the event just added, and describe it for the popup. */
private fun announce(sounds: Sounds, config: MatchConfig, match: MatchState, event: Int, key: Int): Popup? {
    if (event == NEXT || event == BUTTON) {
        if (match.winners != null) sounds.play(Effect.VICTORY)
        return null
    }
    val last = match.last ?: return null
    val seg = last.segment
    val result = last.result
    val turn = match.turn
    val complete = match.turnOver && turn.darts.size == 3
    val allMissed = complete && turn.darts.all { it == MISS }
    val allTriple = complete && turn.darts.all { segment(it).mult == 3 }

    when {
        match.winners != null -> sounds.play(Effect.VICTORY)
        result.bust -> sounds.play(Effect.BUST)
        allMissed -> sounds.play(Effect.ALL_MISS)
        allTriple -> sounds.play(Effect.ALL_TRIPLE)
        seg.id == MISS -> sounds.play(Effect.MISS)
        seg.id == DBL_BULL -> sounds.play(Effect.DOUBLE_BULL)
        seg.id == BULL -> sounds.play(Effect.BULL)
        config.gameId == "cricket" && result.marks > 0 -> sounds.play(Effect.MARK, minOf(result.marks, 3))
        else -> sounds.blip(seg.mult)
    }

    val note = match.turnNote ?: result.note
    if (result.bust) {
        sounds.say("Bust")
        val why = result.note?.takeIf { it != "BUST" }
        return Popup(key, "BUST", why ?: "Score restored", big = true)
    }
    if (config.gameId == "x01" && match.turnOver && turn.score >= 100) {
        sounds.say(turn.score.toString())
        return Popup(key, turn.score.toString(), if (turn.score == 180) "Maximum!" else "Ton plus", big = true)
    }
    if (note != null) {
        sounds.say(note.replace("!", ""))
        return Popup(key, note, seg.name, big = true)
    }
    sounds.say(
        when {
            match.turnOver && config.gameId == "x01" -> turn.score.toString()
            seg.num == 0 -> "Miss"
            seg.num == 25 -> seg.name.replace("D-", "Double ")
            else -> "${SPOKEN[seg.mult]} ${seg.num}"
        },
    )
    return Popup(key, seg.name, if (allMissed) "Three misses" else null)
}

@Composable
fun PlayScreen() {
    val app = LocalApp.current
    val nav = LocalNav.current
    var saved by remember { mutableStateOf(app.store.current()) }
    val match = saved
    if (match == null) {
        LaunchedEffect(Unit) { nav("home") }
        return
    }
    // A rematch is a new game with fresh state.
    androidx.compose.runtime.key(match.config.startedAt, match.config.seed) {
        Match(match.config, match.events, onRematch = { saved = it })
    }
}

@Composable
private fun Match(config: MatchConfig, initial: List<Int>, onRematch: (SavedMatch) -> Unit) {
    val app = LocalApp.current
    val nav = LocalNav.current
    var events by remember { mutableStateOf(initial) }
    var popup by remember { mutableStateOf<Popup?>(null) }
    var popups by remember { mutableIntStateOf(0) }
    var settings by remember { mutableStateOf(app.store.settings()) }
    var saveFailed by remember { mutableStateOf(false) }
    var quitting by remember { mutableStateOf(false) }
    val match = remember(events) { replay(config, events) }
    val game = match.game
    val player = config.players[match.player]
    val botTurn = player.bot != null && match.winners == null

    fun update(next: List<Int>) {
        events = next
        // Saved straight away so that closing the app right after a tap loses nothing.
        saveFailed = !app.store.saveCurrent(SavedMatch(config, next))
    }

    /** Append an event if it can change the match. */
    fun push(event: Int) {
        val now = replay(config, events)
        val next = event == NEXT || event == BUTTON
        if (now.winners != null || (!next && now.turnOver)) return
        val added = if (next) NEXT else event
        update(events + added)
        popup = announce(app.sounds, config, replay(config, events), added, ++popups)
    }

    val fromBoard by rememberUpdatedState { id: Int ->
        // Real darts are ignored while the computer is throwing.
        val now = replay(config, events)
        if (config.players[now.player].bot == null || now.turnOver) push(id)
    }
    DisposableEffect(Unit) {
        val remove = app.board.onHit { fromBoard(it) }
        onDispose(remove)
    }

    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(popup?.key) {
        val shown = popup ?: return@LaunchedEffect
        delay(if (shown.big) 1600L else 800L)
        popup = null
    }

    LaunchedEffect(events) { app.sync.reportMatch(SavedMatch(config, events)) }

    LaunchedEffect(events) {
        if (!botTurn) return@LaunchedEffect
        delay(if (match.turnOver) 1600L else 900L)
        push(if (match.turnOver) NEXT else botThrow(game.aim(match.data, match.context(config)), player.bot!!))
    }

    fun undo() {
        var next = events.dropLast(1)
        // Step back past computer throws, otherwise they would simply happen again.
        while (next.isNotEmpty() && config.players[replay(config, next).player].bot != null) next = next.dropLast(1)
        popup = null
        update(next)
    }

    fun leave(rematch: Boolean) {
        app.store.record(config, match, events)
        app.store.clearCurrent()
        if (rematch) {
            val order = config.players.drop(1) + config.players.first()
            onRematch(app.store.startMatch(config.gameId, config.options, order))
        } else {
            app.sync.reportMatch(null)
            nav("home")
        }
    }

    fun quit() {
        app.store.clearCurrent()
        app.sync.reportMatch(null)
        nav("home")
    }

    val playing = match.winners == null && !match.turnOver
    val hint = if (playing) game.hint(match.data, match.context(config)) else null
    val highlight = if (playing) remember(events) { game.highlight(match.data, match.context(config)) } else emptyList()
    val limit = game.maxRounds(config.options, config.players.size)

    val boardSide: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier, contentAlignment = Alignment.Center) {
            Dartboard(
                Modifier.fillMaxSize(),
                onHit = if (botTurn || !playing) null else ::push,
                highlight = highlight,
                flash = match.last?.segment?.id,
                flashKey = events.size,
                darts = match.turn.darts,
            )
            popup?.takeIf { match.winners == null }?.let { HitPopup(it, hex(player.color)) }
        }
    }

    val scoreSide: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton("‹", "Home", { nav("home") })
                Column(Modifier.weight(1f)) {
                    Text(game.name, style = display(26.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Label("Round ${match.round}" + if (limit > 0) " of $limit" else "", color = Muted, lines = 1)
                }
                IconButton(if (settings.sound) "🔊" else "🔇", if (settings.sound) "Mute" else "Unmute", {
                    settings = app.store.settings().copy(sound = !settings.sound)
                    app.store.saveSettings(settings)
                    app.sounds.settings = settings
                })
                BoardButton()
                IconButton("✕", "Quit game", { if (events.isEmpty()) quit() else quitting = true })
            }
            if (saveFailed) Label("Storage is full. This game will be lost if the app closes.", color = Gold)

            val boardModifier = Modifier.weight(1f).fillMaxWidth()
            if (game.targets != null) MarksBoard(config, match, boardModifier) else ScoreCards(config, match, boardModifier)

            Row(Modifier.height(54.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0 until 3) Slot(match.turn.darts.getOrNull(i))
                TurnTotal(match)
            }

            Label(
                when {
                    match.turnOver && match.winners == null ->
                        if (player.bot != null) "${player.name} is done" else "Remove your darts, then press Next"
                    botTurn -> "${player.name} is throwing…"
                    else -> hint ?: "${player.name} to throw"
                },
                Modifier.fillMaxWidth(),
                size = 17.sp,
                weight = FontWeight.Bold,
                color = Gold,
                align = TextAlign.Center,
                lines = 1,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton("↶ Undo", ::undo, Modifier.weight(1f), enabled = events.isNotEmpty(), minHeight = 58.dp, size = 17.sp)
                TextButton("Miss", { push(MISS) }, Modifier.weight(1f), enabled = !botTurn && playing, minHeight = 58.dp, size = 17.sp)
                TextButton(
                    "Next player ›",
                    { push(NEXT) },
                    Modifier.weight(2f).then(if (match.turnOver && !botTurn && match.winners == null) Modifier.pulsing() else Modifier),
                    kind = ButtonKind.Primary,
                    enabled = !botTurn && match.winners == null,
                    minHeight = 58.dp,
                    size = 19.sp,
                )
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Adaptive(Modifier.fillMaxSize().padding(10.dp)) { wide ->
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    boardSide(Modifier.weight(1f).fillMaxHeight())
                    scoreSide(Modifier.weight(1.15f).fillMaxHeight())
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    boardSide(Modifier.weight(1f).fillMaxWidth())
                    scoreSide(Modifier.weight(1.2f).fillMaxWidth())
                }
            }
        }
        if (match.winners != null) {
            Result(config, match, onUndo = ::undo, onRematch = { leave(true) }, onDone = { leave(false) })
        }
        if (quitting) {
            Confirm("Quit this game? It won't count toward stats.", "Quit game", ::quit, { quitting = false })
        }
    }
}

@Composable
private fun Modifier.pulsing(): Modifier {
    val scale by rememberInfiniteTransition(label = "next").animateFloat(
        1f,
        1.03f,
        infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "next",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
private fun HitPopup(popup: Popup, color: Color) {
    val scale = remember(popup.key) { Animatable(0.7f) }
    LaunchedEffect(popup.key) { scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 700f)) }
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(shape)
            .background(Ink.copy(alpha = 0.93f))
            .border(3.dp, color, shape)
            .padding(horizontal = 28.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(popup.title, style = display(if (popup.big) 72.sp else 52.sp), color = if (popup.big) Gold else TextColor, textAlign = TextAlign.Center)
        popup.detail?.let { Label(it, weight = FontWeight.Bold) }
    }
}

@Composable
private fun RowScope.Slot(id: Int?) {
    val land = remember { Animatable(1f) }
    LaunchedEffect(id) {
        if (id != null) {
            land.snapTo(1.15f)
            land.animateTo(1f, tween(260))
        }
    }
    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = land.value
                scaleY = land.value
            }
            .clip(Corner)
            .background(if (id == null) Color.Transparent else Raised)
            .border(2.dp, Line, Corner),
        contentAlignment = Alignment.Center,
    ) {
        if (id != null) Text(segment(id).name, style = display(28.sp))
    }
}

@Composable
private fun RowScope.TurnTotal(match: MatchState) {
    val bust = match.turn.bust
    Box(
        Modifier.weight(1.2f).fillMaxHeight().clip(Corner).background(if (bust) Red else TextColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (bust) "BUST" else match.turn.score.toString(), style = display(30.sp), color = if (bust) Color.White else Ink)
    }
}

/** The 01 average or Cricket MPR, including the turn in progress so it updates with every dart. */
private fun rate(config: MatchConfig, match: MatchState, i: Int): String? {
    val t = match.tally[i]
    val live = if (!match.turnOver && match.player == i) match.turn else null
    return when (config.gameId) {
        "x01" -> {
            val score = t.score + (live?.score ?: 0)
            if (t.darts > 0) "avg %.1f".format(Locale.ROOT, score.toDouble() / t.darts * 3) else "avg –"
        }
        "cricket" -> {
            val turns = t.turns + if (live?.darts?.isNotEmpty() == true) 1 else 0
            if (turns > 0) "%.1f mpr".format(Locale.ROOT, (t.marks + (live?.marks ?: 0)).toDouble() / turns) else "– mpr"
        }
        else -> null
    }
}

@Composable
private fun ScoreCards(config: MatchConfig, match: MatchState, modifier: Modifier) {
    val n = config.players.size
    val columns = if (n == 1) 1 else 2
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in config.players.indices.chunked(columns)) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in row) ScoreCard(config, match, i, Modifier.weight(1f).fillMaxHeight())
                if (row.size < columns) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ScoreCard(config: MatchConfig, match: MatchState, i: Int, modifier: Modifier) {
    val p = config.players[i]
    val view = match.view(config, i)
    val active = i == match.player
    val sub = listOfNotNull(view.sub?.takeIf { it.isNotEmpty() }, rate(config, match, i)).joinToString(" · ")
    val content = if (active) Ink else TextColor
    BoxWithConstraints(
        modifier
            .alpha(if (view.out) 0.45f else 1f)
            .clip(Corner)
            .background(if (active) hex(p.color) else SurfaceColor)
            .semantics(mergeDescendants = true) { if (active) contentDescription = "Throwing now" }
            .padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        val name: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Avatar(p.avatar, p.color, 28.dp, background = if (active) Ink else null)
                Label(p.name, size = 16.sp, weight = FontWeight.Bold, color = content, lines = 1)
            }
        }
        val detail: @Composable () -> Unit = {
            if (sub.isNotEmpty()) Label(sub, size = 13.sp, color = if (active) Ink else Muted, lines = 1)
        }
        val cardWidth = maxWidth
        val cardHeight = maxHeight
        if (cardHeight < 100.dp) {
            // Several rows of cards only fit with the score beside the name.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    name()
                    detail()
                }
                val size = min(cardHeight * 0.7f, cardWidth * 0.2f)
                Text(view.main, style = display(size.value.sp), color = content, maxLines = 1)
            }
        } else {
            val size = min(cardWidth * if (view.main.length > 4) 0.2f else 0.3f, cardHeight - 56.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                name()
                Text(view.main, style = display(size.value.sp), lineHeight = (size.value * 1.02f).sp, color = content, maxLines = 1)
                detail()
            }
        }
    }
}

@Composable
private fun MarksBoard(config: MatchConfig, match: MatchState, modifier: Modifier) {
    val targets = match.game.targets!!
    val views = config.players.indices.map { match.view(config, it) }
    Column(modifier.clip(Corner).background(SurfaceColor)) {
        Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("Player", Modifier.weight(2.6f).padding(start = 8.dp), size = 13.sp, color = Muted)
            targets.forEachIndexed { column, t ->
                val dead = views.all { (it.marks?.get(column) ?: 0) >= 3 }
                Text(
                    if (t == 25) "B" else t.toString(),
                    Modifier.weight(1f),
                    style = display(22.sp, FontWeight.Bold),
                    color = if (dead) Muted else TextColor,
                    textDecoration = if (dead) TextDecoration.LineThrough else null,
                    textAlign = TextAlign.Center,
                )
            }
            val scoring = !config.options.containsKey("mode") || config.options.str("mode") != "noscore"
            Label(if (scoring) "Pts" else "Marks", Modifier.weight(1.4f), size = 13.sp, align = TextAlign.Center)
        }
        config.players.forEachIndexed { i, p ->
            val active = i == match.player
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            Row(
                Modifier
                    .weight(1f)
                    .background(if (active) hex(p.color).copy(alpha = 0.28f).compositeOver(SurfaceColor) else Color.Transparent),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(2.6f).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.avatar, p.color, 28.dp)
                    Column(Modifier.padding(start = 6.dp)) {
                        Label(p.name, size = 14.sp, weight = FontWeight.Bold, lines = 1)
                        rate(config, match, i)?.let { Label(it, size = 11.sp, color = if (active) TextColor else Muted, lines = 1) }
                    }
                }
                targets.indices.forEach { column ->
                    Mark(views[i].marks?.get(column) ?: 0, Modifier.weight(1f).fillMaxHeight())
                }
                Text(views[i].main, Modifier.weight(1.4f), style = display(28.sp), textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Mark(n: Int, modifier: Modifier) {
    Canvas(modifier.semantics { contentDescription = "$n marks" }.padding(2.dp)) {
        if (n <= 0) return@Canvas
        val side = minOf(size.width, size.height, 34.dp.toPx())
        val unit = side / 24f
        val origin = Offset((size.width - side) / 2, (size.height - side) / 2)
        fun at(x: Float, y: Float) = origin + Offset(x * unit, y * unit)
        val color = if (n >= 3) Gold else TextColor
        drawLine(color, at(6f, 18f), at(18f, 6f), 2.8f * unit, StrokeCap.Round)
        if (n >= 2) drawLine(color, at(6f, 6f), at(18f, 18f), 2.8f * unit, StrokeCap.Round)
        if (n >= 3) drawCircle(color, 10f * unit, at(12f, 12f), style = Stroke(2.8f * unit))
    }
}

@Composable
private fun Result(config: MatchConfig, match: MatchState, onUndo: () -> Unit, onRematch: () -> Unit, onDone: () -> Unit) {
    val winners = match.winners!!
    val solo = config.players.size == 1
    val title = when {
        solo -> "Finished!"
        winners.size > 1 -> "It's a draw"
        else -> "${config.players[winners[0]].name} wins!"
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Ink.copy(alpha = 0.95f))
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 576.dp).verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                winners.forEach { Avatar(config.players[it].avatar, config.players[it].color, 96.dp) }
            }
            Text(title, style = display(52.sp), textAlign = TextAlign.Center)
            ResultRow("Player", "Result", "Darts", "Best turn", Muted)
            config.players.forEachIndexed { i, p: PlayerInfo ->
                val name = listOfNotNull(p.name, rate(config, match, i)).joinToString("  ")
                val t = match.tally[i]
                Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
                ResultRow(name, match.view(config, i).main, "${t.darts}", "${t.highTurn}", if (i in winners) Gold else TextColor)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                TextButton("↶ Undo", onUndo, minHeight = 56.dp)
                TextButton("Rematch", onRematch, minHeight = 56.dp)
                TextButton("Done", onDone, Modifier.width(140.dp), kind = ButtonKind.Primary, minHeight = 56.dp)
            }
        }
        Confetti(winners.map { hex(config.players[it].color) } + Gold + TextColor, Modifier.fillMaxSize())
    }
}

@Composable
private fun ResultRow(name: String, result: String, darts: String, best: String, color: Color) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(name, Modifier.weight(2.2f), color = color, lines = 1)
        Label(result, Modifier.weight(1f), color = color, align = TextAlign.End, lines = 1)
        Label(darts, Modifier.weight(0.8f), color = color, align = TextAlign.End, lines = 1)
        Label(best, Modifier.weight(1f), color = color, align = TextAlign.End, lines = 1)
    }
}
