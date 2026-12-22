package app.baseline.ui.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.baseline.AppViewModel
import app.baseline.Model
import app.baseline.ai.Brief
import app.baseline.ai.BriefService
import app.baseline.data.Source
import app.baseline.data.holdSleepDetail
import app.baseline.data.showNumbers
import app.baseline.insight.InsightEngine
import app.baseline.insight.Level
import app.baseline.insight.Verb
import app.baseline.insight.todayHeadline
import app.baseline.ui.charts.Gauge
import app.baseline.ui.common.Fmt
import app.baseline.ui.common.RefreshablePage
import app.baseline.ui.common.Space
import app.baseline.ui.story.Metric
import app.baseline.ui.theme.Brand
import app.baseline.ui.theme.ringValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime

@Composable
fun TodayScreen(
    m: Model, onRefresh: () -> Unit, onSettings: () -> Unit, onMetric: (Metric) -> Unit, onTab: (Int) -> Unit,
    onSync: () -> Unit = {}, onOpenZepp: () -> Unit = {}, onRecap: () -> Unit = {},
) {
    // Days back from today (0 = today). A past day is the same engine, run as of that evening.
    var back by rememberSaveable { mutableIntStateOf(0) }
    val oldest = remember(m) { m.data.summary?.days?.minOfOrNull { it.localDate }?.let { java.time.temporal.ChronoUnit.DAYS.between(it, m.insights.today).toInt() } ?: 0 }
    val past by produceState<Model?>(null, m, back) {
        value = if (back == 0) null else withContext(Dispatchers.Default) {
            val day = m.insights.today.minusDays(back.toLong())
            val at = day.atTime(23, 59).atZone(m.insights.zone).toInstant()
            InsightEngine(m.data.summary!!, m.settings, at, m.journal).let { e -> m.copy(engine = e, insights = e.compute()) }
        }
    }
    if (back > 0) {
        val pm = past
        if (pm == null || pm.insights.today != m.insights.today.minusDays(back.toLong())) {
            RefreshablePage(false, onRefresh) {
                item { Header(m, onSettings, onTakeItEasy = {}, back = back, oldest = oldest, onDay = { back = it }) }
                item { Box(Modifier.fillMaxWidth().padding(top = 80.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            }
        } else PastDay(pm, back, oldest, onDay = { back = it }, onSettings, onMetric, onTab)
        return
    }
    val fresh = freshnessOf(m)
    // The activity-scoped view model (same instance AppRoot uses) for check-ins and modes.
    val vm: AppViewModel = viewModel()
    var showWhy by rememberSaveable { mutableStateOf(false) }
    var showModes by rememberSaveable { mutableStateOf(false) }
    // The day the review sheet is open for (ISO), or null. A notification can ask for today's.
    var reviewDay by rememberSaveable { mutableStateOf<String?>(null) }
    val askedPage by vm.requestedPage.collectAsStateWithLifecycle()
    LaunchedEffect(askedPage) {
        if (askedPage == app.baseline.PAGE_REVIEW_TODAY) { reviewDay = m.insights.today.toString(); vm.consumePage() }
    }
    val mode = m.insights.mode
    RefreshablePage(m.data.refreshing || m.data.syncing, onRefresh) {
        item { Header(m, onSettings, onTakeItEasy = { showModes = true }, back = 0, oldest = oldest, onDay = { back = it }) }
        item { app.baseline.update.UpdateBanner() }
        if (mode != null) item { ModeBanner(mode, m, onOff = { vm.setMode(null) }) }
        item { Hero(m, onWhy = { showWhy = true }) }
        if (fresh.showCard) item {
            FreshnessCard(m, fresh, onSync, onOpenZepp, onDismiss = {
                m.data.summary?.freshness?.lastReadingAt?.let { t -> vm.update { it.copy(syncCardDismissedFor = t) } }
            })
        }
        item { DayStory(m, localHour(m), past = false, onTab) }
        // Quiet offers sit after the day itself: yesterday's check-in, the weekly recap, the written brief.
        if (wantsReview(m)) item {
            ReviewRow(onOpen = { reviewDay = m.insights.today.minusDays(1).toString() }, onDismiss = { vm.markReviewed(m.insights.today.minusDays(1)) })
        }
        val weekEnd = app.baseline.insight.Recap.weekEnd(m.insights.today).toString()
        if (app.baseline.insight.Recap.offeredOn(m.insights.today, localHour(m)) && m.settings.recapSeenFor != weekEnd) item {
            app.baseline.ui.recap.RecapRow(onRecap)
        }
        if (m.settings.aiEnabled && m.settings.geminiKey.isNotBlank() && m.settings.briefOnToday && m.settings.briefHiddenOn != m.insights.today.toString()) item {
            BriefCard(m, onHide = { vm.update { it.copy(briefHiddenOn = m.insights.today.toString()) } })
        }
        item { Comparisons(m, onMetric) }
        item { Freshness(m) }
    }
    if (showWhy) WhySheet(m, onHistory = { showWhy = false; onMetric(Metric.Readiness) }, onDismiss = { showWhy = false })
    if (showModes) ModeSheet(mode, onPick = { vm.setMode(it); showModes = false }, onDismiss = { showModes = false })
    reviewDay?.let { iso ->
        val d = java.time.LocalDate.parse(iso)
        ReviewSheet(
            m.journal, d, isToday = d == m.insights.today,
            onFocusDone = { vm.setFocusDone(d, it) }, onTags = { vm.setTags(d, it) },
            onClose = { vm.markReviewed(d); reviewDay = null },
        )
    }
}

/** A finished day: its verdict, sleep, movement and overnight signals. No check-in, sync or brief. */
@Composable
private fun PastDay(m: Model, back: Int, oldest: Int, onDay: (Int) -> Unit, onSettings: () -> Unit, onMetric: (Metric) -> Unit, onTab: (Int) -> Unit) {
    var showWhy by rememberSaveable { mutableStateOf(false) }
    RefreshablePage(false, {}) {
        item { Header(m, onSettings, onTakeItEasy = {}, back = back, oldest = oldest, onDay = onDay) }
        item { Hero(m, onWhy = { showWhy = true }, past = true) }
        item { DayStory(m, localHour(m), past = true, onTab) }
        item { Comparisons(m, onMetric) }
    }
    if (showWhy) WhySheet(m, onHistory = { showWhy = false; onMetric(Metric.Readiness) }, onDismiss = { showWhy = false })
}

/** Local hour in the data's timezone, for the "hold sleep until noon" option. */
private fun localHour(m: Model) = ZonedDateTime.now(m.insights.zone).hour

/** The date with arrows to step through earlier days, and the two things you reach from here. */
@Composable
private fun Header(m: Model, onSettings: () -> Unit, onTakeItEasy: () -> Unit, back: Int, oldest: Int, onDay: (Int) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onDay(back + 1) }, enabled = back < oldest, modifier = Modifier.offset(x = (-10).dp)) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous day", modifier = Modifier.size(22.dp))
        }
        Text(
            Fmt.fullDate(m.insights.today), style = MaterialTheme.typography.titleSmall, color = muted,
            modifier = Modifier.weight(1f).offset(x = (-14).dp),
        )
        if (back > 0) {
            IconButton(onClick = { onDay(back - 1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next day", tint = muted, modifier = Modifier.size(22.dp)) }
            FilledTonalButton(onClick = { onDay(0) }) { Text("Today") }
            return@Row
        }
        IconButton(onClick = onTakeItEasy) {
            Icon(m.insights.mode?.let { modeIcon(it.mode) } ?: Icons.Rounded.Spa, "Taking it easy?", tint = if (m.insights.mode != null) MaterialTheme.colorScheme.primary else muted)
        }
        IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Settings", tint = muted) }
    }
}

/** The day in one sentence, with the readiness ring beside it. Both open "why this score". */
@Composable
private fun Hero(m: Model, onWhy: () -> Unit, past: Boolean = false) {
    val r = m.insights.readiness
    val h = Brand.health
    val cs = MaterialTheme.colorScheme
    val numbers = m.settings.showNumbers()
    val tint = if (r.level == Level.Unknown) cs.primary else h.of(r.level)
    val shown = r.score ?: r.zeppScore
    val counted by animateIntAsState(shown ?: 0, tween(1100), label = "score")
    val headline = todayHeadline(
        r.verb, r.calibratingNights != null, m.insights.sleep.level, m.insights.mode?.mode, m.insights.illnessFlag,
        holdSleep = !past && m.settings.holdSleepDetail(localHour(m)), past = past,
    )
    val chips = listOfNotNull(readinessChip(m), if (numbers && r.score == null && r.zeppScore != null) "Zepp's score" else null)
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable(onClickLabel = "See why", onClick = onWhy).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                buildAnnotatedString {
                    append(headline.before)
                    withStyle(SpanStyle(color = tint)) { append(headline.accent) }
                    append(headline.after)
                },
                style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() },
            )
            if (chips.isNotEmpty()) FlowRow(
                Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) { chips.forEach { QuietChip(it) } }
        }
        Spacer(Modifier.width(16.dp))
        val spoken = when {
            !numbers -> "Readiness: ${r.headline}"
            shown == null -> "No readiness score yet"
            r.score == null -> "Zepp readiness score $shown of 100"
            else -> "Readiness $shown of 100"
        }
        // Calm mode: the arc is a coarse picture of the verdict and the number becomes a sign.
        Gauge(
            if (numbers) shown?.let { it / 100f } else verbFraction(r.verb), listOf(tint),
            Modifier.size(88.dp).clearAndSetSemantics { contentDescription = spoken }, stroke = 9.dp,
        ) {
            if (numbers) Text(if (shown == null) "–" else "$counted", style = MaterialTheme.typography.ringValue)
            else Icon(
                when (r.verb) { Verb.Push, Verb.Ready -> Icons.Rounded.Check; Verb.Easy -> Icons.Rounded.Spa; Verb.Recover -> Icons.Rounded.SelfImprovement; null -> Icons.Rounded.Timelapse },
                null, tint = tint, modifier = Modifier.size(32.dp),
            )
        }
    }
}

