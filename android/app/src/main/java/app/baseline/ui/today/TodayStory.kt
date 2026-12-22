package app.baseline.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Sick
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.baseline.Model
import app.baseline.data.holdSleepDetail
import app.baseline.data.showNumbers
import app.baseline.insight.Focus
import app.baseline.insight.InsightEngine
import app.baseline.insight.Level
import app.baseline.insight.NightStory
import app.baseline.insight.Signal
import app.baseline.ui.charts.BandSpark
import app.baseline.ui.charts.GoalBar
import app.baseline.ui.charts.NightStrip
import app.baseline.ui.charts.StackBar
import app.baseline.ui.common.CardGrid
import app.baseline.ui.common.CompareCard
import app.baseline.ui.common.Fmt
import app.baseline.ui.common.SectionCard
import app.baseline.ui.common.SectionHeading
import app.baseline.ui.story.Metric
import app.baseline.ui.story.now
import app.baseline.ui.story.rollingNormal
import app.baseline.ui.story.spec
import app.baseline.ui.story.values
import app.baseline.ui.theme.Brand
import app.baseline.ui.theme.Numeric
import app.baseline.ui.theme.isLight
import app.baseline.ui.theme.ringValue

/** Last night, now and tonight as one thread. A past day has its night and its total movement only. */
@Composable
internal fun DayStory(m: Model, hour: Int, past: Boolean, onTab: (Int) -> Unit) {
    val h = Brand.health
    val s = m.insights.sleep
    val zone = m.insights.zone
    val numbers = m.settings.showNumbers()
    val hold = !past && m.settings.holdSleepDetail(hour)
    val bed = if (past) null else s.suggestedBedtime
    Column(Modifier.padding(top = 8.dp)) {
        val times = s.last?.takeIf { numbers && !hold }?.let { " · ${Fmt.clock(it.start, zone)} to ${Fmt.clock(it.end, zone)}" }.orEmpty()
        TimelineEvent(Icons.Rounded.Bedtime, h.sleep, (if (past) "That night" else "Last night") + times, last = false) {
            NightCard(m, hold, onClick = { onTab(1) })
        }
        if (past) {
            TimelineEvent(Icons.Rounded.DirectionsWalk, h.steps, "That day", last = true) {
                SectionCard(onClick = { onTab(3) }, padding = 18.dp) { StepsProgress(m, hour = 23) }
            }
        } else {
            val f = m.insights.focus
            // Advice about tonight's sleep belongs under Tonight; Now then only shows how today is going.
            val sleepAdvice = f.kind == Focus.Kind.Sleep && bed != null && m.insights.mode == null
            TimelineEvent(m.insights.mode?.let { modeIcon(it.mode) } ?: if (sleepAdvice) Icons.Rounded.DirectionsWalk else focusIcon(f.kind), h.steps, "Now", last = bed == null) {
                SectionCard(onClick = { onTab(3) }, padding = 18.dp) {
                    if (sleepAdvice) {
                        StepsProgress(m, hour)
                        return@SectionCard
                    }
                    Text(f.title, style = MaterialTheme.typography.titleLarge)
                    Text(f.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    // Targets are paused in rest, sick and travel mode, so there's nothing to measure against.
                    if (m.insights.mode == null) {
                        Spacer(Modifier.height(14.dp))
                        StepsProgress(m, hour, big = false)
                    } else if (numbers) m.insights.activity.stepsToday?.let {
                        Text("%,d steps so far".format(it), style = MaterialTheme.typography.bodySmall.merge(Numeric), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
            if (bed != null) TimelineEvent(Icons.Rounded.NightsStay, null, "Tonight", last = true) {
                SectionCard(onClick = { onTab(1) }, padding = 18.dp) {
                    if (sleepAdvice) {
                        Text(f.title, style = MaterialTheme.typography.titleLarge)
                        Text(f.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    } else Text("Be in bed by ${InsightEngine.fmtTime(bed)}", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

private fun focusIcon(k: Focus.Kind) = when (k) {
    Focus.Kind.Rest -> Icons.Rounded.SelfImprovement
    Focus.Kind.Sleep -> Icons.Rounded.Bedtime
    Focus.Kind.Train -> Icons.Rounded.FitnessCenter
    Focus.Kind.Move -> Icons.Rounded.DirectionsWalk
    Focus.Kind.Steady -> Icons.Rounded.Spa
    Focus.Kind.Calibrate -> Icons.Rounded.Timelapse
    Focus.Kind.Sick -> Icons.Rounded.Sick
}

/** A dot on the day's line, its label, and a card. The line runs on to the next event. */
@Composable
private fun TimelineEvent(icon: ImageVector, tint: Color?, label: String, last: Boolean, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val line = cs.outlineVariant
    val soft = tint?.copy(alpha = if (cs.isLight) .16f else .24f) ?: cs.secondaryContainer
    Box(
        Modifier.fillMaxWidth().drawBehind {
            if (!last) drawLine(line, Offset(16.dp.toPx(), 32.dp.toPx()), Offset(16.dp.toPx(), size.height), 2.dp.toPx())
        },
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(soft), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint ?: cs.onSecondaryContainer, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.padding(start = 36.dp, bottom = if (last) 0.dp else 14.dp)) {
            Box(Modifier.heightIn(min = 32.dp).padding(start = 6.dp, top = 4.dp, bottom = 4.dp), contentAlignment = Alignment.CenterStart) {
                Text(label, style = MaterialTheme.typography.titleSmall.merge(Numeric), color = cs.onSurfaceVariant)
            }
            content()
        }
    }
}

@Composable
private fun NightCard(m: Model, hold: Boolean, onClick: () -> Unit) {
    val s = m.insights.sleep
    val h = Brand.health
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SectionCard(onClick = onClick, padding = 18.dp) {
        when {
            hold -> {
                Text("After noon", style = MaterialTheme.typography.titleLarge)
                Text("Last night's details wait until the afternoon.", style = MaterialTheme.typography.bodyMedium, color = muted)
                return@SectionCard
            }
            s.last == null || s.asleepMin == null -> {
                Text("No sleep recorded", style = MaterialTheme.typography.titleMedium)
                Text("Wear your watch to bed and it shows up after the next sync.", style = MaterialTheme.typography.bodyMedium, color = muted)
                return@SectionCard
            }
            !m.settings.showNumbers() -> Text(sleepWord(s.level), style = MaterialTheme.typography.titleLarge)
            else -> Row(Modifier.fillMaxWidth()) {
                Text(Fmt.duration(s.asleepMin), style = MaterialTheme.typography.ringValue, modifier = Modifier.alignByBaseline())
                Text(
                    "need ${NightStory.hours(s.needMin)}", style = MaterialTheme.typography.bodySmall.merge(Numeric), color = muted, textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f).padding(start = 12.dp).alignByBaseline(),
                )
            }
        }
        val l = s.last ?: return@SectionCard
        val colors = mapOf("deep" to h.deep, "light" to h.light, "rem" to h.rem, "awake" to h.awake)
        if (l.stageSpans.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            NightStrip(l.stageSpans, colors, "Sleep stages over the night")
        } else {
            val parts = listOf(l.deepMin to h.deep, l.lightMin to h.light, l.remMin to h.rem, l.awakeMin to h.awake).map { (min, c) -> (min ?: 0).toFloat() to c }
            if (parts.any { it.first > 0f }) {
                Spacer(Modifier.height(14.dp))
                StackBar(parts, height = 8.dp)
            }
        }
    }
}

/** Steps against the goal: a bar with both numbers, or a word in calm mode. */
@Composable
private fun StepsProgress(m: Model, hour: Int, big: Boolean = true) {
    val a = m.insights.activity
    val steps = a.stepsToday
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val numbers = m.settings.showNumbers()
    if (big) {
        Text(if (numbers) steps?.let { "%,d steps".format(it) } ?: "No steps recorded" else stepsWord(steps, a.stepGoal, hour), style = MaterialTheme.typography.titleLarge.merge(Numeric))
        Spacer(Modifier.height(12.dp))
    }
    GoalBar((steps ?: 0) / a.stepGoal.coerceAtLeast(1).toFloat(), Brand.health.steps, if (numbers) "${steps ?: 0} of ${a.stepGoal} steps" else stepsWord(steps, a.stepGoal, hour))
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        val style = MaterialTheme.typography.bodySmall.merge(Numeric)
        when {
            !numbers -> if (!big) Text("Steps: ${stepsWord(steps, a.stepGoal, hour).lowercase()}", style = style, color = muted)
            big -> Text("Goal %,d".format(a.stepGoal), style = style, color = muted)
            else -> {
                Text(steps?.let { "%,d steps".format(it) } ?: "No steps yet", style = style, color = muted, modifier = Modifier.weight(1f))
                Text("%,d".format(a.stepGoal), style = style, color = muted)
            }
        }
    }
}

private fun sleepWord(l: Level) = when (l) {
    Level.Great -> "Slept well"
    Level.Good -> "Nearly enough"
    Level.Fair -> "Short night"
    Level.Low -> "Very short night"
    Level.Unknown -> "No sleep yet"
}

/** Steps against the goal, pro-rated over a 07:00–21:00 day. */
private fun stepsWord(steps: Int?, goal: Int, hour: Int): String {
    val s = steps ?: return "No steps yet"
    if (s >= goal) return "Goal reached"
    val dayShare = ((hour - 7) / 14f).coerceIn(0.15f, 1f)
    return if (s >= goal * dayShare * 0.9f) "On track" else "Behind"
}

private fun activeWord(week: Int, goal: Int) = when {
    week >= goal -> "Target met"
    week >= goal / 2 -> "On track"
    else -> "Behind"
}

// ---- Compared with your normal -----------------------------------------------------------------------------

/** A signal's last two weeks over its normal range. Words, not numbers, in calm mode. */
@Composable
internal fun SignalCard(m: Model, metric: Metric, signal: Signal, modifier: Modifier, onMetric: (Metric) -> Unit) {
    val sp = spec(metric, Brand.health)
    val n = now(m, metric, sp)
    val numbers = m.settings.showNumbers()
    // The same "your normal" as on the metric's own page, so the two never disagree.
    val band = remember(m, metric) { rollingNormal(values(m, metric, 28), 28).lastOrNull() }
    val chip = signalChip(signal)
    val notes = buildList {
        if (signal.today == null) add("No reading last night")
        else if (numbers && (signal.level == Level.Fair || signal.level == Level.Low)) add(n.status)
        chip?.let { add(it) }
    }
    CompareCard(
        metric.label, if (numbers) n.value else if (signal.today == null) "No reading" else n.status, if (signal.today == null) "" else n.unit, modifier,
        note = (if (numbers) notes else listOfNotNull(chip)).joinToString(" · ").ifEmpty { null }, words = !numbers, onClick = { onMetric(metric) },
    ) {
        BandSpark(
            signal.trend.takeLast(14), sp.color, band,
            "${metric.label}, last 14 nights. " + when {
                band == null -> "Your normal range isn't known yet."
                numbers -> "Your normal is ${sp.format(band.start)} to ${sp.format(band.endInclusive)}. ${n.status}."
                else -> "${n.status}."
            },
        )
    }
}

@Composable
internal fun Comparisons(m: Model, onMetric: (Metric) -> Unit) {
    val i = m.insights
    val a = i.activity
    val h = Brand.health
    val numbers = m.settings.showNumbers()
    val paused = i.mode != null
    Column {
        SectionHeading("Compared with your normal")
        Spacer(Modifier.height(8.dp))
        CardGrid(
            listOf<@Composable (Modifier) -> Unit>(
                { mod -> SignalCard(m, Metric.Hrv, i.hrv, mod, onMetric) },
                { mod -> SignalCard(m, Metric.RestingHr, i.rhr, mod, onMetric) },
                { mod -> SignalCard(m, Metric.Breathing, i.resp, mod, onMetric) },
                { mod ->
                    CompareCard(
                        "Active this week",
                        if (numbers) "${a.activeWeek}" else if (paused) "Paused" else activeWord(a.activeWeek, a.activeGoal),
                        if (paused) "min" else "of ${a.activeGoal} min", mod,
                        note = if (paused) "Targets are paused" else null, words = !numbers, onClick = { onMetric(Metric.Active) },
                    ) {
                        if (!paused) Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) {
                            GoalBar(a.activeWeek / a.activeGoal.coerceAtLeast(1).toFloat(), h.steps, if (numbers) "${a.activeWeek} of ${a.activeGoal} active minutes" else activeWord(a.activeWeek, a.activeGoal))
                        }
                    }
                },
            ),
        )
    }
}
