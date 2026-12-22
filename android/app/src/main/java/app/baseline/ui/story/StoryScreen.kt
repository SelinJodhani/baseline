package app.baseline.ui.story

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.baseline.Model
import app.baseline.ai.MetricAiCard
import app.baseline.ui.charts.ChartLabels
import app.baseline.ui.charts.IntradayChart
import app.baseline.ui.charts.TrendChart
import app.baseline.ui.common.BackArrow
import app.baseline.ui.common.CardHeader
import app.baseline.ui.common.Chevron
import app.baseline.ui.common.Fmt
import app.baseline.ui.common.Group
import app.baseline.ui.common.GroupItem
import app.baseline.ui.common.PeriodSelector
import app.baseline.ui.common.SectionCard
import app.baseline.ui.common.SectionLabel
import app.baseline.ui.common.Space
import app.baseline.ui.common.StatusBarScrim
import app.baseline.ui.common.TintIcon
import app.baseline.ui.theme.Brand
import app.baseline.ui.theme.HealthColors
import app.baseline.ui.theme.Numeric
import app.baseline.ui.theme.lead
import kotlin.math.abs
import kotlin.math.roundToInt

private val ranges = listOf(14 to "2W", 30 to "1M", 90 to "3M", 180 to "6M", 365 to "1Y")

