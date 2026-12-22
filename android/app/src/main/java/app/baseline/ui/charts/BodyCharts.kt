package app.baseline.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.baseline.labs.BodyStory
import app.baseline.ui.theme.Brand
import kotlin.math.max

/** One line of [TwoLineChart]. [minSpan] keeps a tiny change from looking like a big one. */
class ChartLine(val values: List<Double?>, val color: Color, val minSpan: Double, val format: (Double) -> String)

/**
 * Two measures over the same dates, one above the other and each on its own scale, so both read at a glance. Points sit
 * at their real distance in time ([days], any origin). The first value of each line is written out.
 */
@Composable
fun TwoLineChart(days: List<Long>, labels: List<String>, upper: ChartLine, lower: ChartLine, description: String, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = chartText(13.sp)
    val textH = lineHeightOf(13.sp)
    val p = rememberGrow(days.hashCode())
    Canvas(modifier.fillMaxWidth().height(92.dp + textH * 3).semantics { contentDescription = description }) {
        if (days.isEmpty()) return@Canvas
        val pad = 6.dp.toPx()
        val text = textH.toPx()
        val span = (days.last() - days.first()).coerceAtLeast(1).toFloat()
        fun x(i: Int) = pad + (days[i] - days.first()) / span * (size.width - 2 * pad)
        val plot = size.height - text - 4.dp.toPx()
        val half = plot / 2
        listOf(upper, lower).forEachIndexed { k, line ->
            val known = line.values.mapIndexedNotNull { i, v -> v?.let { i to it } }
            if (known.isEmpty()) return@forEachIndexed
            val lo = known.minOf { it.second }; val hi = known.maxOf { it.second }
            val range = max(hi - lo, line.minSpan)
            val mid = (hi + lo) / 2
            // Room above the first point for its value.
            val top = k * half + text + pad; val bottom = (k + 1) * half - pad
            fun y(v: Double) = ((top + bottom) / 2 - (v - mid) / range * (bottom - top)).toFloat()
            val pts = known.map { (i, v) -> Offset(x(i), y(v)) }
            clipReveal(p) {
                if (pts.size > 1) {
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (i in 1 until pts.size) {
                            val a = pts[i - 1]; val b = pts[i]; val m = (a.x + b.x) / 2
                            cubicTo(m, a.y, m, b.y, b.x, b.y)
                        }
                    }
                    drawPath(path, line.color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                }
                pts.forEachIndexed { i, o -> drawCircle(line.color, (if (i == pts.lastIndex) 6.dp else 3.5.dp).toPx(), o) }
            }
            if (pts.size > 1) drawText(measurer.measure(line.format(known[0].second), style), topLeft = Offset(pts[0].x, pts[0].y - text - 4.dp.toPx()))
        }
        // The first and last dates always show; the ones between only where they fit.
        val ty = plot + 4.dp.toPx()
        val first = measurer.measure(labels.first(), style)
        drawText(first, topLeft = Offset(0f, ty))
        if (labels.size > 1 && labels.last() != labels.first()) {
            val last = measurer.measure(labels.last(), style)
            val lastX = size.width - last.size.width
            drawText(last, topLeft = Offset(lastX, ty))
            val space = 12.dp.toPx()
            var used = first.size.width + space
            var before = labels.first()
            for (i in 1 until labels.lastIndex) {
                if (labels[i] == before || labels[i] == labels.last()) continue
                val tm = measurer.measure(labels[i], style)
                val xx = x(i) - tm.size.width / 2
                if (xx < used || xx + tm.size.width + space > lastX) continue
                drawText(tm, topLeft = Offset(xx, ty))
                used = xx + tm.size.width + space; before = labels[i]
            }
        }
    }
}

/** One dot a lab result: quiet green inside its range, solid amber outside, an empty ring when the lab gave no range. */
@Composable
fun LabDots(dots: List<BodyStory.Dot>, description: String, modifier: Modifier = Modifier) {
    val h = Brand.health
    val none = MaterialTheme.colorScheme.outlineVariant
    val perRow = 19
    Column(modifier.fillMaxWidth().semantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        dots.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { d ->
                    val dot = Modifier.weight(1f).aspectRatio(1f).clip(CircleShape)
                    Box(
                        when (d) {
                            BodyStory.Dot.InRange -> dot.background(h.good.copy(alpha = .45f))
                            BodyStory.Dot.Out -> dot.background(h.fair)
                            BodyStory.Dot.NoRange -> dot.border(1.5.dp, none, CircleShape)
                        },
                    )
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
