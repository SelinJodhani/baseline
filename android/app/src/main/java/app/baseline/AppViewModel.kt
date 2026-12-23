package app.baseline

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.baseline.data.AppSettings
import app.baseline.data.DataState
import app.baseline.data.DemoData
import app.baseline.data.Journal
import app.baseline.data.LifeMode
import app.baseline.data.Repository
import app.baseline.data.Workout
import app.baseline.data.WorkoutLoad
import app.baseline.insight.Focus
import app.baseline.notify.Notifier
import app.baseline.insight.InsightEngine
import app.baseline.insight.Insights
import app.baseline.insight.Patterns
import app.baseline.widget.TodayWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Everything a screen needs: the engine (for series), its computed judgements, and the data state. */
data class Model(
    val engine: InsightEngine,
    val insights: Insights,
    val data: DataState,
    val settings: AppSettings,
    val journal: Journal = Journal(),
)

const val SYNC_AFTER_SEC = 10 * 60L
/** The app lock comes back after this long away. */
const val RELOCK_AFTER_MS = 60_000L

/** Intent extra naming a page to open; values below. */
const val EXTRA_PAGE = "baseline.page"
const val PAGE_RECAP = "recap"
/** The tag sheet for today (from the evening notification). */
const val PAGE_REVIEW_TODAY = "review_today"

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val baseline = app as BaselineApp
    private val store = baseline.store
    private val repo = baseline.repository
    private val journalStore = baseline.journal

    val settings: StateFlow<AppSettings?> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val data: StateFlow<DataState> = repo.state

    val model: StateFlow<Model?> = combine(repo.state, store.settings, journalStore.journal) { d, s, j0 ->
        // Demo mode shows a demo journal (tags, answers) underneath whatever you tap yourself.
        val j = if (s.demo) DemoData.journal().let { demo -> j0.copy(entries = demo.entries + j0.entries) } else j0
        d.summary?.let { sum -> InsightEngine(sum, s, journal = j).let { e -> Model(e, e.compute(), d, s, j) } }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Patterns (tags → next night), recomputed off the main thread when the data or journal changes. */
    val patterns: StateFlow<Patterns.Result?> = model
        .map { m -> m?.let { Patterns.compute(it.engine, it.journal, it.insights.today) } }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The local date journal entries are filed under: the data's own "today" (its timezone), else the phone's. */
    private fun journalDay(): LocalDate = model.value?.insights?.today ?: LocalDate.now()

    /** Turn Rest / Sick / Travel mode on from today, or off with null. */
    fun setMode(mode: LifeMode?) = viewModelScope.launch {
        val d = journalDay()
        journalStore.update { it.withMode(mode, d) }
        TodayWidget.updateAll(getApplication())
    }

    /** Answer "Did you?" for [d]'s suggestion (null clears it). */
    fun setFocusDone(d: LocalDate, done: Boolean?) = viewModelScope.launch { journalStore.update { it.withFocusDone(d, done) } }

    /** Replace [d]'s context tags. */
    fun setTags(d: LocalDate, tags: List<String>) = viewModelScope.launch { journalStore.update { it.withTags(d, tags) } }

    /** The review row for [d] was answered or waved away; don't ask again. */
    fun markReviewed(d: LocalDate) = viewModelScope.launch { journalStore.update { it.withReviewed(d) } }

    init {
        // Remember the day's first real suggestion so tomorrow can ask "Did you?" about it.
        viewModelScope.launch {
            model.collect { m ->
                val i = m?.insights ?: return@collect
                val kind = i.focus.kind
                if (i.mode != null || kind == Focus.Kind.Calibrate || kind == Focus.Kind.Sick) return@collect
                if (m.journal.entry(i.today)?.focus == null) journalStore.update { it.withFocus(i.today, i.focus.title) }
            }
        }
        viewModelScope.launch {
            repo.loadInitial()
            val s = store.settings.first()
            if (s.onboarded) refresh()
        }
    }

    fun refresh() = viewModelScope.launch {
        if (repo.refresh() == null) {
            TodayWidget.updateAll(getApplication())
            if (!previewsPublished) { previewsPublished = true; TodayWidget.publishPreviews(getApplication()) }
            baseline.healthSync.kick()
        }
    }

    /** The series behind one workout, for its page. */
    suspend fun workoutDetail(w: Workout): WorkoutLoad = repo.workoutDetail(w)

    /** Pull from the Zepp cloud through the bridge (when allowed), then refresh. */
    fun syncNow() = viewModelScope.launch {
        repo.syncFromCloud()
        TodayWidget.updateAll(getApplication())
        baseline.healthSync.kick(minGapSec = 60)
    }

    /**
     * Pull-to-refresh: if the bridge hasn't checked the Zepp cloud for a while, sync first; otherwise just
     * re-read the bridge (cheap, cached).
     */
    fun pullToRefresh() {
        val s = data.value.summary
        val now = Repository.nowSec()
        val libraryAge = s?.freshness?.libraryModifiedAt?.let { now - it } ?: Long.MAX_VALUE
        if (s?.capabilities?.sync == true && libraryAge > SYNC_AFTER_SEC) syncNow() else refresh()
    }

    /** Set when the user jumps to the Zepp app from here; coming back triggers a cloud sync. */
    var syncOnReturn = false

    fun onResumed() {
        if (syncOnReturn) { syncOnReturn = false; syncNow() } else refresh()
    }

    fun connect(url: String, token: String) = viewModelScope.launch {
        // Check-ins made while exploring demo data aren't yours; don't carry them over.
        if (store.settings.first().demo) journalStore.clear()
        store.update { it.copy(serverUrl = url.trim().trimEnd('/'), token = token.trim(), demo = false, hcOnly = false, onboarded = true) }
        repo.clear()
        repo.refresh()
        TodayWidget.updateAll(getApplication())
    }

    /** No server: read everything from Health Connect on this phone. Permissions are granted before this is called. */
    fun startHealthConnect() = viewModelScope.launch {
        if (store.settings.first().demo) journalStore.clear()
        store.update { it.copy(hcOnly = true, demo = false, serverUrl = "", token = "", healthConnect = false, onboarded = true) }
        repo.clear()
        repo.refresh()
        TodayWidget.updateAll(getApplication())
    }

    fun startDemo() = viewModelScope.launch {
        store.update { it.copy(demo = true, hcOnly = false, onboarded = true) }
        repo.enterDemo()
        TodayWidget.updateAll(getApplication())
    }

    fun signOut() = viewModelScope.launch {
        store.update {
            AppSettings(
                theme = it.theme, dynamicColor = it.dynamicColor, sleepNeedMin = it.sleepNeedMin, stepGoal = it.stepGoal,
                weeklyActiveGoal = it.weeklyActiveGoal, calmMode = it.calmMode, holdSleepScoreUntilAfternoon = it.holdSleepScoreUntilAfternoon,
                notifyMorning = it.notifyMorning, notifyMorningUnusualOnly = it.notifyMorningUnusualOnly, notifySignals = it.notifySignals,
                notifyWindDown = it.notifyWindDown, notifyEvening = it.notifyEvening, eveningMinute = it.eveningMinute,
                notifyRecap = it.notifyRecap, quietStartMin = it.quietStartMin, quietEndMin = it.quietEndMin,
                appLock = it.appLock, hideInRecents = it.hideInRecents,
            )
        }
        journalStore.clear()
        repo.clear()
        TodayWidget.updateAll(getApplication())
    }

    /** App lock: true until the user unlocks; set again after a minute away. Only shown when the lock is on. */
    private val _locked = kotlinx.coroutines.flow.MutableStateFlow(true)
    val locked: StateFlow<Boolean> = _locked
    private var backgroundAt = 0L
    fun unlock() { _locked.value = false }
    fun onBackground() { backgroundAt = System.currentTimeMillis() }
    fun onForeground() {
        if (backgroundAt > 0 && System.currentTimeMillis() - backgroundAt > RELOCK_AFTER_MS) _locked.value = true
    }

    private var previewsPublished = false
    private val _requestedTab = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)
    /** A tab a widget asked to open; AppRoot consumes it. */
    val requestedTab: StateFlow<Int?> = _requestedTab
    fun openTab(tab: Int) { _requestedTab.value = tab }
    fun consumeTab() { _requestedTab.value = null }

    private val _requestedPage = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** A page a notification asked to open ([PAGE_RECAP], [PAGE_REVIEW_TODAY]); AppRoot consumes it. */
    val requestedPage: StateFlow<String?> = _requestedPage
    fun openPage(page: String) { _requestedPage.value = page }
    fun consumePage() { _requestedPage.value = null }

    /** A pairing link the user opened: (url, token) to prefill the connect form. */
    val pairing = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, String>?>(null)
    fun pair(url: String, token: String) { pairing.value = url to token }

    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
        store.update(transform)
        TodayWidget.updateAll(getApplication()) // calm mode / targets change what widgets show
        Notifier.reschedule(getApplication()) // notification times follow the settings
    }

    suspend fun test(url: String, token: String): String? = Repository.testConnection(url.trim(), token.trim())
}
