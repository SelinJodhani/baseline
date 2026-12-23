package app.baseline.ui.activity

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.baseline.Model
import app.baseline.data.Workout
import app.baseline.data.WorkoutDetail
import app.baseline.data.WorkoutLap
import app.baseline.data.WorkoutLoad
import app.baseline.data.WorkoutSplit
import app.baseline.insight.SeriesMath
import app.baseline.insight.SeriesPoint
import app.baseline.insight.WorkoutStory
import app.baseline.ui.charts.RouteLine
import app.baseline.ui.charts.SeriesChart
import app.baseline.ui.charts.seriesChartHeight
import app.baseline.ui.common.BackArrow
import app.baseline.ui.common.CardHeader
import app.baseline.ui.common.Fmt
import app.baseline.ui.common.PageHeader
import app.baseline.ui.common.PeriodSelector
import app.baseline.ui.common.SectionCard
import app.baseline.ui.common.Space
import app.baseline.ui.common.StatusBarScrim
import app.baseline.ui.common.TintIcon
import app.baseline.ui.common.ValueText
import app.baseline.ui.theme.Brand
import app.baseline.ui.theme.HealthColors
import app.baseline.ui.theme.Numeric
import app.baseline.ui.theme.cardValue
import app.baseline.ui.theme.lead
import java.time.Instant
import kotlin.math.roundToInt

private val routeHeight = 210.dp
private const val SPLITS_SHORT = 12

/**
 * One workout. The summary shows at once; [load] brings the series, which take the place kept for them. Without them
 * the page still stands, with one line saying why.
 */
@Composable
fun WorkoutScreen(m: Model, id: String, load: suspend (Workout) -> WorkoutLoad, onBack: () -> Unit) {
    val all = m.data.summary?.workouts.orEmpty()
    val w = all.firstOrNull { it.id == id }
    val comparison = remember(w, all) { w?.let { WorkoutStory.compare(it, all) } }
    val stats = remember(w) { w?.let { WorkoutStory.stats(it) }.orEmpty() }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var state by remember(id) { mutableStateOf<WorkoutLoad>(WorkoutLoad.Loading) }
    var tries by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id, w?.end, m.data.summary?.capabilities?.workout, tries) {
        if (w == null) return@LaunchedEffect
        val next = load(w)
        // What's on screen stays when a later refresh can't reach the bridge.
        if (state !is WorkoutLoad.Ready || next is WorkoutLoad.Ready) state = next
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize()) { // Surface would stretch the status-bar scrim over the whole page
            LazyColumn(
                contentPadding = PaddingValues(start = Space.page, end = Space.page, top = top + 8.dp, bottom = bottom + 32.dp),
                verticalArrangement = Arrangement.spacedBy(Space.gap),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (w == null) {
                    item { PageHeader("Workout", onBack, "This workout is no longer in your data.") }
                    return@LazyColumn
                }
                val now = state
                val detail = (now as? WorkoutLoad.Ready)?.detail
                val loading = now is WorkoutLoad.Loading
                val route = detail?.route.orEmpty()

                item(key = "back") { BackArrow(onBack) }
                if (route.size >= 2) item(key = "route") { RouteCard(route, w) }
                else if (loading && WorkoutStory.expectsRoute(w)) item(key = "route") { SectionCard { Spacer(Modifier.height(routeHeight)) } }
                item(key = "title") { Title(m, w, detail, loading) }
                if (stats.isNotEmpty()) item(key = "stats") { StatsCard(stats) }
                item(key = "chart") {
                    when (now) {
                        is WorkoutLoad.Loading -> ChartPlaceholder(w)
                        is WorkoutLoad.Ready -> ChartCard(w, now.detail)
                        is WorkoutLoad.Missing -> Quiet(now.why.message, if (now.why.canRetry) ({ state = WorkoutLoad.Loading; tries++ }) else null)
                    }
                }
                val zones = WorkoutStory.zones(w, detail)
                if (zones.isNotEmpty()) item(key = "zones") { ZonesCard(zones) }
                if (detail != null) {
                    val splits = detail.splits.filter { it.seconds > 0 && it.distanceM >= 100 }
                    if (splits.isNotEmpty()) item(key = "splits") { SplitsCard(splits, WorkoutStory.kind(w.type) == WorkoutStory.Kind.Ride) }
                    else if (detail.laps.size >= 2) item(key = "splits") { LapsCard(detail.laps) }
                }
                if (comparison != null) item(key = "compare") { CompareCard(comparison) }
            }
            StatusBarScrim()
        }
    }
}