/** One metric: the number, what it says about you, its history, and what to know about it. */
@Composable
fun StoryScreen(m: Model, metric: Metric, onBack: () -> Unit, onOpenSettings: () -> Unit = {}) {
    val h = Brand.health
    val cs = MaterialTheme.colorScheme
    val sp = spec(metric, h)
    val story = storyOf(metric)
    val n = now(m, metric, sp)
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var rangeIdx by rememberSaveable(metric) { mutableIntStateOf(1) }
    val days = ranges[rangeIdx].first
    val setup = remember(m, metric, days) { chartSetup(m, metric, days, sp, h) }
    var guide by rememberSaveable(metric) { mutableStateOf(false) }
    var open by rememberSaveable(metric) { mutableIntStateOf(-1) }

    Surface(Modifier.fillMaxSize(), color = cs.surface) {
      Box(Modifier.fillMaxSize()) { // Surface would stretch the status-bar scrim over the whole page
        LazyColumn(
            contentPadding = PaddingValues(start = Space.page, end = Space.page, top = top + 8.dp, bottom = bottom + 32.dp),
            verticalArrangement = Arrangement.spacedBy(Space.gap),
        ) {
            item {
                Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp)) {
                    BackArrow(onBack)
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        TintIcon(iconOf(metric), sp.color)
                        Spacer(Modifier.width(12.dp))
                        Text(metric.label, style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp), modifier = Modifier.semantics { heading() })
                    }
                    Text(
                        buildAnnotatedString {
                            append(n.value)
                            if (n.unit.isNotBlank()) withStyle(SpanStyle(fontSize = 20.sp, color = cs.outline, letterSpacing = 0.sp)) { append(" ${n.unit}") }
                        },
                        style = MaterialTheme.typography.displayLarge.merge(Numeric), modifier = Modifier.padding(top = 8.dp),
                    )
                    val text = pageLead(metric, n, takeaway(m, metric, sp))
                    val good = goodPhrase(text)
                    Text(
                        buildAnnotatedString {
                            append(text)
                            if (good != null) addStyle(SpanStyle(color = h.good), good.first, good.last + 1)
                        },
                        style = MaterialTheme.typography.lead, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            item { HistoryCard(metric, setup, days, sp, h, rangeIdx) { rangeIdx = it } }
            if (metric == Metric.RestingHr) item {
                val zone = m.insights.zone
                val from = m.insights.today.atStartOfDay(zone).toEpochSecond()
                val rows = m.data.summary?.hourly?.heartRate.orEmpty()
                if (rows.any { it[0] >= from }) SectionCard {
                    CardHeader("Heart rate today")
                    Spacer(Modifier.height(12.dp))
                    IntradayChart(rows, from, from + 86400, h.heart, { Fmt.hour(it, zone) })
                }
            }
            item {
                Column {
                    SectionLabel("About ${inSentence(metric)}")
                    Spacer(Modifier.height(8.dp))
                    Group {
                        fun toggle(i: Int) { open = if (open == i) -1 else i }
                        AboutRow("Why it matters", story.tagline, Icons.Rounded.Lightbulb, 0, open == 0, { toggle(0) }) { Body(story.why) }
                        AboutRow("What to look for", story.lookFor.first(), Icons.Rounded.Visibility, 1, open == 1, { toggle(1) }) { Bullets(story.lookFor) }
                        AboutRow("How to improve", story.improve.first(), Icons.AutoMirrored.Rounded.TrendingUp, 2, open == 2, { toggle(2) }) { Bullets(story.improve, numbered = true) }
                        GroupItem(
                            "How to read the chart", 3, ABOUT_ROWS, supporting = "What the number and each mark mean",
                            icon = Icons.AutoMirrored.Rounded.HelpOutline, onClick = { guide = true }, trailing = { Chevron() },
                        )
                    }
                }
            }
            item { MetricAiCard(m, metric, sp, onOpenSettings) }
            item {
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Icon(Icons.Rounded.Straighten, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(story.reliability.label, style = MaterialTheme.typography.labelLarge)
                        Text(story.measured, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }
        }
        StatusBarScrim()
      }
    }
    if (guide) ChartGuideSheet(m, metric, sp, setup, currentValue(m, metric), onDismiss = { guide = false })
}

private const val ABOUT_ROWS = 4

private fun iconOf(metric: Metric): ImageVector = when (metric) {
    Metric.Readiness -> Icons.Rounded.Bolt
    Metric.Hrv -> Icons.Rounded.MonitorHeart
    Metric.RestingHr -> Icons.Rounded.Favorite
    Metric.Breathing -> Icons.Rounded.Air
    Metric.Sleep -> Icons.Rounded.Bedtime
    Metric.Consistency -> Icons.Rounded.Schedule
    Metric.Steps -> Icons.Rounded.DirectionsWalk
    Metric.Active -> Icons.Rounded.Whatshot
    Metric.Vo2 -> Icons.Rounded.Speed
    Metric.Load -> Icons.Rounded.ShowChart
    Metric.Stress -> Icons.Rounded.Psychology
    Metric.Spo2 -> Icons.Rounded.WaterDrop
    Metric.Weight -> Icons.Rounded.MonitorWeight
    Metric.Signals -> Icons.Rounded.Sensors
    Metric.HrvTrend -> Icons.Rounded.Timeline
    Metric.HrDip -> Icons.Rounded.FavoriteBorder
    Metric.SleepNeed -> Icons.Rounded.Hotel
    Metric.SleepTiming -> Icons.Rounded.NightsStay
    Metric.Zones -> Icons.Rounded.BarChart
    Metric.Movement -> Icons.Rounded.DirectionsRun
}

private fun periodName(days: Int) = when (days) { 365 -> "year"; 180 -> "6 months"; 90 -> "3 months"; 30 -> "month"; else -> "2 weeks" }

/** Metrics read overnight count nights; the rest count days. */
private val nightly = setOf(
    Metric.Hrv, Metric.RestingHr, Metric.Breathing, Metric.Sleep, Metric.Spo2, Metric.Signals, Metric.HrvTrend, Metric.HrDip, Metric.SleepNeed, Metric.SleepTiming,
)

/** The chart with its period, your normal, four numbers and the period selector. */
@Composable
private fun HistoryCard(metric: Metric, setup: ChartSetup, days: Int, sp: Spec, h: HealthColors, range: Int, onRange: (Int) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val dates = setup.dates
    val df = displayFormat(metric, sp)
    val since = if (setup.trimmed) "Since ${Fmt.dayMonth(dates.first())}" else "Last ${periodName(days)}"
    val normal = setup.normalNow ?: setup.band
    val normalText = normal?.let { "Your normal is ${df(it.start)} to ${df(it.endInclusive)}" }
    SectionCard {
        CardHeader(since, trailing = normalText)
        val tColor = setup.trend?.let { t ->
            when (t.good) {
                true -> h.good
                false -> if (sp.color == h.fair || sp.color == h.steps) h.low else h.fair // stay distinct from amber bars
                null -> if (sp.bars) MaterialTheme.colorScheme.onSurface else sp.color
            }
        }
        setup.trend?.let { t -> TrendHeadline(metric, t, sp, if (setup.trimmed) "since ${Fmt.dayMonth(dates.first())}" else "over the last ${periodName(days)}", tColor ?: sp.color) }
        Spacer(Modifier.height(12.dp))
        val bevel = setup.rolling != null
        val st = setup.stats()
        val summary = listOfNotNull(
            "${metric.label}, ${since.replaceFirstChar { it.lowercase() }}",
            st.avg?.let { "average ${df(it)}, lowest ${st.low?.let(df)}, highest ${st.high?.let(df)}" } ?: "no readings", normalText,
        ).joinToString(". ")
        TrendChart(
            values = setup.values, color = sp.color, trendColor = tColor,
            labels = ChartLabels(dates.map { if (dates.size <= 14 && !setup.weekly && setup.bucketDays == 1) "${Fmt.weekday(it)}\n${it.dayOfMonth}" else if (setup.bucketDays >= 30) Fmt.monthShort(it) else Fmt.dayMonth(it) }, sp.format),
            modifier = Modifier.semantics { contentDescription = summary },
            average = setup.average, band = setup.band, bandLabel = null,
            goal = setup.goal, goalLabel = setup.goalLabel, zones = setup.zones, bars = sp.bars && !bevel,
            zeroBased = sp.bars && !bevel,
            tooltip = { i -> setup.tooltip(i, sp, metric) },
            rollingBand = setup.rolling,
            dotColors = setup.position?.map { pos -> outsideColor(sp, h).takeIf { isWorse(pos, sp) } },
        )
        if (st.withData >= 2 && metric != Metric.SleepTiming) {
            Spacer(Modifier.height(14.dp))
            val counted = when { setup.weekly -> "Weeks"; setup.bucketDays > 1 -> "Points"; metric in nightly -> "Nights"; else -> "Days" }
            val stats = listOf(
                "Average" to st.avg?.let(df), "Low" to st.low?.let(df), "High" to st.high?.let(df),
                counted to if (st.withData == st.total) "${st.total}" else "${st.withData} of ${st.total}",
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                stats.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.bodySmall, color = muted)
                        val v = value ?: "—"
                        Text(v, style = (if (v.length <= 5) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium).merge(Numeric))
                    }
                }
            }
        }
        setup.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(top = 10.dp)) }
        Spacer(Modifier.height(16.dp))
        PeriodSelector(ranges.map { it.second }, range, onRange)
        if (setup.rows.isNotEmpty() && days >= 90) {
            Spacer(Modifier.height(20.dp))
            TrendTable(metric, setup.rows, sp)
        }
    }
}