@Composable
private fun BriefCard(m: Model, onHide: () -> Unit) {
    val ctx = LocalContext.current
    val date = m.insights.today.toString()
    var brief by remember(date) { mutableStateOf<Brief?>(BriefService.cached(ctx, date)) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun run() {
        busy = true; error = null
        scope.launch {
            BriefService.generate(ctx, m.insights, m.settings.geminiKey, m.settings.geminiModel)
                .onSuccess { brief = it }.onFailure { error = it.message }
            busy = false
        }
    }
    LaunchedEffect(date) { if (brief == null) run() }
    val cs = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = cs.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 18.dp, top = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = cs.onSecondaryContainer, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Your brief", style = MaterialTheme.typography.titleSmall, color = cs.onSecondaryContainer, modifier = Modifier.weight(1f))
                if (busy) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = cs.onSecondaryContainer) }
                else IconButton(onClick = { run() }) { Icon(Icons.Rounded.Refresh, "Write it again", tint = cs.onSecondaryContainer, modifier = Modifier.size(20.dp)) }
                IconButton(onClick = onHide, modifier = Modifier.offset(x = 12.dp)) { Icon(Icons.Rounded.Close, "Hide for today", tint = cs.onSecondaryContainer, modifier = Modifier.size(20.dp)) }
            }
            AnimatedVisibility(brief != null || error != null) {
                Text(error ?: brief?.text.orEmpty(), style = MaterialTheme.typography.bodyLarge, color = if (error != null) cs.error else cs.onSecondaryContainer)
            }
            if (brief == null && error == null && !busy) TextButton(onClick = { run() }) { Text("Write today's brief") }
            if (brief != null) Text(
                "Closing it hides it until tomorrow. Turn it off in Settings, under AI.",
                style = MaterialTheme.typography.labelSmall, color = cs.onSecondaryContainer.copy(alpha = .75f), modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** How current the data is, and whether a manual cloud sync makes sense right now. */
private data class FreshnessInfo(
    val readingAgeMin: Long?,
    val cloudCheckAgeMin: Long?,
    val stale: Boolean,
    val canSync: Boolean,
    val showCard: Boolean,
)

/** The watch only reaches the cloud when the Zepp app opens, so a few hours old is normal; past this we nudge. */
private const val STALE_AFTER_MIN = 240L

private fun freshnessOf(m: Model): FreshnessInfo {
    val s = m.data.summary
    val now = System.currentTimeMillis() / 1000
    val readingAge = s?.freshness?.lastReadingAt?.let { (now - it) / 60 }
    val checked = listOfNotNull(s?.freshness?.libraryModifiedAt, m.data.syncedAt).maxOrNull()
    val checkAge = checked?.let { (now - it) / 60 }
    val live = m.data.source == Source.Live || m.data.source == Source.Cached
    val stale = live && (readingAge == null || readingAge > STALE_AFTER_MIN)
    val canSync = live && s?.capabilities?.sync == true && !m.data.syncing &&
        (checkAge == null || checkAge * 60 >= app.baseline.SYNC_AFTER_SEC)
    // Closing the card keeps it away until a newer reading arrives.
    val dismissed = s?.freshness?.lastReadingAt != null && s.freshness.lastReadingAt == m.settings.syncCardDismissedFor
    return FreshnessInfo(readingAge, checkAge, stale, canSync, showCard = (stale && !dismissed) || m.data.syncing || m.data.syncNote != null)
}

private fun ageText(min: Long?): String = when {
    min == null -> "never"
    min < 2 -> "just now"
    min < 60 -> "$min min ago"
    min < 48 * 60 -> "${min / 60} h ago"
    else -> "${min / 1440} days ago"
}

/** Package names of the Zepp phone apps (global Zepp, and Zepp Life). */
private val ZEPP_PACKAGES = listOf("com.huami.watch.hmwatchmanager", "com.xiaomi.hm.health")

@Composable
private fun FreshnessCard(m: Model, f: FreshnessInfo, onSync: () -> Unit, onOpenZepp: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val zeppIntent = remember { ZEPP_PACKAGES.firstNotNullOfOrNull { ctx.packageManager.getLaunchIntentForPackage(it) } }
    Surface(shape = MaterialTheme.shapes.large, color = cs.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (m.data.syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Sync, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    when {
                        m.data.syncing -> "Pulling from the Zepp cloud…"
                        f.stale -> "Last watch reading ${ageText(f.readingAgeMin)}"
                        else -> "Up to date"
                    },
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                )
                if (!m.data.syncing) IconButton(onClick = onDismiss, modifier = Modifier.offset(x = 12.dp)) {
                    Icon(Icons.Rounded.Close, "Hide until the next reading", tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            Text(
                m.data.syncNote ?: "Open the Zepp app so your watch syncs, then pull the latest here.",
                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
            )
            if (!m.data.syncing) FlowRow(
                Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(Space.gap),
            ) {
                if (zeppIntent != null) OutlinedButton(onClick = { onOpenZepp(); ctx.startActivity(zeppIntent) }) { Text("Open Zepp") }
                if (f.canSync) Button(onClick = onSync) { Text("Sync now") }
                else if (m.data.summary?.capabilities?.sync == true) {
                    Text("Zepp cloud checked ${ageText(f.cloudCheckAgeMin)}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(vertical = 14.dp))
                }
            }
        }
    }
}

@Composable
private fun Freshness(m: Model) {
    val s = m.data.summary ?: return
    val text = when {
        m.data.source == Source.Demo -> "Demo data · a fictional person"
        m.data.error != null -> "Offline · showing your last copy · ${m.data.error}"
        else -> "Latest reading ${Fmt.ago(s.freshness.lastReadingAt)} · Zepp cloud checked ${Fmt.ago(listOfNotNull(s.freshness.libraryModifiedAt, m.data.syncedAt).maxOrNull())}"
    }
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp))
}
