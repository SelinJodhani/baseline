package app.baseline.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.baseline.insight.SeriesMath
import app.baseline.insight.SeriesPoint
import kotlin.math.abs

/** Pictures of one workout. */

private val plotHeight = 170.dp

/** More points than this are finer than the line is wide: it turns scratchy and costs drawing time. */
private const val DRAWN_POINTS = 160

/** Keeps what was built for one canvas size, so the opening animation doesn't rebuild long paths on every frame. */
private class SizeMemo<T : Any> {
    private var key: Any? = null
    private var value: T? = null
    fun get(key: Any, build: () -> T): T {
        value?.let { if (this.key == key) return it }
        return build().also { value = it; this.key = key }
    }
}

private class RouteShape(val path: Path, val start: Offset, val end: Offset)
private class RunShape(val line: Path?, val fill: Path?, val dot: Offset)

private fun lineThrough(points: List<Offset>) =
    Path().apply { points.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }

/** The full height of a [SeriesChart], so a placeholder can keep its place. */
@Composable
internal fun seriesChartHeight(): Dp = plotHeight + lineHeightOf(12.sp) + 8.dp

/**
 * Where someone went: a plain line, true to shape, on nothing (a map would tell a map service). A filled dot marks the
 * start, a ring the end.
 */
@Composable
fun RouteLine(route: List<List<Double>>, color: Color, startColor: Color, description: String, modifier: Modifier = Modifier) {
    val card = MaterialTheme.colorScheme.surfaceContainerLow
    val p = rememberGrow(route.size)
    val memo = remember(route) { SizeMemo<RouteShape>() }
    Canvas(modifier.fillMaxWidth().semantics { contentDescription = description }) {
        val pad = 12.dp.toPx()
        if (route.size < 2 || size.width <= 2 * pad || size.height <= 2 * pad) return@Canvas
        val shape = memo.get(size) {
            val points = SeriesMath.project(route, size.width - 2 * pad, size.height - 2 * pad).map { (x, y) -> Offset(x + pad, y + pad) }
            RouteShape(lineThrough(points), points.firstOrNull() ?: Offset.Zero, points.lastOrNull() ?: Offset.Zero)
        }
        clipReveal(p) { drawPath(shape.path, color, style = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        drawCircle(card, 8.dp.toPx(), shape.end)
        drawCircle(color, 5.dp.toPx(), shape.end, style = Stroke(3.dp.toPx()))
        drawCircle(card, 10.dp.toPx(), shape.start)
        drawCircle(startColor, 7.dp.toPx(), shape.start)
    }
}

/**
 * One reading over the length of a workout. Touch or drag to read a moment. [stops] (the value each colour ends at, lowest first)
 * colours the line by height; [flip] puts low values on top, as a pace reads. Gaps stay empty.
 */
@Composable
fun SeriesChart(
    readings: List<SeriesPoint>, spanSec: Int, color: Color, description: String,
    axis: (Double) -> String, readout: (Double) -> String, modifier: Modifier = Modifier,
    stops: List<Pair<Double, Color>> = emptyList(), flip: Boolean = false, trim: Boolean = false, leastRange: Double = 10.0,
    ticks: (Double, Double) -> List<Double> = { from, to -> niceTicks(from, to, 5) },
) {
    if (readings.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val cs = MaterialTheme.colorScheme
    val style = chartText()
    val tip = chartText(13.sp).copy(color = cs.inverseOnSurface)
    val grid = cs.outlineVariant.copy(alpha = .5f)
    val runs = remember(readings, spanSec) {
        val every = (spanSec + DRAWN_POINTS - 1) / DRAWN_POINTS
        SeriesMath.runs(readings).map { SeriesMath.thin(it, every) }
    }
    val points = remember(runs) { runs.flatten() }
    val p = rememberGrow(points)
    val range = remember(points, trim, leastRange) { SeriesMath.range(points, leastRange, trim) }
    val memo = remember(runs, range, flip) { SizeMemo<List<RunShape>>() }
    val (lo, hi) = range
    val names = ticks(lo, hi).map { v -> v to measurer.measure(axis(v), style) }
    val labelWidth = names.maxOfOrNull { it.second.size.width } ?: 0
    val textH = lineHeightOf(12.sp)
    val span = spanSec.coerceAtLeast(1)
    var selected by remember(points) { mutableStateOf<SeriesPoint?>(null) }

    Canvas(
        modifier.fillMaxWidth().height(plotHeight + textH + 8.dp).semantics { contentDescription = description }
            .pointerInput(points, span, labelWidth) {
                val left = labelWidth + 8.dp.toPx()
                fun at(x: Float) = nearest(points, (x - left) / (size.width - left) * span)
                detectHorizontalDragGestures(
                    onDragStart = { selected = at(it.x) }, onDragEnd = { selected = null }, onDragCancel = { selected = null },
                ) { change, _ -> selected = at(change.position.x) }
            }
            .pointerInput(points, span, labelWidth) {
                val left = labelWidth + 8.dp.toPx()
                detectTapGestures { o ->
                    val hit = nearest(points, (o.x - left) / (size.width - left) * span)
                    selected = if (selected == hit) null else hit
                }
            },
    ) {
        val left = labelWidth + 8.dp.toPx()
        val top = 6.dp.toPx()
        val bottom = plotHeight.toPx()
        fun x(sec: Int) = left + sec / span.toFloat() * (size.width - left)
        fun y(v: Double): Float {
            val up = ((v - lo) / (hi - lo)).toFloat().let { if (flip) 1 - it else it }
            return bottom - up * (bottom - top)
        }
        names.forEach { (v, tm) ->
            drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
            drawText(tm, topLeft = Offset(0f, (y(v) - tm.size.height / 2).coerceAtLeast(0f)))
        }
        var free = -Float.MAX_VALUE
        SeriesMath.timeTicks(span).forEach { t ->
            val tm = measurer.measure(SeriesMath.timeLabel(t), style)
            val xx = (x(t) - tm.size.width / 2).coerceIn(left, (size.width - tm.size.width).coerceAtLeast(left))
            if (xx >= free) {
                drawText(tm, topLeft = Offset(xx, bottom + 6.dp.toPx()))
                free = xx + tm.size.width + 8.dp.toPx()
            }
        }
        // Solid bands, not a gradient: a gradient on these paths froze the emulator's software renderer.
        val bands = if (stops.size < 2) listOf(Triple(0f, bottom, color)) else stops.mapIndexed { i, (end, c) ->
            val from = if (i == stops.lastIndex) 0f else y(end).coerceIn(0f, bottom)
            val to = if (i == 0) bottom else y(stops[i - 1].first).coerceIn(0f, bottom)
            Triple(from, to, c)
        }.filter { (from, to, _) -> to > from }
        val shapes = memo.get(Triple(size, left, span)) {
            runs.map { run ->
                val dots = run.map { Offset(x(it.sec), y(it.value)) }
                if (dots.size == 1) RunShape(null, null, dots[0]) else RunShape(
                    lineThrough(dots),
                    lineThrough(dots + Offset(dots.last().x, bottom) + Offset(dots.first().x, bottom)).apply { close() },
                    dots[0],
                )
            }
        }
        clipRect(0f, 0f, size.width, bottom) {
            clipReveal(p) {
                bands.forEach { (from, to, c) ->
                    clipRect(0f, from, size.width, to) {
                        shapes.forEach { s ->
                            if (s.line == null || s.fill == null) drawCircle(c, 1.5.dp.toPx(), s.dot) else {
                                drawPath(s.fill, c, alpha = .16f)
                                drawPath(s.line, c, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                    }
                }
            }
        }
        selected?.let { s ->
            val at = Offset(x(s.sec), y(s.value).coerceIn(top, bottom))
            drawLine(cs.onSurfaceVariant.copy(alpha = .5f), Offset(at.x, top), Offset(at.x, bottom), 1.dp.toPx())
            drawCircle(cs.surface, 6.dp.toPx(), at)
            val here = if (stops.size < 2) color else (stops.firstOrNull { s.value <= it.first } ?: stops.last()).second
            drawCircle(here, 4.dp.toPx(), at)
            val tm = measurer.measure("${SeriesMath.clock(s.sec)}  ·  ${readout(s.value)}", tip)
            val padX = 10.dp.toPx(); val padY = 6.dp.toPx()
            val w = tm.size.width + padX * 2; val h = tm.size.height + padY * 2
            val bx = (at.x - w / 2).coerceIn(0f, (size.width - w).coerceAtLeast(0f))
            val by = (at.y - h - 12.dp.toPx()).let { if (it >= 0f) it else at.y + 12.dp.toPx() }
            drawRoundRect(cs.inverseSurface, Offset(bx, by), Size(w, h), CornerRadius(10.dp.toPx()))
            drawText(tm, topLeft = Offset(bx + padX, by + padY))
        }
    }
}

private fun nearest(points: List<SeriesPoint>, sec: Float): SeriesPoint? = points.minByOrNull { abs(it.sec - sec) }
