package app.baseline.ui.sleep

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.baseline.Model
import app.baseline.insight.DebtTrend
import app.baseline.insight.Headline
import app.baseline.insight.InsightEngine
import app.baseline.insight.NightStory
import app.baseline.ui.charts.Dot
import app.baseline.ui.charts.GoalBars
import app.baseline.ui.charts.NightChart
import app.baseline.ui.charts.RhythmBars
import app.baseline.ui.charts.StackBar
import app.baseline.ui.common.Fmt
import app.baseline.ui.common.Group
import app.baseline.ui.common.GroupItem
import app.baseline.ui.common.RefreshablePage
import app.baseline.ui.common.ScreenTitle
import app.baseline.ui.common.SectionCard
import app.baseline.ui.common.SectionLabel
import app.baseline.ui.common.TintIcon
import app.baseline.ui.story.Metric
import app.baseline.ui.story.hoursDifferent
import app.baseline.ui.theme.Brand
import app.baseline.ui.theme.Numeric
import java.time.Instant
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SleepScreen(m: Model, onRefresh: () -> Unit, onMetric: (Metric) -> Unit) {
    val s = m.insights.sleep
    val h = Brand.health
    val cs = MaterialTheme.colorScheme
    val zone = m.insights.zone
    val e = m.engine
    val mains = e.mainSleeps
    val adv = m.insights.advanced ?: e.advanced.insights
    val last = s.last
    val others = last?.let { NightStory.otherNights(mains, Instant.ofEpochSecond(it.end).atZone(zone).toLocalDate()) }.orEmpty()
    val deep = NightStory.vsUsual(last?.deepMin?.takeIf { it > 0 }, others.map { it.deepMin })
    val rem = NightStory.vsUsual(last?.remMin?.takeIf { it > 0 }, others.map { it.remMin })
    val dip = adv.hrDip?.takeIf { d -> last != null && d.at in last.start..last.end }

    RefreshablePage(m.data.refreshing || m.data.syncing, onRefresh) {
        item {
            val lead = NightStory.lead(s.asleepMin, s.needMin, s.level, deep, rem, s.debt7Min)
            ScreenTitle(
                AnnotatedString(NightStory.title(s.level, deep)),
                lead?.let { accented(it, SpanStyle(color = cs.onSurface, fontWeight = FontWeight.Medium)) }
                    ?: AnnotatedString("Wear your watch to bed. Open the Zepp app in the morning so it syncs."),
            )
        }

        if (last != null) item {
            SectionCard(onClick = { onMetric(Metric.Sleep) }) {
                Row(Modifier.fillMaxWidth()) {
                    Text(Fmt.duration(s.asleepMin), style = MaterialTheme.typography.displayMedium.merge(Numeric), modifier = Modifier.alignByBaseline())
                    Text(
                        "${Fmt.clock(last.start, zone)} to ${Fmt.clock(last.end, zone)}", style = MaterialTheme.typography.bodySmall.merge(Numeric),
                        color = cs.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(start = 12.dp).alignByBaseline(),
                    )
                }
                val stages = last.stageSpans
                val parts = listOf("Deep" to last.deepMin, "Light" to last.lightMin, "REM" to last.remMin, "Awake" to last.awakeMin).mapNotNull { (n, v) -> v?.takeIf { it > 0 }?.let { n to it } }
                if (stages.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    NightChart(
                        stages, mapOf("deep" to h.deep, "light" to h.light, "rem" to h.rem, "awake" to h.awake), { Fmt.hour(it, zone) }, zone,
                        low = dip?.at, lowColor = h.heart,
                        description = "Sleep stages. " + parts.joinToString(", ") { (n, v) -> "$n ${Fmt.duration(v)}" },
                    )
                } else if (parts.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    StackBar(parts.map { (n, v) -> v.toFloat() to when (n) { "Deep" -> h.deep; "Light" -> h.light; "REM" -> h.rem; else -> h.awake } }, height = 14.dp)
                }
                Spacer(Modifier.height(12.dp))
                dip?.let { NightNote("Heart rate at its lowest, ${it.bpm.roundToInt()} bpm at ${Fmt.clock(it.at, zone)}", h.heart) }
                last.lightMin?.takeIf { it > 0 }?.let { NightNote("Light sleep, ${Fmt.duration(it)} in total", h.light) }
            }
        }

        if (last != null) {
            val factors = NightStory.factors(last, others, dip) { Fmt.clock(it, zone) }
            if (factors.isNotEmpty()) item {
                SectionLabel("What made this night")
                Spacer(Modifier.height(8.dp))
                Group {
                    factors.forEachIndexed { i, f ->
                        GroupItem(
                            f.title, i, factors.size, supporting = f.detail,
                            icon = when (f.kind) {
                                NightStory.Kind.Deep -> Icons.Rounded.Bedtime
                                NightStory.Kind.Rem -> Icons.Rounded.Psychology
                                NightStory.Kind.Heart -> Icons.Rounded.Favorite
                                NightStory.Kind.Awake -> Icons.Rounded.Visibility
                            },
                            tint = when (f.good) { true -> h.good; false -> h.fair; null -> null },
                            onClick = if (f.kind == NightStory.Kind.Heart) ({ onMetric(Metric.HrDip) }) else null,
                            trailing = if (f.value.isEmpty()) null else ({ RowValue(f.value) }),
                        )
                    }
                }
            }
        }

        item {
            SectionLabel("Tonight")
            Spacer(Modifier.height(8.dp))
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TintIcon(Icons.Rounded.NightsStay)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        val bed = s.suggestedBedtime
                        Text(if (bed == null) "No bedtime to suggest yet" else "Be in bed by ${InsightEngine.fmtTime(bed)}", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (bed == null) "Baseline needs a few more nights." else "That gives you ${NightStory.hours(s.needMin)} before your usual wake-up.",
                            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            val dates = e.dates(7)
            val nights = dates.map { mains[it] }
            val (title, text) = NightStory.week(s.debt7Min, nights.count { it != null }, s.level)
            SectionLabel("This week")
            Spacer(Modifier.height(8.dp))
            SectionCard(onClick = { onMetric(Metric.Sleep) }) {
                Text(accented(title, SpanStyle(color = h.fair)), style = MaterialTheme.typography.titleLarge.merge(Numeric))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                if (nights.any { it != null }) {
                    Spacer(Modifier.height(16.dp))
                    GoalBars(
                        nights.map { it?.asleepMin?.div(60.0) }, s.needMin / 60.0, dates.map { Fmt.weekday(it) }, h.sleep,
                        "Hours asleep over 7 nights against your need of ${NightStory.hours(s.needMin)}. " +
                            dates.zip(nights).joinToString(", ") { (d, n) -> "${Fmt.weekdayShort(d)} ${n?.let { Fmt.duration(it.asleepMin) } ?: "no data"}" },
                    )
                }
            }
        }

        item {
            val dates = e.dates(7)
            val nights = dates.map { d -> mains[d]?.let { n -> fromSix(n.start, zone).let { a -> a to a + (n.end - n.start) / 60f } } }
            val bed = s.suggestedBedtime
            SectionCard(onClick = { onMetric(Metric.Consistency) }) {
                Text(NightStory.bedtimes(s.bedtimeSdMin), style = MaterialTheme.typography.titleLarge)
                NightStory.drift(adv.timing.socialJetLagMin, s.bedtimeSdMin)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) }
                if (nights.any { it != null }) {
                    Spacer(Modifier.height(18.dp))
                    RhythmBars(
                        nights, bed?.let { ((it.hour * 60 + it.minute - SIX_PM + 1440) % 1440).toFloat() }, dates.map { Fmt.weekday(it) }, h.sleep,
                        "Bedtime to wake-up over 7 nights. " + dates.mapNotNull { d -> mains[d]?.let { "${Fmt.weekdayShort(d)} ${Fmt.clock(it.start, zone)} to ${Fmt.clock(it.end, zone)}" } }.joinToString(", "),
                    )
                    if (bed != null) Text(
                        "The dashed line is tonight's bedtime.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        }

        item {
            val need = adv.need
            val t = adv.timing
            val rows = buildList<@Composable (Int, Int) -> Unit> {
                add { i, n ->
                    val trend = when (need.trend) {
                        DebtTrend.Easing -> "Your shortfall is easing."
                        DebtTrend.Steady -> "Your shortfall is about the same as last week."
                        DebtTrend.Building -> "Your shortfall is building."
                        DebtTrend.Unknown -> if (need.estimated) null else "Baseline estimates it after a few free-day nights."
                    }
                    val from = if (!need.estimated) "From your setting." else
                        "From your free days." + if (abs(need.needMin - s.needMin) >= 20) " Your target in Settings is ${Fmt.duration(s.needMin)}." else ""
                    GroupItem(
                        "Sleep you need", i, n, supporting = listOfNotNull(from, trend).joinToString(" "), icon = Icons.Rounded.HourglassEmpty, tint = h.sleep,
                        onClick = { onMetric(Metric.SleepNeed) }, trailing = { RowValue(Fmt.duration(need.needMin)) },
                    )
                }
                t.midpointMin?.let { mid ->
                    add { i, n ->
                        GroupItem(
                            "Middle of your night", i, n,
                            supporting = t.socialJetLagMin?.let { j -> if (abs(j) < 30) "Same on weekends" else "${NightStory.span(abs(j).roundToInt())} ${if (j > 0) "later" else "earlier"} on free days" },
                            icon = Icons.Rounded.Schedule, tint = h.sleep, onClick = { onMetric(Metric.SleepTiming) },
                            trailing = { RowValue(((mid.roundToInt() % 1440 + 1440) % 1440).let { InsightEngine.fmtTime(LocalTime.of(it / 60, it % 60)) }) },
                        )
                    }
                }
                adv.sri.value?.let { v ->
                    add { i, n ->
                        GroupItem(
                            "Regularity", i, n, supporting = "About ${hoursDifferent(v)} of each day differs from the day before. 83 and up is regular.",
                            icon = Icons.Rounded.Sync, tint = h.sleep, onClick = { onMetric(Metric.Consistency) }, trailing = { RowValue("${v.roundToInt()} / 100") },
                        )
                    }
                }
            }
            SectionLabel("Need and timing")
            Spacer(Modifier.height(8.dp))
            Group { rows.forEachIndexed { i, row -> row(i, rows.size) } }
        }
    }
}

private const val SIX_PM = 18 * 60

/** Minutes after 6 PM, so an evening and the small hours sit on one scale. */
private fun fromSix(epoch: Long, zone: java.time.ZoneId): Float {
    val t = Instant.ofEpochSecond(epoch).atZone(zone)
    return ((t.hour * 60 + t.minute - SIX_PM + 1440) % 1440).toFloat()
}

private fun accented(line: Headline, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(line.before)
    withStyle(style) { append(line.accent) }
    append(line.after)
}

@Composable
private fun NightNote(text: String, color: Color) {
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(color)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall.merge(Numeric), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RowValue(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium.merge(Numeric), textAlign = TextAlign.End)
}