@Composable
private fun RouteCard(route: List<List<Double>>, w: Workout) {
    val h = Brand.health
    val far = w.distanceM?.takeIf { it > 0 }?.let { ", ${Fmt.km(it)} km" }.orEmpty()
    SectionCard {
        RouteLine(route, h.steps, h.good, "The shape of your route$far. The filled dot is the start, the ring is the end.", Modifier.height(routeHeight))
    }
}

@Composable
private fun Title(m: Model, w: Workout, detail: WorkoutDetail?, loading: Boolean) {
    val cs = MaterialTheme.colorScheme
    val zone = m.insights.zone
    val date = Instant.ofEpochSecond(w.start).atZone(zone).toLocalDate()
    val sentence = remember(w, detail) { WorkoutStory.lead(w, detail) }
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TintIcon(workoutIcon(w.type), Brand.health.heart, 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(Fmt.workoutName(w.type), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                Text("${Fmt.fullDate(date)} · ${Fmt.clock(w.start, zone)}", style = MaterialTheme.typography.bodySmall.merge(Numeric), color = cs.onSurfaceVariant)
            }
        }
        // Two lines are kept free while the detail may still bring a better sentence.
        val room = if (loading) Modifier.heightIn(min = scaled(50.sp)) else Modifier
        if (sentence != null || loading) Text(
            buildAnnotatedString {
                val text = sentence?.text.orEmpty()
                append(text)
                val from = sentence?.let { text.indexOf(it.strong) } ?: -1
                if (sentence != null && from >= 0) addStyle(SpanStyle(color = cs.onSurface, fontWeight = FontWeight.Medium), from, from + sentence.strong.length)
            },
            style = MaterialTheme.typography.lead, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp).then(room),
        )
    }
}

@Composable
private fun StatsCard(stats: List<WorkoutStory.Stat>) {
    val columns = if (LocalDensity.current.fontScale > 1.15f) 2 else 3
    SectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            stats.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { s ->
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                            Text(s.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            ValueText(s.value, s.unit, style = MaterialTheme.typography.cardValue.copy(fontSize = 24.sp, lineHeight = 30.sp))
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

// ---- The chart ---------------------------------------------------------------------------------------------

private enum class Shown { Heart, Pace, Elevation }

/** The chart card without its line: the same height, so nothing below moves when the line arrives. */
@Composable
private fun ChartPlaceholder(w: Workout) {
    SectionCard {
        CardHeader("Heart rate", trailing = w.maxHr?.let { "highest ${it.roundToInt()} bpm" })
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier.fillMaxWidth().height(seriesChartHeight()).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = .4f))
                .semantics { contentDescription = "Loading the heart rate graph" },
        )
        if (WorkoutStory.expectsRoute(w)) Spacer(Modifier.height(14.dp + 48.dp))
    }
}

