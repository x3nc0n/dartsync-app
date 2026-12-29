package io.github.x3nc0n.dartsync.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.x3nc0n.dartsync.R

val Ink = Color(0xFF0B0E14)
val SurfaceColor = Color(0xFF151A24)
val Raised = Color(0xFF1F2634)
val Line = Color(0xFF2E384B)
val TextColor = Color(0xFFF4F1DE)
val Muted = Color(0xFFA9B1C3)
val Gold = Color(0xFFFFD166)
val Red = Color(0xFFE63946)
val Green = Color(0xFF1D9A6C)

val Corner = RoundedCornerShape(12.dp)

val Condensed = FontFamily(
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
    Font(R.font.barlow_condensed_extrabold, FontWeight.ExtraBold),
)

/** Scores and headings, with figures that don't jiggle as they change. */
fun display(size: TextUnit, weight: FontWeight = FontWeight.ExtraBold) =
    TextStyle(fontFamily = Condensed, fontWeight = weight, fontSize = size, fontFeatureSettings = "tnum")

fun hex(value: String): Color {
    val digits = value.removePrefix("#").let { if (it.length == 3) it.map { c -> "$c$c" }.joinToString("") else it }
    return Color(0xFF000000 or (digits.toLongOrNull(16) ?: 0x888888))
}

val COLORS = listOf("#ff5a5f", "#2ec4b6", "#ffb703", "#9b5de5", "#00bbf9", "#f15bb5", "#80ed99", "#fb5607")
val AVATARS = listOf("🎯", "🦊", "🐙", "🦁", "🐼", "🦉", "🐸", "🦄", "🐯", "🐳", "👽", "🤖", "🔥", "⚡", "🍕", "🚀")

fun <T> pick(list: List<T>, index: Int) = list[index % list.size]

@Composable
fun DartTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Gold,
        onPrimary = Color(0xFF1A1300),
        background = Ink,
        onBackground = TextColor,
        surface = SurfaceColor,
        onSurface = TextColor,
        surfaceVariant = Raised,
        onSurfaceVariant = Muted,
        outline = Line,
    )
    MaterialTheme(colorScheme = colors, typography = Typography()) {
        Surface(Modifier.fillMaxSize(), color = Ink, contentColor = TextColor, content = content)
    }
}

enum class ButtonKind { Normal, Primary, Danger, Ghost, Selected }

@Composable
fun DButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Normal,
    enabled: Boolean = true,
    minHeight: Dp = 48.dp,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
    accent: Color = Gold,
    content: @Composable RowScope.() -> Unit,
) {
    val (background, foreground, border) = when (kind) {
        ButtonKind.Normal -> Triple(Raised, TextColor, BorderStroke(1.dp, Line))
        ButtonKind.Primary -> Triple(Gold, Color(0xFF1A1300), null)
        ButtonKind.Danger -> Triple(Raised, Color(0xFFFF8A93), BorderStroke(1.dp, Color(0xFF6B2630)))
        ButtonKind.Ghost -> Triple(Color.Transparent, TextColor, BorderStroke(1.dp, Line))
        ButtonKind.Selected -> Triple(accent, Ink, null)
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.alpha(if (enabled) 1f else 0.4f).defaultMinSize(minWidth = 48.dp, minHeight = minHeight),
        shape = Corner,
        color = background,
        contentColor = foreground,
        border = border,
    ) {
        Row(
            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = minHeight).padding(padding),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
fun Label(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 15.sp,
    weight: FontWeight = FontWeight.SemiBold,
    color: Color = Color.Unspecified,
    align: TextAlign? = null,
    lines: Int = Int.MAX_VALUE,
) {
    Text(
        text,
        modifier,
        color = color,
        fontSize = size,
        fontWeight = weight,
        textAlign = align,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun TextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Normal,
    enabled: Boolean = true,
    minHeight: Dp = 48.dp,
    size: TextUnit = 15.sp,
) {
    DButton(onClick, modifier, kind, enabled, minHeight) { Label(text, size = size, lines = 1) }
}

@Composable
fun IconButton(glyph: String, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    DButton(onClick, modifier.size(48.dp), enabled = enabled, padding = PaddingValues(0.dp)) {
        Text(glyph, fontSize = 20.sp, modifier = Modifier.clearAndDescribe(description))
    }
}

@Composable
fun Avatar(avatar: String, color: String, size: Dp = 44.dp, background: Color? = null) {
    Box(
        Modifier.size(size).clip(CircleShape).background(background ?: hex(color)),
        contentAlignment = Alignment.Center,
    ) {
        Text(avatar, fontSize = (size.value * 0.52f).sp, lineHeight = (size.value * 0.7f).sp)
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(Corner).background(SurfaceColor).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = display(22.sp, FontWeight.Bold))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Segmented(
    value: T,
    choices: List<Pair<T, String>>,
    onChange: (T) -> Unit,
    accent: Color = Gold,
) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for ((choice, label) in choices) {
            DButton(
                onClick = { onChange(choice) },
                modifier = Modifier.weight(1f).selectedSemantics(choice == value),
                kind = if (choice == value) ButtonKind.Selected else ButtonKind.Normal,
                accent = accent,
                padding = PaddingValues(horizontal = 10.dp),
            ) { Label(label, lines = 1) }
        }
    }
}

@Composable
fun NameField(
    value: String,
    onChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "New player name",
    maxLength: Int = 16,
    keyboard: KeyboardType = KeyboardType.Text,
) {
    val dismissKeyboard = LocalDismissKeyboard.current
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(maxLength)) },
        modifier = modifier,
        singleLine = true,
        shape = Corner,
        placeholder = { Text(label, color = Muted) },
        keyboardOptions = KeyboardOptions(
            capitalization = if (keyboard == KeyboardType.Text) KeyboardCapitalization.Words else KeyboardCapitalization.None,
            keyboardType = keyboard,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = {
            onDone()
            dismissKeyboard()
        }),
    )
}

/** A dialog drawn inside the window, so it keeps the app's scaling and full screen. */
@Composable
fun Overlay(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onDismiss)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xCC000000))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 832.dp).clickable(remember { MutableInteractionSource() }, indication = null) {},
            shape = Corner,
            color = SurfaceColor,
            contentColor = TextColor,
            border = BorderStroke(1.dp, Line),
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

@Composable
fun Confirm(message: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit, danger: Boolean = true) {
    Overlay(onDismiss) {
        Label(message, Modifier.widthIn(max = 420.dp), size = 18.sp)
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton("Cancel", onDismiss)
            TextButton(action, onConfirm, kind = if (danger) ButtonKind.Danger else ButtonKind.Primary)
        }
    }
}
