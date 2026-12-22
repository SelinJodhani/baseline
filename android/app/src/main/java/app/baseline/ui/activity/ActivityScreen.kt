package app.baseline.ui.activity

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Hiking
import androidx.compose.material.icons.rounded.Pool
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.SportsTennis
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.baseline.Model
import app.baseline.data.Workout
import app.baseline.insight.MoveStory
import app.baseline.ui.charts.ChartLabels
import app.baseline.ui.charts.Gauge
import app.baseline.ui.charts.GoalBars
import app.baseline.ui.charts.TrendChart
import app.baseline.ui.common.CardHeader
import app.baseline.ui.common.Fmt
import app.baseline.ui.common.Group
import app.baseline.ui.common.GroupItem
import app.baseline.ui.common.KeyValue
import app.baseline.ui.common.LevelPill
import app.baseline.ui.common.RefreshablePage
import app.baseline.ui.common.ScreenTitle
import app.baseline.ui.common.SectionCard
import app.baseline.ui.common.SectionLabel
import app.baseline.ui.story.Metric
import app.baseline.ui.theme.Brand
import app.baseline.ui.theme.Numeric
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

private const val WORKOUTS_SHORT = 6
private const val WORKOUTS_LONG = 60

@Composable
fun ActivityScreen(m: Model, onRefresh: () -> Unit, onMetric: (Metric) -> Unit) {
    val a = m.insights.activity
    val h = Brand.health
    val e = m.engine
    val paused = m.insights.mode != null
    RefreshablePage(m.data.refreshing || m.data.syncing, onRefresh) {
        item { ScreenTitle("Move", MoveStory.lead(a.activeWeek, a.activeGoal, paused)) }

        item {
            SectionCard(onClick = { onMetric(Metric.Active) }) {
                val cs = MaterialTheme.colorScheme
                val met = !paused && a.activeWeek >= a.activeGoal
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The ring holds a tick or a walker, never text.
                    Gauge(
                        if (paused) null else a.activeWeek / a.activeGoal.coerceAtLeast(1).toFloat(), listOf(h.good), Modifier.size(84.dp), stroke = 9.dp,
                    ) {
                        Icon(if (met) Icons.Rounded.Check else Icons.Rounded.DirectionsWalk, null, tint = if (met) h.good else cs.onSurfaceVariant, modifier = Modifier.size(36.dp))
                    }
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            buildAnnotatedString {
                                append("${a.activeWeek}")
                                withStyle(SpanStyle(fontSize = 16.sp, fontWeight = FontWeight.Normal, color = cs.outline, letterSpacing = 0.sp)) { append(" active minutes") }
                            },
                            style = MaterialTheme.typography.displaySmall.merge(Numeric),
                        )
                        Text(MoveStory.detail(a.activeWeek, a.activeGoal, paused), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        a.paiWeek?.let {
                            Text("PAI ${it.roundToInt()} of 100", style = MaterialTheme.typography.bodySmall.merge(Numeric), color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
        }

        item {
            val dates = e.dates(14)
            val steps = e.series(14) { it.steps }
            SectionCard(onClick = { onMetric(Metric.Steps) }) {
                if (steps.all { it == null }) {
                    CardHeader("Steps")
                    Text("No steps recorded in the last 14 days.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    return@SectionCard
                }
                val hit = steps.count { (it ?: 0.0) >= a.stepGoal }
                CardHeader("Steps", trailing = "goal reached on $hit of 14 days")
                Spacer(Modifier.height(18.dp))
                GoalBars(
                    steps, a.stepGoal.toDouble(), dates.map { Fmt.weekday(it) }, h.steps,
                    "Steps over 14 days against your goal of ${"%,d".format(a.stepGoal)}, reached on $hit days. Today: ${steps.last()?.let { "%,d".format(it.roundToInt()) } ?: "no data yet"}.",
                )
                Text(
                    listOfNotNull("Goal ${"%,d".format(a.stepGoal)}", a.steps7Avg?.let { "7 day average ${"%,d".format(it.roundToInt())}" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.merge(Numeric), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        item { Workouts(m.data.summary?.workouts.orEmpty().sortedByDescending { it.start }, a.workoutsWeek.size, m.insights.zone) }

        a.load?.let { load ->
            item {
                val loads = e.dailyLoad(42)
                val dates = e.dates(42)
                SectionCard(Modifier.padding(top = 8.dp), onClick = { onMetric(Metric.Load) }) {
                    CardHeader("Training load", chevron = true)
                    Spacer(Modifier.height(8.dp))
                    LevelPill(load.label, load.level)
                    Spacer(Modifier.height(12.dp))
                    TrendChart(loads.map { it.takeIf { v -> v > 0 } }, h.fair, ChartLabels(dates.map { Fmt.dayMonth(it) }) { "%.0f".format(it) }, bars = true, height = 160.dp)
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth()) {
                        KeyValue("Last 7 days", "%.0f".format(load.acute), Modifier.weight(1f))
                        KeyValue("Your usual", "%.0f".format(load.chronic), Modifier.weight(1f))
                        KeyValue("Ratio", load.ratio?.let { "%.2f".format(it) } ?: "—", Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun Workouts(all: List<Workout>, thisWeek: Int, zone: ZoneId) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val shown = all.take(if (showAll) WORKOUTS_LONG else WORKOUTS_SHORT)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column {
        SectionLabel("Workouts")
        Spacer(Modifier.height(8.dp))
        if (shown.isEmpty()) {
            SectionCard { Text("No workouts recorded yet. Start one on your watch and it shows up here after the next sync.", style = MaterialTheme.typography.bodyMedium, color = muted) }
            return@Column
        }
        Group { shown.forEachIndexed { i, w -> WorkoutRow(w, i, shown.size, zone) } }
        Text(
            "$thisWeek in the last 7 days, ${all.size} recorded", style = MaterialTheme.typography.bodySmall.merge(Numeric), color = muted,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        )
        if (all.size > WORKOUTS_SHORT) TextButton(onClick = { showAll = !showAll }, modifier = Modifier.padding(start = 4.dp)) {
            Text(if (showAll) "Show fewer" else "Show ${minOf(all.size, WORKOUTS_LONG) - WORKOUTS_SHORT} more")
        }
    }
}

private fun iconFor(type: String): ImageVector = when {
    "run" in type -> Icons.Rounded.DirectionsRun
    "cycl" in type || "bike" in type -> Icons.Rounded.DirectionsBike
    "strength" in type || "gym" in type || "weight" in type -> Icons.Rounded.FitnessCenter
    "swim" in type -> Icons.Rounded.Pool
    "hik" in type -> Icons.Rounded.Hiking
    "yoga" in type || "stretch" in type -> Icons.Rounded.SelfImprovement
    "tennis" in type || "badminton" in type || "squash" in type -> Icons.Rounded.SportsTennis
    else -> Icons.Rounded.DirectionsWalk
}

/** A plain row: there's no workout page yet, so it doesn't look or act like a button. */
@Composable
private fun WorkoutRow(w: Workout, index: Int, count: Int, zone: ZoneId) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val date = Instant.ofEpochSecond(w.start).atZone(zone).toLocalDate()
    val distance = w.distanceM?.takeIf { it > 0 }?.let { "${Fmt.km(it)} km" }
    val heart = w.avgHr?.let { "${it.roundToInt()} bpm" }
    val extras = listOfNotNull(
        heart.takeIf { distance != null },
        w.trainingLoad?.let { "Load ${it.roundToInt()}" },
        w.aerobicTe?.let { "Aerobic effect ${"%.1f".format(it)}" },
        w.calories?.let { "${it.roundToInt()} kcal" },
    )
    GroupItem(
        Fmt.workoutName(w.type), index, count,
        supporting = "${Fmt.weekdayShort(date)} ${Fmt.dayMonth(date)}, ${Fmt.clock(w.start, zone)}",
        icon = iconFor(w.type), tint = Brand.health.heart,
        trailing = {
            WorkoutPicture(w)
            Column(Modifier.padding(start = 12.dp), horizontalAlignment = Alignment.End) {
                Text(w.durationMin?.let { Fmt.duration(it.roundToInt()) } ?: "—", style = MaterialTheme.typography.titleMedium.merge(Numeric), textAlign = TextAlign.End)
                (distance ?: heart)?.let { Text(it, style = MaterialTheme.typography.bodySmall.merge(Numeric), color = muted, textAlign = TextAlign.End) }
            }
        },
        below = if (extras.isEmpty()) null else {
            { Text(extras.joinToString(" · "), style = MaterialTheme.typography.bodySmall.merge(Numeric), color = muted, modifier = Modifier.padding(start = 54.dp, top = 2.dp)) }
        },
    )
}

/** Time in each heart-rate zone, easiest on the left; without zones, the watch's aerobic effect out of 5. Else nothing. */
@Composable
private fun WorkoutPicture(w: Workout) {
    val h = Brand.health
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val shares = MoveStory.zoneShares(w.zoneSeconds)
    val effect = w.aerobicTe?.takeIf { it > 0 }
    if (shares == null && effect == null) return
    val text = if (shares != null) "Time in heart rate zones, easiest first: " + w.zoneSeconds.orEmpty().joinToString(", ") { "${(it / 60.0).roundToInt()} min" }
        else "Aerobic effect ${"%.1f".format(effect)} of 5"
    val zoneColors = listOf(h.light, h.great, h.good, h.fair, h.low)
    Canvas(Modifier.width(48.dp).height(28.dp).semantics { contentDescription = text }) {
        val n = shares?.size ?: 5
        val gap = 3.dp.toPx()
        val bw = (size.width - gap * (n - 1)) / n
        val corner = CornerRadius(minOf(bw / 2, 3.dp.toPx()))
        val least = 3.dp.toPx()
        for (i in 0 until n) {
            val x = i * (bw + gap)
            if (shares != null) {
                val bh = (shares[i] * size.height).coerceAtLeast(least)
                drawRoundRect(if (shares[i] > 0f) zoneColors[i.coerceAtMost(4)] else track, Offset(x, size.height - bh), Size(bw, bh), corner)
            } else {
                // Steps of rising height, filled up to the effect.
                val bh = size.height * (i + 1) / n
                drawRoundRect(if (effect != null && effect >= i + .5) h.heart else track, Offset(x, size.height - bh), Size(bw, bh), corner)
            }
        }
    }
}
