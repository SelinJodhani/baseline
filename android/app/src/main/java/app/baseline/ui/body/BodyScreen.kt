package app.baseline.ui.body

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.baseline.Model
import app.baseline.labs.BodyStory
import app.baseline.labs.LabsViewModel
import app.baseline.labs.ui.LabsEntries
import app.baseline.ui.common.Chevron
import app.baseline.ui.common.Group
import app.baseline.ui.common.GroupItem
import app.baseline.ui.common.RefreshablePage
import app.baseline.ui.common.ScreenTitle
import app.baseline.ui.healthspan.HealthspanEntry
import app.baseline.ui.story.Metric

/** Body: what the scans show, the lab results, and four signals against your normal. Everything else is one tap away. */
@Composable
fun BodyScreen(
    m: Model, onRefresh: () -> Unit, onMetric: (Metric) -> Unit, onLabs: () -> Unit = {}, onBodyComp: () -> Unit = {},
    onHealthspan: () -> Unit = {}, onSeeAll: () -> Unit = {}, labsVm: LabsViewModel = viewModel(),
) {
    val data by labsVm.data.collectAsStateWithLifecycle()
    val composition = remember(data) { BodyStory.composition(data.scans) }
    val labs = remember(data) { BodyStory.labs(data) }
    RefreshablePage(m.data.refreshing || m.data.syncing, onRefresh) {
        item { ScreenTitle("Body", BodyStory.lead(composition)) }
        if (composition != null) item { CompositionCard(composition, onBodyComp) }
        else if (m.insights.weightTrend.isNotEmpty()) item { WeightCard(m) { onMetric(Metric.Weight) } }
        if (labs != null) item { LabsCard(labs, onLabs) }
        // What's still missing stays a quiet row.
        if (composition == null || labs == null) item { LabsEntries(data, bodyComp = composition == null, labs = labs == null, onLabs, onBodyComp) }
        item { BodyComparisons(m, onMetric) }
        item {
            Group(Modifier.padding(top = 8.dp)) {
                HealthspanEntry(m, 0, 2, onHealthspan)
                GroupItem("See all", 1, 2, supporting = "Every metric, your week and patterns", icon = Icons.Rounded.GridView, onClick = onSeeAll, trailing = { Chevron() })
            }
        }
    }
}
