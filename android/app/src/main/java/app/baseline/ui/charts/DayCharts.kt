package app.baseline.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.baseline.ui.theme.AppFontFamily
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

/** Labelled charts of a night or a run of days. Text is measured, so heights grow with the font size. */

@Composable
internal fun chartText(size: TextUnit = 12.sp) = TextStyle(fontFamily = AppFontFamily, fontSize = size, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun lineHeightOf(size: TextUnit): Dp = with(LocalDensity.current) { size.toDp() } * 1.35f

/** The dotted reference line every bar chart uses for its goal. */
internal fun DrawScope.goalLine(y: Float, color: Color) = drawLine(
    color, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), cap = StrokeCap.Round,
    pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx())),
)

/** The whole night: named lanes, hours along the bottom, and a dashed marker where heart rate was lowest ([low], epoch seconds). */
@Composable
fun NightChart(
    stages: List<Triple<Long, Long, String>>, colors: Map<String, Color>, timeLabel: (Long) -> String, zone: ZoneId,
    low: Long?, lowColor: Color, description: String, modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val style = chartText(13.sp)
    val p = rememberGrow(stages.size)
    val blocks = remember(stages) { smoothStages(stages) }
    val textH = lineHeightOf(13.sp)
    val pitch = max(32f, textH.value + 6f).dp
    Canvas(modifier.fillMaxWidth().height(pitch * 4 + textH + 8.dp).semantics { contentDescription = description }) {
        if (blocks.isEmpty()) return@Canvas
        val names = listOf("Awake", "REM", "Light", "Deep").map { measurer.measure(it, style) }
        val left = names.maxOf { it.size.width } + 12.dp.toPx()
        val lane = pitch.toPx(); val h = 20.dp.toPx()
        val t0 = blocks.first().first; val t1 = blocks.last().second
        val span = (t1 - t0).coerceAtLeast(1).toFloat()
        val w = size.width - left
        fun x(t: Long) = left + (t - t0) / span * w
        names.forEachIndexed { i, tm -> drawText(tm, topLeft = Offset(0f, i * lane + (lane - tm.size.height) / 2)) }
        clipReveal(p) {
            blocks.forEach { (a, b, stage) ->
                val i = stageLanes.indexOf(stage)
                if (i < 0) return@forEach
                val bw = (x(b) - x(a) - 1.5.dp.toPx()).coerceAtLeast(3.dp.toPx())
                drawRoundRect(colors[stage] ?: Color.Gray, Offset(x(a).coerceAtMost(size.width - bw), i * lane + (lane - h) / 2), Size(bw, h), CornerRadius(min(6.dp.toPx(), bw / 2)))
            }
        }
        if (low != null && low in t0..t1) {
            val r = 4.dp.toPx()
            drawLine(
                lowColor, Offset(x(low), r * 2), Offset(x(low), lane * 4), 1.5.dp.toPx(), cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx())),
            )
            drawCircle(lowColor, r, Offset(x(low), r))
        }
        // Round hours, as many as fit beside each other.
        val hourW = measurer.measure("12 AM", style).size.width + 12.dp.toPx()
        val step = listOf(1, 2, 3, 4).firstOrNull { span / 3600f / it * hourW <= w } ?: 6
        val off = zone.rules.getOffset(Instant.ofEpochSecond(t0)).totalSeconds
        var t = ((t0 + off) / 3600 + 1) * 3600 - off
        while (t < t1) {
            if (((t + off) / 3600) % step == 0L) {
                val tm = measurer.measure(timeLabel(t), style)
                val xx = x(t) - tm.size.width / 2
                if (xx >= left - 6.dp.toPx() && xx + tm.size.width <= size.width) drawText(tm, topLeft = Offset(xx, lane * 4 + 4.dp.toPx()))
            }
            t += 3600
        }
    }
}

/** One bar a day with a dotted goal line; days that missed it step back. A day without data keeps its place with a dot. */
@Composable
fun GoalBars(
    values: List<Double?>, goal: Double?, labels: List<String>, color: Color, description: String,
    modifier: Modifier = Modifier, height: Dp = 112.dp,
) {
    val measurer = rememberTextMeasurer()
    val cs = MaterialTheme.colorScheme
    val style = chartText()
    val goalColor = cs.onSurface; val none = cs.outlineVariant
    val p = rememberGrow(values.hashCode())
    val textH = lineHeightOf(12.sp)
    Canvas(modifier.fillMaxWidth().height(height + textH + 6.dp).semantics { contentDescription = description }) {
        if (values.isEmpty()) return@Canvas
        val plot = height.toPx()
        val hi = max(values.filterNotNull().maxOrNull() ?: 0.0, goal ?: 0.0).coerceAtLeast(1e-6) * 1.05
        val slot = size.width / values.size
        val gap = min(6.dp.toPx(), slot * .28f)
        values.forEachIndexed { i, v ->
            if (v == null) drawCircle(none, 2.dp.toPx(), Offset(i * slot + slot / 2, plot - 2.dp.toPx()))
            else {
                val h = (v / hi * plot * p).toFloat().coerceAtLeast(2f)
                val w = slot - gap
                drawRoundRect(
                    color.copy(alpha = if (goal == null || v >= goal) 1f else .45f), Offset(i * slot + gap / 2, plot - h), Size(w, h),
                    CornerRadius(min(5.dp.toPx(), min(w, h) / 2)),
                )
            }
            labels.getOrNull(i)?.let {
                val tm = measurer.measure(it, style)
                drawText(tm, topLeft = Offset(i * slot + (slot - tm.size.width) / 2, plot + 4.dp.toPx()))
            }
        }
        if (goal != null) goalLine((plot - goal / hi * plot).toFloat(), goalColor)
    }
}

/**
 * Bed to wake as one capsule a night, later further down, with a dotted line at the bedtime to aim for. Minutes count
 * from 6 PM; a night without data leaves its place empty.
 */
@Composable
fun RhythmBars(
    nights: List<Pair<Float, Float>?>, target: Float?, labels: List<String>, color: Color, description: String, modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val style = chartText()
    val line = MaterialTheme.colorScheme.onSurface
    val p = rememberGrow(nights.hashCode())
    val textH = lineHeightOf(12.sp)
    Canvas(modifier.fillMaxWidth().height(100.dp + textH + 6.dp).semantics { contentDescription = description }) {
        val known = nights.filterNotNull()
        if (known.isEmpty()) return@Canvas
        val plot = 100.dp.toPx(); val pad = 2.dp.toPx()
        val lo = min(known.minOf { it.first }, target ?: Float.MAX_VALUE)
        val span = (known.maxOf { it.second } - lo).coerceAtLeast(1f)
        fun y(min: Float) = pad + (min - lo) / span * (plot - 2 * pad)
        val slot = size.width / nights.size; val w = 12.dp.toPx()
        nights.forEachIndexed { i, n ->
            val cx = i * slot + slot / 2
            if (n != null) drawRoundRect(color, Offset(cx - w / 2, y(n.first)), Size(w, ((y(n.second) - y(n.first)) * p).coerceAtLeast(w)), CornerRadius(w / 2))
            labels.getOrNull(i)?.let {
                val tm = measurer.measure(it, style)
                drawText(tm, topLeft = Offset(cx - tm.size.width / 2, plot + 4.dp.toPx()))
            }
        }
        if (target != null) goalLine(y(target), line)
    }
}
