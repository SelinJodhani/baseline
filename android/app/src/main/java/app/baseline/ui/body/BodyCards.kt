package app.baseline.ui.body

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.baseline.Model
import app.baseline.data.showNumbers
import app.baseline.labs.BodyStory
import app.baseline.labs.LabDates
import app.baseline.ui.charts.BandSpark
import app.baseline.ui.charts.ChartLine
import app.baseline.ui.charts.LabDots
import app.baseline.ui.charts.TwoLineChart
import app.baseline.ui.common.CardGrid
import app.baseline.ui.common.Chevron
import app.baseline.ui.common.CompareCard
import app.baseline.ui.common.SectionCard
import app.baseline.ui.common.SectionHeading
import app.baseline.ui.common.ValueText
import app.baseline.ui.story.Metric
import app.baseline.ui.story.now
import app.baseline.ui.story.rollingNormal
import app.baseline.ui.story.spec
import app.baseline.ui.story.values
import app.baseline.ui.theme.Brand
import app.baseline.ui.theme.Numeric
import app.baseline.ui.today.SignalCard
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun one(v: Double) = "%.1f".format(v)

/** Weight, muscle and body fat from the latest scan, and how muscle and fat moved over all of them. */
@Composable
internal fun CompositionCard(c: BodyStory.Composition, onClick: () -> Unit) {
    val h = Brand.health
    SectionCard(onClick = onClick) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        val columns = mutableListOf<@Composable (Modifier) -> Unit>()
        c.latest.weightKg?.let { v -> columns.add { mod -> Measure("Weight", null, v, "kg", c.weightDelta, muted, mod) } }
        c.latest.skeletalMuscleKg?.let { v -> columns.add { mod -> Measure("Muscle", h.hrv, v, "kg", c.muscleDelta, if ((c.muscleDelta ?: 0.0) > 0) h.good else muted, mod) } }
        c.latest.percentBodyFat?.let { v -> columns.add { mod -> Measure("Body fat", h.steps, v, "%", c.fatPctDelta, if ((c.fatPctDelta ?: 0.0) < 0) h.good else muted, mod) } }
        when {
            columns.isEmpty() -> Text("Your latest scan has no weight, muscle or body fat.", style = MaterialTheme.typography.bodyLarge, color = muted)
            // Very large text: one under the other, so nothing is squeezed.
            LocalDensity.current.fontScale > 1.4f -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { columns.forEach { it(Modifier) } }
            else -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { columns.forEach { it(Modifier.weight(1f)) } }
        }
        val scans = c.scans.filter { it.percentBodyFat != null || it.skeletalMuscleKg != null }
        val fat = scans.map { it.percentBodyFat }
        val muscle = scans.map { it.skeletalMuscleKg }
        if (fat.count { it != null } >= 2 || muscle.count { it != null } >= 2) {
            Spacer(Modifier.height(12.dp))
            val first = scans.first().localDate; val last = scans.last().localDate
            val format = DateTimeFormatter.ofPattern(if (first.plusMonths(11).isBefore(last)) "MMM yy" else "MMM", Locale.getDefault())
            fun path(name: String, v: List<Double?>, unit: String) = v.filterNotNull().takeIf { it.size >= 2 }?.let { "$name from ${one(it.first())} to ${one(it.last())} $unit" }
            TwoLineChart(
                scans.map { it.localDate.toEpochDay() }, scans.map { it.localDate.format(format) },
                ChartLine(fat, h.steps, 2.0) { "${one(it)}%" }, ChartLine(muscle, h.hrv, 1.0) { "${one(it)} kg" },
                listOfNotNull(path("Body fat", fat, "percent"), path("Muscle", muscle, "kg")).joinToString(". ") +
                    ". ${scans.size} scans, ${LabDates.pretty(first)} to ${LabDates.pretty(last)}.",
            )
        }
    }
}

