package app.baseline.labs.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import app.baseline.ui.theme.Brand
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.baseline.ai.AiCard
import app.baseline.labs.Biomarkers
import app.baseline.labs.BodyStory
import app.baseline.labs.DocKind
import app.baseline.labs.LabAi
import app.baseline.labs.LabCategory
import app.baseline.labs.LabDates
import app.baseline.labs.LabFlag
import app.baseline.labs.LabMarker
import app.baseline.labs.LabReport
import app.baseline.labs.LabsData
import app.baseline.labs.LabsViewModel
import app.baseline.labs.fmtNum
import app.baseline.ui.charts.ChartLabels
import app.baseline.ui.charts.LabDots
import app.baseline.ui.charts.Sparkline
import app.baseline.ui.charts.TrendChart
import app.baseline.ui.common.Group
import app.baseline.ui.common.GroupItem
import app.baseline.ui.common.SectionCard
import app.baseline.ui.common.ValueText
import app.baseline.ui.theme.Numeric
import app.baseline.ui.theme.lead

/** Lab reports: biomarkers by category, trends across reports, and AI explanations. */
@Composable
fun LabsScreen(onBack: () -> Unit, onOpenSettings: () -> Unit, vm: LabsViewModel = viewModel()) {
    val data by vm.data.collectAsStateWithLifecycle()
    val upload by vm.upload.collectAsStateWithLifecycle()
    val ai by vm.ai.collectAsStateWithLifecycle()
    vm.settings.collectAsStateWithLifecycle().value // recompose when AI settings change
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = selected != null) { selected = null }

    val key = selected
    if (key != null && data.history(key).isNotEmpty()) {
        MarkerDetail(vm, data, ai, key, onBack = { selected = null }, onOpenSettings = onOpenSettings)
        return
    }

    val latest = data.reportsByDate.lastOrNull()
    var deleting by remember { mutableStateOf<LabReport?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") } // all | out | in | cat:<name>
    var reportId by rememberSaveable { mutableStateOf<String?>(null) }
    val report = data.reports.firstOrNull { it.id == reportId }
    // Latest value per biomarker, or one report's values when a report is picked.
    val markers = remember(data, reportId) { report?.markers?.map { report to it } ?: data.latestMarkers() }
    val outCount = markers.count { it.second.outOfRange }
    val q = query.trim()
    val shown = remember(markers, q, filter) {
        markers.filter { (_, mk) ->
            (q.isEmpty() || matches(mk.name, q) || (Biomarkers.byId(mk.key)?.let { d -> matches(d.name, q) || d.aliases.any { a -> matches(a, q) } } == true) ||
                matches(mk.labCategory.label, q)) &&
                when {
                    filter == "out" -> mk.outOfRange
                    filter == "in" -> mk.status == LabFlag.Normal
                    filter.startsWith("cat:") -> mk.labCategory.name == filter.removePrefix("cat:")
                    else -> true
                }
        }
    }

    OverlayPage("Lab reports", "Blood tests, read by AI, kept on this phone", onBack) {
        item { AddDocument(vm, data, DocKind.Lab, "Add a report", onOpenSettings, upload) }
        if (latest == null) item {
            SectionCard {
                Text("No reports yet", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Add a PDF or a photo of a blood test. Baseline pulls out each result with its unit and reference range, " +
                        "groups them, and shows how they change from one test to the next.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            item {
                SummaryCard(
                    markers.map { it.second },
                    if (report != null) "Report from ${LabDates.pretty(report.date)}" else "Your latest value for each marker. Newest report ${LabDates.pretty(latest.date)}.",
                )
            }
            if (report == null) item {
                val k = LabAi.reportKey(latest)
                AiCard(
                    title = "What stands out", state = vm.aiState(data, ai, k), ready = vm.aiReady || data.notes[k] != null,
                    onAsk = { vm.explain(k, LabAi.reportPrompt(data, latest)) }, onOpenSettings = onOpenSettings,
                    idleHint = "A short read of your latest report", footer = "Written by Gemini from your values only. Not medical advice.",
                )
            }
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it.take(40) }, singleLine = true,
                    placeholder = { Text("Search ${markers.size} results") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } },
                    shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                val cats = markers.map { it.second.labCategory }.distinct().sortedBy { it.ordinal }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = filter == "all", onClick = { filter = "all" }, label = { Text("All") })
                    if (outCount > 0) FilterChip(
                        selected = filter == "out", onClick = { filter = if (filter == "out") "all" else "out" },
                        label = { Text("Outside range · $outCount") },
                        leadingIcon = { Box(Modifier.size(8.dp).clip(CircleShape).background(Brand.health.fair)) },
                    )
                    FilterChip(selected = filter == "in", onClick = { filter = if (filter == "in") "all" else "in" }, label = { Text("In range") })
                    cats.forEach { c ->
                        val key = "cat:${c.name}"
                        FilterChip(selected = filter == key, onClick = { filter = if (filter == key) "all" else key }, label = { Text(c.label) })
                    }
                }
                if (report != null) {
                    Spacer(Modifier.height(8.dp))
                    AssistChip(onClick = { reportId = null }, label = { Text("Back to all reports") }, trailingIcon = { Icon(Icons.Rounded.Close, null, Modifier.size(16.dp)) })
                }
            }
            if (shown.isEmpty()) item {
                Text(
                    if (q.isNotEmpty()) "No results match \"$q\"." else "Nothing in this filter.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp),
                )
            }
            // Out-of-range results first, as their own group, unless a filter already narrows the list.
            val attention = if (filter == "all" && q.isEmpty()) shown.filter { it.second.outOfRange } else emptyList()
            if (attention.isNotEmpty()) item {
                SectionLabel("Outside the lab's range")
                Spacer(Modifier.height(8.dp))
                MarkerGroup(data, attention, latest, report) { selected = it }
            }
            LabCategory.entries.forEach { cat ->
                val rows = shown.filter { it.second.labCategory == cat && it !in attention }
                    .sortedWith(compareByDescending<Pair<LabReport, LabMarker>> { it.second.outOfRange }.thenBy { it.second.name.lowercase() })
                if (rows.isEmpty()) return@forEach
                item {
                    SectionLabel(cat.label)
                    Spacer(Modifier.height(8.dp))
                    MarkerGroup(data, rows, latest, report) { selected = it }
                }
            }
            item {
                SectionLabel("Reports")
                Text(
                    "Tap one to see only its results.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(8.dp))
                val cs = MaterialTheme.colorScheme
                Group {
                    data.reportsByDate.asReversed().forEachIndexed { i, r ->
                        GroupItem(
                            LabDates.pretty(r.date), i, data.reportsByDate.size,
                            supporting = listOfNotNull(r.lab, if (r.markers.size == 1) "1 result" else "${r.markers.size} results", BodyStory.rangeWords(r.markers)).joinToString(" · "),
                            icon = Icons.Rounded.Description,
                            container = if (r.id == reportId) cs.secondaryContainer else cs.surfaceContainerLow,
                            onClick = { reportId = if (reportId == r.id) null else r.id; filter = "all"; query = "" },
                            trailing = if (vm.demo) null else ({ IconButton(onClick = { deleting = r }) { Icon(Icons.Outlined.Delete, "Delete report") } }),
                        )
                    }
                }
            }
        }
        item { Disclaimer(MEDICAL_DISCLAIMER) }
    }
    deleting?.let { r -> ConfirmDelete("the report from ${LabDates.pretty(r.date)}", onConfirm = { if (reportId == r.id) reportId = null; vm.deleteReport(r.id) }, onDismiss = { deleting = null }) }
}

