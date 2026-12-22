package app.baseline.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.baseline.AppViewModel
import app.baseline.ui.activity.ActivityScreen
import app.baseline.ui.activity.WorkoutScreen
import app.baseline.ui.common.EmptyState
import app.baseline.ui.onboarding.ConnectScreen
import app.baseline.ui.settings.SettingsScreen
import app.baseline.ui.sleep.SleepScreen
import app.baseline.ui.theme.BaselineTheme
import app.baseline.ui.today.TodayScreen
import app.baseline.ui.body.AllMetricsScreen
import app.baseline.ui.body.BodyScreen
import app.baseline.ui.story.Metric
import app.baseline.ui.story.StoryScreen
import app.baseline.labs.ui.BodyCompScreen
import app.baseline.labs.ui.LabsScreen

private data class Tab(val label: String, val icon: ImageVector, val selected: ImageVector)

private val tabs = listOf(
    Tab("Today", Icons.Outlined.WbSunny, Icons.Rounded.WbSunny),
    Tab("Sleep", Icons.Outlined.Bedtime, Icons.Rounded.Bedtime),
    Tab("Body", Icons.Outlined.FavoriteBorder, Icons.Rounded.Favorite),
    Tab("Move", Icons.Outlined.DirectionsRun, Icons.Rounded.DirectionsRun),
)

@Composable
fun AppRoot(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings
    BaselineTheme(mode = s?.theme ?: "system", dynamic = s?.dynamicColor ?: true) {
        when {
            s == null -> Box(Modifier.fillMaxSize())
            !s.onboarded -> {
                val pairing by vm.pairing.collectAsStateWithLifecycle()
                ConnectScreen(vm, initialUrl = pairing?.first ?: s.serverUrl, initialToken = pairing?.second.orEmpty(), onBack = null)
            }
            else -> androidx.compose.runtime.CompositionLocalProvider(
                app.baseline.ai.LocalAiHidden provides app.baseline.ai.AiHidden(s.aiHidden) { title, hide ->
                    vm.update { it.copy(aiHidden = if (hide) it.aiHidden + title else it.aiHidden - title) }
                },
            ) {
                val locked by vm.locked.collectAsStateWithLifecycle()
                Box(Modifier.fillMaxSize()) {
                    Main(vm)
                    if (s.appLock && locked) app.baseline.ui.lock.LockScreen(onUnlocked = { vm.unlock() })
                }
            }
        }
    }
}

