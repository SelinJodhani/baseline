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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/** Small, single-purpose pictures for cards. Each takes a [description] for screen readers. */

/**
 * Recent readings as a straight line over a band showing the person's own normal range (drawn to the same scale).
 * Days without a reading are bridged only when a neighbour exists on each side; nothing is invented at the ends.
 */
@Composable
fun BandSpark(
    values: List<Double?>, color: Color, band: ClosedFloatingPointRange<Double>?, description: String,
    modifier: Modifier = Modifier, height: Dp = 56.dp,
) {
    val p = rememberGrow(values.hashCode())
    val bandColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = .7f)
    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = description }) {
        val points = values.mapIndexedNotNull { i, v -> v?.let { i to it } }
        if (points.isEmpty()) return@Canvas
        var lo = points.minOf { it.second }; var hi = points.maxOf { it.second }
        band?.let { lo = min(lo, it.start); hi = max(hi, it.endInclusive) }
        val r = 4.5.dp.toPx()
        val span = (hi - lo).coerceAtLeast(1e-6)
        val pad = r + 1.dp.toPx()
        fun x(i: Int) = if (values.size < 2) size.width / 2 else pad + i / (values.size - 1f) * (size.width - 2 * pad)
        fun y(v: Double) = if (hi - lo < 1e-6) size.height / 2 else (pad + (1 - (v - lo) / span) * (size.height - 2 * pad)).toFloat()
        band?.let {
            val top = y(it.endInclusive); val h = (y(it.start) - top).coerceAtLeast(4.dp.toPx())
            drawRoundRect(bandColor, Offset(0f, top), Size(size.width, h), CornerRadius(min(8.dp.toPx(), h / 2)))
        }
        clipReveal(p) {
            if (points.size > 1) {
                val path = Path().apply { points.forEachIndexed { k, (i, v) -> if (k == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) } }
                drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            points.last().let { (i, v) -> drawCircle(color, r, Offset(x(i), y(v))) }
        }
    }
}

internal val stageLanes = listOf("awake", "rem", "light", "deep")

/** The night as blocks in four lanes (awake at the top, deep at the bottom), without labels: a picture for a small card. */
@Composable
fun NightStrip(stages: List<Triple<Long, Long, String>>, colors: Map<String, Color>, description: String, modifier: Modifier = Modifier) {
    val p = rememberGrow(stages.size)
    val blocks = remember(stages) { smoothStages(stages) }
    Canvas(modifier.fillMaxWidth().height(84.dp).semantics { contentDescription = description }) {
        if (blocks.isEmpty()) return@Canvas
        val t0 = blocks.first().first
        val span = (blocks.last().second - t0).coerceAtLeast(1).toFloat()
        val h = 15.dp.toPx(); val pitch = (size.height - h) / (stageLanes.size - 1)
        fun x(t: Long) = (t - t0) / span * size.width
        clipReveal(p) {
            blocks.forEach { (a, b, stage) ->
                val lane = stageLanes.indexOf(stage)
                if (lane < 0) return@forEach
                val w = (x(b) - x(a) - 1.5.dp.toPx()).coerceAtLeast(3.dp.toPx())
                drawRoundRect(colors[stage] ?: Color.Gray, Offset(x(a).coerceAtMost(size.width - w), lane * pitch), Size(w, h), CornerRadius(min(5.dp.toPx(), w / 2)))
            }
        }
    }
}

/** Progress to a goal: a rounded bar on a quiet track. */
@Composable
fun GoalBar(fraction: Float, color: Color, description: String, modifier: Modifier = Modifier) {
    val p = rememberGrow(fraction)
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.fillMaxWidth().height(8.dp).semantics { contentDescription = description }) {
        val corner = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = corner)
        val w = size.width * fraction.coerceIn(0f, 1f) * p
        if (w > 0f) drawRoundRect(color, size = Size(w.coerceAtLeast(size.height), size.height), cornerRadius = corner)
    }
}