/** Word-start match ("vit" finds "Vitamin D", not "high sensitivity"); short codes like "ldl" match anywhere in a word. */
private fun matches(text: String, q: String): Boolean {
    val words = text.lowercase().split(Regex("[^a-z0-9₀-₉]+")).filter { it.isNotEmpty() }
    val ql = q.lowercase()
    return text.startsWith(q, true) || words.any { it.startsWith(ql) } || (ql.length <= 4 && text.lowercase().replace(Regex("[^a-z0-9]"), "").startsWith(ql))
}

@Composable
private fun SummaryCard(markers: List<LabMarker>, note: String) {
    val l = BodyStory.labs(markers) ?: return
    SectionCard {
        Text(l.title, style = MaterialTheme.typography.titleLarge)
        LabDots(l.dots, l.title, Modifier.padding(top = 16.dp, bottom = 14.dp))
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MarkerGroup(data: LabsData, rows: List<Pair<LabReport, LabMarker>>, latest: LabReport, report: LabReport?, onOpen: (String) -> Unit) {
    Group {
        rows.forEachIndexed { i, (r, m) ->
            val history = data.history(m.key).map { it.second.value }
            val stale = report == null && r.id != latest.id
            MarkerRow(m, i, rows.size, history, if (stale) LabDates.pretty(r.date) else null) { onOpen(m.key) }
        }
    }
}

/** One result: name, how it sits against the lab's range, its value, and a bar with that range. [from] is set when it isn't from the newest report. */
@Composable
private fun MarkerRow(m: LabMarker, index: Int, count: Int, history: List<Double>, from: String?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val amber = Brand.health.fair
    val out = m.outOfRange
    GroupItem(
        m.name, index, count, supporting = listOfNotNull(statusWord(m.status), from).joinToString(" · "), onClick = onClick,
        trailing = {
            if (history.size >= 2) {
                Sparkline(history, if (out) amber else cs.primary, Modifier.width(48.dp).height(26.dp))
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.widthIn(max = 120.dp), horizontalAlignment = Alignment.End) {
                Text(fmtNum(m.value), style = MaterialTheme.typography.titleLarge.merge(Numeric), color = if (out) amber else cs.onSurface)
                if (m.unit.isNotBlank()) Text(m.unit, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, textAlign = TextAlign.End)
            }
        },
        below = {
            rangeText(m)?.let { range ->
                Row(Modifier.padding(top = 6.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    RangeBar(m, Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    Text(range.removeSuffix(m.unit).trim(), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
            }
        },
    )
}

private fun statusWord(f: LabFlag) = when (f) {
    LabFlag.Normal -> "In range"
    LabFlag.High -> "High"
    LabFlag.Low -> "Low"
    LabFlag.Abnormal -> "Flagged"
    LabFlag.Unknown -> "No range"
}

/**
 * Where a value sits against its reference range: the in-range stretch is the middle of the track, the dot is the
 * value. One-sided ranges ("below 200") put the limit three quarters along.
 */
@Composable
fun RangeBar(m: LabMarker, modifier: Modifier = Modifier) {
    val h = Brand.health
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val out = m.outOfRange
    val words = "${fmtNum(m.value)} ${m.unit}".trim() + ", " + statusWord(m.status).lowercase() + (rangeText(m)?.let { ". Lab range $it" } ?: "")
    Canvas(modifier.height(10.dp).semantics { contentDescription = words }) {
        val lo = m.refLow; val hi = m.refHigh
        val (dMin, dMax, a, b) = when {
            lo != null && hi != null && hi > lo -> { val span = hi - lo; listOf(lo - span * .6, hi + span * .6, lo, hi) }
            hi != null -> listOf(0.0, hi / .75, 0.0, hi)
            lo != null -> { val span = kotlin.math.abs(lo).coerceAtLeast(1e-6); listOf(lo - span * .5, lo + span, lo, lo + span) }
            else -> return@Canvas
        }
        fun x(v: Double) = ((v - dMin) / (dMax - dMin)).coerceIn(0.0, 1.0).toFloat() * size.width
        val ty = size.height / 2; val th = 4.dp.toPx()
        drawRoundRect(track, Offset(0f, ty - th / 2), Size(size.width, th), CornerRadius(th / 2))
        drawRoundRect(h.great.copy(alpha = .55f), Offset(x(a), ty - th / 2), Size((x(b) - x(a)).coerceAtLeast(2f), th), CornerRadius(th / 2))
        val vx = x(m.value).coerceIn(5.dp.toPx(), size.width - 5.dp.toPx())
        drawCircle(Color.White, 5.dp.toPx(), Offset(vx, ty))
        drawCircle(if (out) h.fair else h.great, 4.dp.toPx(), Offset(vx, ty))
    }
}

private fun rangeText(m: LabMarker): String? = when {
    m.refLow != null && m.refHigh != null -> "${fmtNum(m.refLow)}–${fmtNum(m.refHigh)} ${m.unit}"
    m.refHigh != null -> "below ${fmtNum(m.refHigh)} ${m.unit}"
    m.refLow != null -> "above ${fmtNum(m.refLow)} ${m.unit}"
    else -> null
}

@Composable
private fun MarkerDetail(
    vm: LabsViewModel, data: LabsData, ai: Map<String, app.baseline.ai.AiState>, key: String,
    onBack: () -> Unit, onOpenSettings: () -> Unit,
) {
    val history = data.history(key)
    val (lastReport, latest) = history.last()
    val def = Biomarkers.byId(key)
    val color = MaterialTheme.colorScheme.primary
    OverlayPage(latest.name, def?.category?.label ?: latest.labCategory.label, onBack) {
        item {
            ValueText(fmtNum(latest.value), latest.unit, style = MaterialTheme.typography.displayLarge.merge(Numeric))
            RangeChip(latest.status)
            if (latest.refLow != null || latest.refHigh != null) { Spacer(Modifier.height(12.dp)); RangeBar(latest, Modifier.fillMaxWidth()) }
            Spacer(Modifier.height(10.dp))
            Text(
                listOfNotNull(LabDates.pretty(lastReport.date), rangeText(latest)?.let { "Lab range $it" }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            def?.about?.let {
                Spacer(Modifier.height(14.dp))
                Text(it, style = MaterialTheme.typography.lead)
            }
        }
        item {
            val vals = history.map { it.second.value }
            val band = if (latest.refLow != null && latest.refHigh != null) latest.refLow..latest.refHigh else null
            val goal = if (band == null) latest.refHigh ?: latest.refLow else null
            var sel by remember(key) { mutableStateOf<Int?>(null) }
            SectionCard {
                Text(
                    sel?.let { i -> "${LabDates.pretty(history[i].first.date)}  ·  ${fmtNum(vals[i])} ${latest.unit}" }
                        ?: if (history.size == 1) "One result so far" else "${history.size} results",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                val days = history.map { it.first.localDate.toEpochDay() }
                val span = (days.last() - days.first()).coerceAtLeast(1)
                TrendChart(
                    values = vals, color = color,
                    labels = ChartLabels(history.map { LabDates.axis(it.first.date) }, ::fmtNum),
                    band = band, bandLabel = band?.let { "Lab range" }, goal = goal, goalLabel = goal?.let { "Limit ${fmtNum(it)}" },
                    positions = if (history.size > 1) days.map { ((it - days.first()).toFloat() / span) } else null,
                    tooltip = { i -> "${LabDates.pretty(history[i].first.date)}\n${fmtNum(vals[i])} ${latest.unit} · ${when (history[i].second.status) { LabFlag.High -> "high"; LabFlag.Low -> "low"; LabFlag.Normal -> "in range"; LabFlag.Abnormal -> "flagged"; else -> "no range" }}" },
                    onSelect = { sel = it },
                )
                if (band != null || goal != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (band != null) "Shaded: your lab's reference range." else "Dashed line: your lab's reference limit.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            val k = LabAi.markerKey(key, lastReport.id)
            AiCard(
                title = "Explain this result", state = vm.aiState(data, ai, k), ready = vm.aiReady || data.notes[k] != null,
                onAsk = { vm.explain(k, LabAi.markerPrompt(data, key)) }, onOpenSettings = onOpenSettings,
                idleHint = "What it means for you and what moves it", footer = "Written by Gemini from your values only. Not medical advice.",
            )
        }
        if (history.size > 1) item {
            SectionLabel("History")
            Spacer(Modifier.height(8.dp))
            Group {
                history.asReversed().forEachIndexed { i, (r, m) ->
                    GroupItem(
                        LabDates.pretty(r.date), i, history.size, supporting = listOfNotNull(statusWord(m.status), r.lab).joinToString(" · "),
                        trailing = {
                            Text(
                                "${fmtNum(m.value)} ${m.unit}".trim(), style = MaterialTheme.typography.titleMedium.merge(Numeric),
                                color = if (m.outOfRange) Brand.health.fair else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                    )
                }
            }
        }
        item { Disclaimer(MEDICAL_DISCLAIMER) }
    }
}