/** Where the period is heading, in the metric's own terms, coloured by whether that's good for you. */
@Composable
private fun TrendHeadline(metric: Metric, t: TrendInfo, sp: Spec, period: String, tint: Color) {
    val unit = if (sp.unit.isBlank() || sp.unit == "off") "" else " ${sp.unit}"
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
        Icon(
            when { t.steady -> Icons.AutoMirrored.Rounded.TrendingFlat; t.delta > 0 -> Icons.AutoMirrored.Rounded.TrendingUp; else -> Icons.AutoMirrored.Rounded.TrendingDown },
            null, tint = tint, modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(if (t.steady) "Steady $period" else "${trendPhrase(metric, t, sp)} $period", style = MaterialTheme.typography.titleMedium, color = tint)
            Text(
                if (t.steady) "Trend around ${sp.format(t.to)}$unit" else "Trend from ${sp.format(t.from)} to ${sp.format(t.to)}$unit",
                style = MaterialTheme.typography.bodySmall.merge(Numeric), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Outside your normal on the side that isn't good for you. */
internal fun isWorse(pos: Int, sp: Spec): Boolean = pos != 0 && sp.higherIsBetter != null && (pos > 0) != sp.higherIsBetter

/** Amber, or coral where the line itself is already amber or orange. */
internal fun outsideColor(sp: Spec, h: HealthColors): Color = if (sp.color == h.steps || sp.color == h.fair || sp.color == h.stress) h.low else h.fair

/** Change of the recent average over 7, 14, 30 and 90 days; grey when it's within the noise. */
@Composable
private fun TrendTable(metric: Metric, rows: List<TrendRow>, sp: Spec) {
    val h = Brand.health
    val df = displayFormat(metric, sp)
    val unit = if (sp.unit.isBlank() || sp.unit == "off" || metric == Metric.SleepTiming || metric == Metric.Sleep || metric == Metric.SleepNeed) "" else " ${sp.unit}"
    Text("How your average moved", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    rows.forEachIndexed { i, r ->
        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${r.days} days", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            val c = when (r.good) { true -> h.good; false -> h.fair; null -> MaterialTheme.colorScheme.onSurfaceVariant }
            Icon(
                when { !r.significant -> Icons.AutoMirrored.Rounded.TrendingFlat; r.delta > 0 -> Icons.AutoMirrored.Rounded.TrendingUp; else -> Icons.AutoMirrored.Rounded.TrendingDown },
                null, tint = c, modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            val amount = if (metric == Metric.SleepTiming) "${(abs(r.delta) * 60).roundToInt()} min ${if (r.delta > 0) "later" else "earlier"}"
                else "${if (r.delta >= 0) "+" else "−"}${df(abs(r.delta))}$unit"
            Text(amount, style = MaterialTheme.typography.titleSmall.merge(Numeric), color = c)
        }
    }
    Text(
        "Your recent average (last 7, 14 or 30 days) against the same stretch that many days earlier. Grey means the change is within your usual day to day swing.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
    )
}

/** The change in the metric's own terms: minutes for clock times, points for scores, % for real quantities. */
private fun trendPhrase(metric: Metric, t: TrendInfo, sp: Spec): String {
    val up = t.delta > 0
    val d = abs(t.delta)
    return when (metric) {
        Metric.SleepTiming -> (d * 60).roundToInt().let { m -> if (m < 60) "$m min" else app.baseline.insight.InsightEngine.fmtDuration(m) } + if (up) " later" else " earlier"
        Metric.Readiness, Metric.Consistency, Metric.Stress, Metric.Spo2 -> "${sp.format(d)} points ${if (up) "higher" else "lower"}"
        Metric.Vo2 -> "${sp.format(d)} ${if (up) "higher" else "lower"}"
        Metric.SleepNeed -> "Shortfall ${if (up) "up" else "down"} ${sp.format(d)} h"
        Metric.Signals -> "${sp.format(d)} ${if (up) "more" else "fewer"} signals off"
        else -> t.pct?.let { "${"%.0f".format(abs(it))}% ${if (up) "higher" else "lower"}" } ?: "${if (up) "Up" else "Down"} ${sp.format(d)}"
    }
}

/** A row that opens in place. The short line steps aside for the full text. */
@Composable
private fun AboutRow(title: String, short: String, icon: ImageVector, index: Int, open: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    GroupItem(
        title, index, ABOUT_ROWS, supporting = if (open) null else short, icon = icon, onClick = onToggle,
        trailing = { Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "Collapse" else "Expand", tint = MaterialTheme.colorScheme.outline) },
        below = { AnimatedVisibility(visible = open) { Box(Modifier.padding(top = 10.dp, bottom = 8.dp)) { content() } } },
    )
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)

@Composable
private fun Bullets(items: List<String>, numbered: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEachIndexed { i, t ->
            Row(verticalAlignment = Alignment.Top) {
                if (numbered) Text("${i + 1}", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium).merge(Numeric), color = cs.primary, modifier = Modifier.width(24.dp))
                else Box(Modifier.width(24.dp).padding(top = 9.dp)) { Box(Modifier.size(6.dp).clip(CircleShape).background(cs.primary)) }
                Text(t, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