@Composable
private fun Main(vm: AppViewModel) {
    val model by vm.model.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showConnect by rememberSaveable { mutableStateOf(false) }
    var story by rememberSaveable { mutableStateOf<Metric?>(null) }
    var showLabs by rememberSaveable { mutableStateOf(false) }
    var showBodyComp by rememberSaveable { mutableStateOf(false) }
    var showHealthspan by rememberSaveable { mutableStateOf(false) }
    var showRecap by rememberSaveable { mutableStateOf(false) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var workout by rememberSaveable { mutableStateOf<String?>(null) }
    // Move keeps its scroll position under a page opened from it; going to another tab starts it at the top again.
    val moveState = rememberSaveableStateHolder()
    LaunchedEffect(tab) { if (tab != 3) moveState.removeState("move") }
    val pairing by vm.pairing.collectAsStateWithLifecycle()
    LaunchedEffect(pairing) { if (pairing != null) { showConnect = true } }
    val requested by vm.requestedTab.collectAsStateWithLifecycle()
    LaunchedEffect(requested) {
        requested?.let { tab = it.coerceIn(0, 3); story = null; showLabs = false; showBodyComp = false; showHealthspan = false; showSettings = false; showConnect = false; showRecap = false; showAll = false; workout = null; vm.consumeTab() }
    }
    val page by vm.requestedPage.collectAsStateWithLifecycle()
    LaunchedEffect(page) {
        val p = page ?: return@LaunchedEffect
        story = null; showLabs = false; showBodyComp = false; showHealthspan = false; showSettings = false; showConnect = false; showAll = false; workout = null
        when (p) {
            app.baseline.PAGE_RECAP -> { showRecap = true; vm.consumePage() }
            app.baseline.PAGE_REVIEW_TODAY -> { showRecap = false; tab = 0 } // Today opens the sheet and consumes it
            else -> vm.consumePage()
        }
    }

    BackHandler(enabled = showRecap || showSettings || showConnect || showLabs || showBodyComp || showHealthspan || story != null || showAll || workout != null || tab != 0) {
        when {
            showConnect -> showConnect = false
            showSettings -> showSettings = false
            showRecap -> showRecap = false
            showLabs -> showLabs = false
            showBodyComp -> showBodyComp = false
            showHealthspan -> showHealthspan = false
            story != null -> story = null
            showAll -> showAll = false
            workout != null -> workout = null
            else -> tab = 0
        }
    }

    AnimatedContent(
        targetState = when { showRecap -> 8; showConnect -> 7; showSettings -> 6; showLabs -> 5; showBodyComp -> 4; showHealthspan -> 3; story != null -> 2; showAll -> 1; workout != null -> 9; else -> 0 },
        transitionSpec = {
            if (targetState > initialState) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith fadeOut()
            else fadeIn() togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
        },
        label = "overlay",
    ) { layer ->
        when (layer) {
            9 -> model?.let { m -> workout?.let { id -> WorkoutScreen(m, id, load = { w -> vm.workoutDetail(w) }, onBack = { workout = null }) } } ?: Box(Modifier.fillMaxSize())
            8 -> model?.let { m ->
                app.baseline.ui.recap.RecapScreen(m, onBack = { showRecap = false }, onSeen = { end -> if (vm.settings.value?.recapSeenFor != end) vm.update { it.copy(recapSeenFor = end) } })
            } ?: Box(Modifier.fillMaxSize())
            7 -> ConnectScreen(
                vm, initialUrl = pairing?.first ?: vm.settings.value?.serverUrl.orEmpty(), initialToken = pairing?.second.orEmpty(),
                onBack = { showConnect = false; vm.pairing.value = null }, onDone = { showConnect = false; showSettings = false; vm.pairing.value = null },
            )
            6 -> SettingsScreen(vm, onBack = { showSettings = false }, onConnect = { showConnect = true })
            5 -> LabsScreen(onBack = { showLabs = false }, onOpenSettings = { showSettings = true })
            4 -> BodyCompScreen(onBack = { showBodyComp = false }, onOpenSettings = { showSettings = true })
            3 -> model?.let { m ->
                app.baseline.ui.healthspan.HealthspanScreen(
                    m, onBack = { showHealthspan = false }, onOpenSettings = { showSettings = true }, onLabs = { showLabs = true },
                    onMetric = { story = it; showHealthspan = false },
                )
            } ?: Box(Modifier.fillMaxSize())
            2 -> model?.let { m -> story?.let { StoryScreen(m, it, onBack = { story = null }, onOpenSettings = { showSettings = true }) } } ?: Box(Modifier.fillMaxSize())
            1 -> model?.let { m -> AllMetricsScreen(m, onBack = { showAll = false }, onMetric = { story = it }, onRecap = { showRecap = true }) } ?: Box(Modifier.fillMaxSize())
            else -> Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        tabs.forEachIndexed { i, t ->
                            NavigationBarItem(
                                selected = tab == i,
                                onClick = { tab = i },
                                icon = { Icon(if (tab == i) t.selected else t.icon, null) },
                                label = { Text(t.label) },
                            )
                        }
                    }
                },
            ) { pad ->
                val m = model
                val inner = PaddingValues(bottom = pad.calculateBottomPadding())
                if (m == null) {
                    Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
                        // A failed refresh only matters when there's no saved copy to show; otherwise keep loading.
                        if (data.error != null && data.summary == null) EmptyState(data.error!!, onRetry = { vm.refresh() }, onSettings = { showSettings = true })
                        else CircularProgressIndicator()
                    }
                } else {
                    Box(Modifier.fillMaxSize().padding(inner)) {
                        val openSettings = { showSettings = true }
                        val openMetric: (Metric) -> Unit = { story = it }
                        AnimatedContent(tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab") { t ->
                            when (t) {
                                0 -> TodayScreen(
                                    m, onRefresh = { vm.pullToRefresh() }, onSettings = openSettings, onMetric = openMetric, onTab = { tab = it },
                                    onSync = { vm.syncNow() }, onOpenZepp = { vm.syncOnReturn = true }, onRecap = { showRecap = true },
                                )
                                1 -> SleepScreen(m, onRefresh = { vm.pullToRefresh() }, onMetric = openMetric)
                                2 -> BodyScreen(m, onRefresh = { vm.pullToRefresh() }, onMetric = openMetric, onLabs = { showLabs = true }, onBodyComp = { showBodyComp = true }, onHealthspan = { showHealthspan = true }, onSeeAll = { showAll = true })
                                else -> moveState.SaveableStateProvider("move") {
                                    ActivityScreen(m, onRefresh = { vm.pullToRefresh() }, onMetric = openMetric, onWorkout = { workout = it })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