@Composable
private fun ChartCard(w: Workout, d: WorkoutDetail) {
    val h = Brand.health
    val kind = WorkoutStory.kind(w.type)
    val ride = kind == WorkoutStory.Kind.Ride
    val heart = remember(d) { SeriesMath.points(d.heartRate) }
    val pace = remember(d, kind) {
        if (kind == WorkoutStory.Kind.Other) emptyList()
        else SeriesMath.points(d.pace).filter { it.value > 0 }.map { if (ride) SeriesPoint(it.sec, 3600 / it.value) else it }
    }
    val altitude = remember(d) { SeriesMath.points(d.altitude) }
    val options = listOfNotNull(
        Shown.Heart.takeIf { heart.size >= 2 }, Shown.Pace.takeIf { pace.size >= 2 }, Shown.Elevation.takeIf { altitude.size >= 2 },
    )
    if (options.isEmpty()) {
        Quiet("No heart rate was recorded for this workout.", null)
        return
    }
    var picked by rememberSaveable(d.id) { mutableStateOf(options.first()) }
    val shown = picked.takeIf { it in options } ?: options.first()
    fun name(s: Shown) = when (s) { Shown.Heart -> "Heart rate"; Shown.Pace -> if (ride) "Speed" else "Pace"; Shown.Elevation -> "Elevation" }

    SectionCard {
        when (shown) {
            Shown.Heart -> {
                val low = heart.minOf { it.value }.roundToInt()
                val high = heart.maxOf { it.value }.roundToInt()
                // The watch's own peak, as on the summary; the curve is averaged over a few seconds.
                CardHeader("Heart rate", trailing = "highest ${w.maxHr?.roundToInt() ?: high} bpm")
                Spacer(Modifier.height(14.dp))
                val colors = zoneColors(d.zones.size, h)
                val stops = if (d.zones.size < 2) emptyList() else SeriesMath.zoneMiddles(d.zones.map { it.upperBpm }).zip(colors)
                SeriesChart(
                    heart, d.spanSec, h.heart, "Heart rate during the workout, between $low and $high bpm.",
                    axis = { "${it.roundToInt()}" }, readout = { "${it.roundToInt()} bpm" }, stops = stops, leastRange = 30.0,
                )
            }
            Shown.Pace -> {
                val average = WorkoutStory.averagePace(w)
                CardHeader(name(shown), trailing = average?.let { if (ride) "average ${WorkoutStory.kmh(it)} km/h" else "average ${WorkoutStory.pace(it)} /km" })
                Spacer(Modifier.height(14.dp))
                if (ride) SeriesChart(
                    pace, d.spanSec, h.oxygen, "Speed during the workout in kilometres per hour.",
                    axis = { "${it.roundToInt()}" }, readout = { "${"%.1f".format(it)} km/h" }, trim = true, leastRange = 6.0,
                ) else SeriesChart(
                    pace, d.spanSec, h.oxygen, "Pace during the workout in minutes per kilometre, faster is higher.",
                    axis = { WorkoutStory.pace(it) }, readout = { "${WorkoutStory.pace(it)} /km" }, flip = true, trim = true, leastRange = 60.0,
                    ticks = SeriesMath::paceTicks,
                )
            }
            Shown.Elevation -> {
                val low = altitude.minOf { it.value }.roundToInt()
                val high = altitude.maxOf { it.value }.roundToInt()
                CardHeader("Elevation", trailing = w.elevationGainM?.takeIf { it > 0 }?.let { "climbed ${it.roundToInt()} m" })
                Spacer(Modifier.height(14.dp))
                SeriesChart(
                    altitude, d.spanSec, h.good, "Elevation during the workout, between $low and $high metres.",
                    axis = { "${it.roundToInt()} m" }, readout = { "${it.roundToInt()} m" }, leastRange = 20.0,
                )
            }
        }
        if (options.size > 1) {
            Spacer(Modifier.height(14.dp))
            PeriodSelector(options.map { name(it) }, options.indexOf(shown), { picked = options[it] })
        }
    }
}

/** One quiet line where the graph would be. */
@Composable
private fun Quiet(text: String, onRetry: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onRetry != null) TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)) { Text("Try again") }
    }
}

// ---- Bars --------------------------------------------------------------------------------------------------

/** Easiest first. A sixth zone is the time below the first one. */
private fun zoneColors(count: Int, h: HealthColors): List<Color> {
    val five = listOf(h.neutral, h.oxygen, h.good, h.fair, h.heart)
    return when (count) {
        5 -> five
        6 -> listOf(h.neutral.copy(alpha = .55f)) + five
        else -> List(count) { five[it * 4 / (count - 1).coerceAtLeast(1)] }
    }
}

@Composable
private fun ZonesCard(zones: List<WorkoutStory.Zone>) {
    val colors = zoneColors(zones.size, Brand.health)
    val most = zones.maxOf { it.seconds }.coerceAtLeast(1)
    SectionCard {
        CardHeader("Time in each zone")
        Spacer(Modifier.height(8.dp))
        zones.indices.reversed().forEach { i ->
            val z = zones[i]
            val minutes = (z.seconds / 60.0).roundToInt()
            val time = if (z.seconds > 0 && minutes == 0) "<1m" else Fmt.duration(minutes)
            BarRow(z.seconds / most.toFloat(), colors[i], time, 56.sp, if (time == "<1m") "${z.name}, less than a minute" else "${z.name}, $time") {
                Text(z.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(scaled(90.sp)))
            }
        }
    }
}

