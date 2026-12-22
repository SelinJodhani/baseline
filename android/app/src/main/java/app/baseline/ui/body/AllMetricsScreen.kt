package app.baseline.ui.body

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.baseline.Model
import app.baseline.insight.Level
import app.baseline.labs.ui.OverlayPage
import app.baseline.ui.charts.MiniBars
import app.baseline.ui.charts.Sparkline
import app.baseline.ui.common.Group
import app.baseline.ui.common.GroupItem
import app.baseline.ui.common.SectionLabel
import app.baseline.ui.recap.RecapEntry
import app.baseline.ui.story.Metric
import app.baseline.ui.story.hasData
import app.baseline.ui.story.now
import app.baseline.ui.story.spec
import app.baseline.ui.story.values
import app.baseline.ui.theme.Brand
import app.baseline.ui.theme.Numeric

private val groups = listOf(
    "Recovery" to listOf(Metric.Readiness, Metric.Signals, Metric.Hrv, Metric.HrvTrend, Metric.RestingHr, Metric.HrDip, Metric.Breathing),
    "Sleep" to listOf(Metric.Sleep, Metric.SleepNeed, Metric.Consistency, Metric.SleepTiming, Metric.Spo2),
    "Fitness" to listOf(Metric.Movement, Metric.Vo2, Metric.Active, Metric.Zones, Metric.Steps, Metric.Load),
    "Everyday" to listOf(Metric.Stress, Metric.Weight),
)

/** Every metric with data, the weekly recap, and what the tags show. */
@Composable
fun AllMetricsScreen(m: Model, onBack: () -> Unit, onMetric: (Metric) -> Unit, onRecap: () -> Unit) {
    val available = remember(m) { Metric.entries.filter { hasData(m, it) }.toSet() }
    OverlayPage("All metrics", null, onBack) {
        item { RecapEntry(m, onRecap) }
        groups.forEach { (title, metrics) ->
            val shown = metrics.filter { it in available }
            if (shown.isEmpty()) return@forEach
            item(key = title) {
                Column {
                    SectionLabel(title)
                    Spacer(Modifier.height(8.dp))
                    Group { shown.forEachIndexed { i, metric -> MetricRow(m, metric, i, shown.size) { onMetric(metric) } } }
                }
            }
        }
        item { PatternsSection() }
    }
}

@Composable
private fun MetricRow(m: Model, metric: Metric, index: Int, count: Int, onClick: () -> Unit) {
    val h = Brand.health
    val sp = spec(metric, h)
    val n = now(m, metric, sp)
    // Start at the first reading so a short history fills the sparkline instead of hugging its right edge.
    val trend = remember(m, metric) { values(m, metric, 21).let { v -> v.drop(v.indexOfFirst { it != null }.coerceIn(0, maxOf(0, v.size - 7))) } }
    // With large text the words need the room more than the picture does.
    val picture = LocalDensity.current.fontScale <= 1.2f && metric != Metric.Signals && trend.count { it != null } >= 2
    GroupItem(
        metric.label, index, count, supporting = n.status.ifBlank { null }, onClick = onClick,
        trailing = {
            if (n.level == Level.Fair || n.level == Level.Low) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(h.of(n.level)))
                Spacer(Modifier.width(10.dp))
            }
            if (picture) {
                if (sp.bars) MiniBars(trend.takeLast(14), sp.color, Modifier.width(56.dp).height(28.dp))
                else Sparkline(trend, sp.color, Modifier.width(56.dp).height(28.dp))
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.widthIn(min = 56.dp, max = 112.dp), horizontalAlignment = Alignment.End) {
                Text(n.value, style = MaterialTheme.typography.titleLarge.merge(Numeric), textAlign = TextAlign.End)
                if (n.unit.isNotBlank()) Text(n.unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
            }
        },
    )
}