@Composable
private fun Measure(label: String, dot: Color?, value: Double, unit: String, delta: Double?, deltaColor: Color, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(6.dp))
            }
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ValueText(one(value), unit, style = MaterialTheme.typography.headlineMedium.merge(Numeric))
        if (delta != null) {
            val text = BodyStory.signed(delta, unit)
            Text(text, style = MaterialTheme.typography.bodySmall.merge(Numeric), color = if (text == "no change") MaterialTheme.colorScheme.onSurfaceVariant else deltaColor)
        }
    }
}

/** Without a scan: the weigh-ins the app already has. */
@Composable
internal fun WeightCard(m: Model, onClick: () -> Unit) {
    val sp = spec(Metric.Weight, Brand.health)
    val n = now(m, Metric.Weight, sp)
    val trend = m.insights.weightTrend.takeLast(30).map { it.second }
    SectionCard(onClick = onClick) {
        Text("Weight", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ValueText(n.value, n.unit, style = MaterialTheme.typography.headlineMedium.merge(Numeric))
        if (n.status.isNotBlank()) Text(n.status, style = MaterialTheme.typography.bodySmall.merge(Numeric), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (trend.size >= 2) {
            Spacer(Modifier.height(12.dp))
            BandSpark(trend, sp.color, null, "Weight trend over your last ${trend.size} weigh-ins, from ${one(trend.first())} to ${one(trend.last())} kg", height = 72.dp)
        }
    }
}

/** Every latest lab result as a dot, and the ones outside their range by name. */
@Composable
internal fun LabsCard(l: BodyStory.Labs, onClick: () -> Unit) {
    val amber = Brand.health.fair
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(l.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Chevron()
        }
        LabDots(l.dots, "${l.title}. ${l.sentence}", Modifier.padding(top = 16.dp, bottom = 14.dp))
        Text(
            buildAnnotatedString {
                l.parts.forEach { (text, out) -> if (out) withStyle(SpanStyle(color = amber, fontWeight = FontWeight.Medium)) { append(text) } else append(text) }
            },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun BodyComparisons(m: Model, onMetric: (Metric) -> Unit) {
    Column {
        SectionHeading("Compared with your normal")
        Spacer(Modifier.height(8.dp))
        CardGrid(
            listOf<@Composable (Modifier) -> Unit>(
                { mod -> SignalCard(m, Metric.Hrv, m.insights.hrv, mod, onMetric) },
                { mod -> SignalCard(m, Metric.RestingHr, m.insights.rhr, mod, onMetric) },
                // Zepp gives the night a score out of 100, not a percentage of oxygen, so it isn't shown as one.
                { mod -> SeriesCard(m, Metric.Spo2, "score", mod, onMetric) },
                { mod -> SeriesCard(m, Metric.Stress, "", mod, onMetric) },
            ),
        )
    }
}

/** The same card for a measure without its own baseline: the band is the last four weeks' average, give or take one SD. */
@Composable
private fun SeriesCard(m: Model, metric: Metric, unit: String, modifier: Modifier, onMetric: (Metric) -> Unit) {
    val sp = spec(metric, Brand.health)
    val n = now(m, metric, sp)
    val daily = remember(m, metric) { values(m, metric, 28) }
    val band = remember(daily) { rollingNormal(daily, 28).lastOrNull() }
    val recent = daily.takeLast(14)
    val has = n.value != "—"
    val numbers = m.settings.showNumbers()
    CompareCard(
        metric.label, if (!has) "No reading" else if (numbers) n.value else n.status, if (has) unit else "", modifier,
        words = !numbers || !has, onClick = { onMetric(metric) },
    ) {
        if (recent.any { it != null }) BandSpark(
            recent, sp.color, band,
            "${metric.label}, last 14 days. " + when {
                band == null -> "Your normal range isn't known yet."
                numbers -> "Your normal is ${sp.format(band.start)} to ${sp.format(band.endInclusive)}. ${n.status}."
                else -> "${n.status}."
            },
        )
    }
}
