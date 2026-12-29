package io.github.x3nc0n.dartsync.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import io.github.x3nc0n.dartsync.core.BULL
import io.github.x3nc0n.dartsync.core.DBL_BULL
import io.github.x3nc0n.dartsync.core.MISS
import io.github.x3nc0n.dartsync.core.ORDER
import io.github.x3nc0n.dartsync.core.TOUCH
import io.github.x3nc0n.dartsync.core.centreOf
import io.github.x3nc0n.dartsync.core.double
import io.github.x3nc0n.dartsync.core.innerSingle
import io.github.x3nc0n.dartsync.core.segmentAt
import io.github.x3nc0n.dartsync.core.single
import io.github.x3nc0n.dartsync.core.triple
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Half the board's drawing area, in units of the scoring radius. */
private const val HALF = 1.23f
private val Wire = Color(0xFFC9CED8)
private val Surround = Color(0xFF05070A)
private val Black = Color(0xFF14171D)
private val Cream = Color(0xFFE9E2C6)
private val Cold = Color(0xFF232A38)
private val Heat = Color(0xFFFF7B00)
private val Marker = Color(0xFF00E5FF)

private class Area(val id: Int, val path: Path, val color: Color)

private fun circle(r: Float) = Path().apply { addOval(Rect(-r, -r, r, r)) }

/** An annular wedge; angles are in degrees, clockwise from 3 o'clock. */
private fun wedge(inner: Double, outer: Double, start: Float): Path {
    val o = outer.toFloat()
    val i = inner.toFloat()
    return Path().apply {
        arcTo(Rect(-o, -o, o, o), start, 18f, forceMoveTo = true)
        arcTo(Rect(-i, -i, i, i), start + 18f, -18f, forceMoveTo = false)
        close()
    }
}

private val AREAS: List<Area> by lazy {
    val r = TOUCH
    ORDER.flatMapIndexed { index, num ->
        val start = index * 18f - 99f
        val dark = index % 2 == 0
        val single = if (dark) Black else Cream
        val ring = if (dark) Red else Green
        listOf(
            Area(innerSingle(num), wedge(r.bull, r.tripleIn, start), single),
            Area(triple(num), wedge(r.tripleIn, r.tripleOut, start), ring),
            Area(single(num), wedge(r.tripleOut, r.doubleIn, start), single),
            Area(double(num), wedge(r.doubleIn, r.doubleOut, start), ring),
        )
    } + Area(BULL, circle(r.bull.toFloat()), Green) + Area(DBL_BULL, circle(r.dblBull.toFloat()), Red)
}

private fun DrawScope.inBoardUnits(draw: DrawScope.() -> Unit) {
    val scale = size.minDimension / (2 * HALF)
    withTransform({
        translate(size.width / 2, size.height / 2)
        scale(scale, scale, Offset.Zero)
    }, draw)
}

private fun DrawScope.centredText(measurer: TextMeasurer, text: String, x: Double, y: Double, height: Float, color: Color) {
    val scale = size.minDimension / (2 * HALF)
    val layout = measurer.measure(
        text,
        TextStyle(color = color, fontSize = (height * scale).toSp(), fontWeight = FontWeight.ExtraBold),
    )
    drawText(
        layout,
        topLeft = Offset(
            size.width / 2 + x.toFloat() * scale - layout.size.width / 2f,
            size.height / 2 + y.toFloat() * scale - layout.size.height / 2f,
        ),
    )
}

/**
 * The on-screen dartboard. Tapping it scores a dart when [onHit] is set.
 * [flash] animates the latest dart; change [flashKey] to replay it.
 * [heat] replaces the colours with hit counts.
 */
@Composable
fun Dartboard(
    modifier: Modifier = Modifier,
    onHit: ((Int) -> Unit)? = null,
    highlight: List<Int> = emptyList(),
    flash: Int? = null,
    flashKey: Int = 0,
    darts: List<Int> = emptyList(),
    heat: Map<Int, Int>? = null,
) {
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val hit by rememberUpdatedState(onHit)
    val glow = remember(highlight) { highlight.toSet() }
    val glowAlpha = pulse(glow.isNotEmpty())
    val flashAlpha = remember { Animatable(0f) }
    LaunchedEffect(flashKey, flash) {
        if (flash != null) {
            flashAlpha.snapTo(1f)
            flashAlpha.animateTo(0f, tween(700, easing = FastOutSlowInEasing))
        }
    }

    Box(
        modifier
            .semantics { contentDescription = if (heat == null) "Dartboard" else "Heatmap of darts thrown" }
            .pointerInput(Unit) {
                detectTapGestures { at ->
                    val scale = minOf(size.width, size.height) / (2 * HALF)
                    val x = ((at.x - size.width / 2f) / scale).toDouble()
                    val y = ((at.y - size.height / 2f) / scale).toDouble()
                    if (hypot(x, y) <= HALF) hit?.invoke(segmentAt(x, y, TOUCH))
                }
            },
    ) {
        // The static board is cached in its own layer so animations don't redraw it.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            inBoardUnits {
                drawCircle(Surround, 1.22f, Offset.Zero)
                drawCircle(Wire, 1.01f, Offset.Zero)
                val max = heat?.filterKeys { it != MISS }?.values?.maxOrNull() ?: 1
                for (area in AREAS) {
                    drawPath(area.path, if (heat == null) area.color else Cold)
                    val count = heat?.get(area.id) ?: 0
                    if (count > 0) drawPath(area.path, Heat, alpha = 0.25f + 0.75f * sqrt(count.toFloat() / max(max, 1)))
                    drawPath(area.path, Wire, style = Stroke(0.006f))
                }
            }
            ORDER.forEachIndexed { i, num ->
                val a = i * PI / 10
                centredText(measurer, num.toString(), sin(a) * 1.11, -cos(a) * 1.11, 0.11f, TextColor)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            inBoardUnits {
                for (area in AREAS) {
                    if (area.id in glow) {
                        drawPath(area.path, Gold, alpha = glowAlpha.value)
                        drawPath(area.path, Color.White, alpha = glowAlpha.value, style = Stroke(0.014f))
                    }
                    if (area.id == flash && flashAlpha.value > 0f) drawPath(area.path, Color.White, alpha = flashAlpha.value)
                }
            }
            darts.forEachIndexed { i, id ->
                if (id == MISS) return@forEachIndexed
                val (cx, cy) = centreOf(id, TOUCH)
                val x = cx + (i - 1) * 0.035
                val y = cy + (i - 1) * 0.02
                val scale = size.minDimension / (2 * HALF)
                val at = Offset(size.width / 2 + x.toFloat() * scale, size.height / 2 + y.toFloat() * scale)
                drawCircle(Marker, 0.048f * scale, at)
                drawCircle(Ink, 0.048f * scale, at, style = Stroke(0.012f * scale))
                centredText(measurer, "${i + 1}", x, y, 0.055f, Ink)
            }
        }
    }
}

private val Steady = mutableFloatStateOf(0f)

/** A gentle breathing alpha, only animated while needed to spare the device. */
@Composable
private fun pulse(active: Boolean): State<Float> {
    if (!active) return Steady
    return rememberInfiniteTransition(label = "glow").animateFloat(
        0.25f,
        0.75f,
        infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "glow",
    )
}
