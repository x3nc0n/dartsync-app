package io.github.x3nc0n.dartsync.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** A game's line icon on a 48x48 grid, matching the web app's set. */
private class Icon(
    val paths: List<String> = emptyList(),
    val circles: List<Triple<Float, Float, Float>> = emptyList(),
    val text: Pair<String, Float>? = null,
)

private val ICONS = mapOf(
    "x01" to Icon(text = "501" to 24f),
    "cricket" to Icon(listOf("M14 14l20 20M34 14L14 34"), listOf(Triple(24f, 24f, 15f))),
    "countup" to Icon(listOf("M8 40h32M12 40V28h6v12M21 40V20h6v20M30 40V10h6v30")),
    "gotcha" to Icon(listOf("M24 4v10M24 34v10M4 24h10M34 24h10"), listOf(Triple(24f, 24f, 14f), Triple(24f, 24f, 4f))),
    "killer" to Icon(
        listOf("M10 22c0-9 6-15 14-15s14 6 14 15c0 5-2 8-5 9v7H15v-7c-3-1-5-4-5-9z", "M21 38v-5M27 38v-5"),
        listOf(Triple(18f, 23f, 3.5f), Triple(30f, 23f, 3.5f)),
    ),
    "shanghai" to Icon(listOf("M6 18L24 6l18 12H6zM10 30l14-10 14 10H10zM16 42V30h16v12M8 42h32")),
    "baseball" to Icon(listOf("M13 11c6 6 6 20 0 26M35 11c-6 6-6 20 0 26"), listOf(Triple(24f, 24f, 17f))),
    "halveit" to Icon(listOf("M8 24h32"), listOf(Triple(24f, 11f, 5f), Triple(24f, 37f, 5f))),
    "clock" to Icon(listOf("M24 12v12l9 6"), listOf(Triple(24f, 24f, 18f))),
    "bobs27" to Icon(circles = listOf(Triple(24f, 24f, 18f), Triple(24f, 24f, 13f)), text = "27" to 14f),
)

@Composable
fun GameIcon(id: String, color: Color, modifier: Modifier = Modifier) {
    val icon = ICONS[id] ?: return
    val paths = remember(id) { HashMap<Float, List<Path>>() }
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val unit = size.minDimension / 48f
        // Scaled here rather than by the canvas, which blurs small paths on older GPUs.
        val scaled = paths.getOrPut(unit) {
            val matrix = Matrix().apply { scale(unit, unit) }
            icon.paths.map { PathParser().parsePathString(it).toPath().apply { transform(matrix) } }
        }
        val stroke = Stroke(3f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scaled.forEach { drawPath(it, color, style = stroke) }
        icon.circles.forEach { (x, y, r) -> drawCircle(color, r * unit, Offset(x * unit, y * unit), style = stroke) }
        icon.text?.let { (text, height) ->
            val layout = measurer.measure(
                text,
                TextStyle(color = color, fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = (height * unit).toSp()),
            )
            drawText(layout, topLeft = Offset(24 * unit - layout.size.width / 2f, 24 * unit - layout.size.height / 2f))
        }
    }
}

private class Piece(var x: Float, var y: Float, val vx: Float, val vy: Float, val phase: Float, val color: Color)

private const val FRAMES = 260

/** A short burst that stops redrawing once the pieces have fallen. */
@Composable
fun Confetti(colors: List<Color>, modifier: Modifier = Modifier) {
    val frame = remember { mutableIntStateOf(0) }
    val pieces = remember {
        List(110) { i ->
            Piece(
                Random.nextFloat(), -Random.nextFloat() * 0.6f,
                (Random.nextFloat() - 0.5f) * 2, 2 + Random.nextFloat() * 3,
                (Random.nextFloat() * PI).toFloat(), colors[i % colors.size],
            )
        }
    }
    LaunchedEffect(Unit) {
        while (frame.intValue < FRAMES) withFrameNanos { frame.intValue++ }
    }
    Canvas(modifier) {
        val t = frame.intValue
        if (t < FRAMES) pieces.forEach { drawPiece(it, t) }
    }
}

private fun DrawScope.drawPiece(p: Piece, t: Int) {
    val unit = 1.dp.toPx()
    val height = (5 + sin(p.phase + t * 0.1f) * 5) * unit
    drawRect(
        p.color,
        Offset(p.x * size.width + p.vx * t * unit, p.y * size.height + p.vy * t * unit),
        Size(9 * unit, height),
    )
}