@Composable
private fun SplitsCard(splits: List<WorkoutSplit>, ride: Boolean) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    fun pace(s: WorkoutSplit) = s.seconds / (s.distanceM / 1000)
    val whole = splits.filter { !it.partial }.ifEmpty { splits }
    val fastest = whole.minOf { pace(it) }
    val slowest = whole.maxOf { pace(it) }
    val best = if (whole.size > 1) whole.first { pace(it) == fastest } else null
    val color = Brand.health.oxygen
    val heart = splits.any { it.avgHr != null }
    SectionCard {
        CardHeader("Splits", trailing = (if (ride) "km/h" else "pace per km") + if (heart) " · heart rate" else "")
        Spacer(Modifier.height(8.dp))
        splits.take(if (showAll) splits.size else SPLITS_SHORT).forEach { s ->
            val p = pace(s)
            // The faster, the longer; the slowest keeps a visible bar.
            val share = if (slowest - fastest < 1) 1f else (.35 + .65 * (slowest - p) / (slowest - fastest)).coerceIn(.2, 1.0).toFloat()
            val name = if (s.partial) "%.1f".format(s.distanceM / 1000) else "${s.km}"
            val value = if (ride) WorkoutStory.kmh(p) else WorkoutStory.pace(p)
            val bpm = s.avgHr?.roundToInt()
            val spoken = listOfNotNull(
                if (s.partial) "Last $name kilometres" else "Kilometre $name", if (ride) "$value kilometres per hour" else "$value per kilometre", bpm?.let { "$it bpm" },
            ).joinToString(", ")
            BarRow(share, if (s === best || best == null) color else color.copy(alpha = .55f), bpm?.toString().orEmpty(), if (heart) 34.sp else 0.sp, spoken) {
                Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(scaled(34.sp)))
                Text(value, style = MaterialTheme.typography.bodyMedium.merge(Numeric), modifier = Modifier.width(scaled(46.sp)))
            }
        }
        if (splits.size > SPLITS_SHORT) TextButton(onClick = { showAll = !showAll }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)) {
            Text(if (showAll) "Show fewer" else "Show all ${splits.size}")
        }
    }
}

@Composable
private fun LapsCard(laps: List<WorkoutLap>) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val longest = laps.maxOf { it.seconds }.coerceAtLeast(1)
    val heart = laps.any { it.avgHr != null }
    SectionCard {
        CardHeader("Laps", trailing = if (heart) "time · heart rate" else "time")
        Spacer(Modifier.height(8.dp))
        laps.take(if (showAll) laps.size else SPLITS_SHORT).forEachIndexed { i, lap ->
            val time = SeriesMath.clock(lap.seconds)
            val bpm = lap.avgHr?.roundToInt()
            BarRow(
                lap.seconds / longest.toFloat(), Brand.health.oxygen, bpm?.toString().orEmpty(), if (heart) 34.sp else 0.sp,
                listOfNotNull("Lap ${i + 1}", time, bpm?.let { "$it bpm" }).joinToString(", "),
            ) {
                Text("${i + 1}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(scaled(28.sp)))
                Text(time, style = MaterialTheme.typography.bodyMedium.merge(Numeric), modifier = Modifier.width(scaled(if (longest >= 3600) 60.sp else 46.sp)))
            }
        }
        if (laps.size > SPLITS_SHORT) TextButton(onClick = { showAll = !showAll }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)) {
            Text(if (showAll) "Show fewer" else "Show all ${laps.size}")
        }
    }
}

/** Labels, a bar filled to [share], and a value on the right; read out as one line. */
@Composable
private fun BarRow(share: Float, color: Color, value: String, valueWidth: TextUnit, spoken: String, labels: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 30.dp).clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels()
        Box(Modifier.weight(1f)) {
            if (share > 0f) Box(Modifier.fillMaxWidth(share.coerceIn(.04f, 1f)).height(12.dp).clip(RoundedCornerShape(6.dp)).background(color))
        }
        if (valueWidth.value > 0f) Text(
            value, style = MaterialTheme.typography.bodyMedium.merge(Numeric), color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End, modifier = Modifier.width(scaled(valueWidth)),
        )
    }
}

@Composable
private fun CompareCard(c: WorkoutStory.Comparison) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TintIcon(
                when (c.direction) {
                    WorkoutStory.Direction.Up -> Icons.AutoMirrored.Rounded.TrendingUp
                    WorkoutStory.Direction.Down -> Icons.AutoMirrored.Rounded.TrendingDown
                    WorkoutStory.Direction.Same -> Icons.AutoMirrored.Rounded.TrendingFlat
                },
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(c.title, style = MaterialTheme.typography.titleMedium)
                Text(c.text, style = MaterialTheme.typography.bodySmall.merge(Numeric), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A width that grows with the text in it. */
@Composable
private fun scaled(size: TextUnit): Dp = with(LocalDensity.current) { size.toDp() }
