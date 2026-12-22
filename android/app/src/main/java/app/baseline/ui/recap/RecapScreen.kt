package app.baseline.ui.recap

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.baseline.Model
import app.baseline.insight.Level
import app.baseline.insight.Patterns
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.baseline.insight.Recap
import app.baseline.labs.ui.OverlayPage
import app.baseline.ui.common.Chevron
import app.baseline.ui.common.Group
import app.baseline.ui.common.GroupItem
import app.baseline.ui.common.SectionCard
import app.baseline.ui.theme.Brand

/** The recap for the week [Recap.weekEnd] points at on the model's today. */
fun recapOf(m: Model, patterns: Patterns.Result?): Recap {
    val end = Recap.weekEnd(m.insights.today)
    return Recap.of(m.engine, m.insights, m.journal, end, patterns?.let(Patterns::tip))
}

private fun areaIcon(a: Recap.Area): ImageVector = when (a) {
    Recap.Area.Sleep -> Icons.Rounded.Bedtime
    Recap.Area.Recovery -> Icons.Rounded.Favorite
    Recap.Area.Movement -> Icons.AutoMirrored.Rounded.DirectionsRun
}

@Composable
fun RecapScreen(m: Model, onBack: () -> Unit, onSeen: (String) -> Unit) {
    val vm: app.baseline.AppViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val patterns by vm.patterns.collectAsStateWithLifecycle()
    val r = remember(m, patterns) { recapOf(m, patterns) }
    LaunchedEffect(r.end) { onSeen(r.end.toString()) }
    val cs = MaterialTheme.colorScheme
    val h = Brand.health
    OverlayPage("Your week", r.range, onBack) {
        item {
            Group {
                val count = r.lines.size + if (r.didYou != null) 1 else 0
                r.lines.forEachIndexed { i, line ->
                    GroupItem(line.title, i, count, supporting = line.text, icon = areaIcon(line.area), tint = if (line.level == Level.Unknown) cs.onSurfaceVariant else h.of(line.level))
                }
                r.didYou?.let { (done, asked) ->
                    GroupItem("Suggestions", count - 1, count, supporting = "You did $done of the $asked you answered.", icon = Icons.Rounded.TaskAlt)
                }
            }
        }
        item {
            SectionCard(container = cs.secondaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lightbulb, null, tint = cs.onSecondaryContainer, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("One thing to try", style = MaterialTheme.typography.labelLarge, color = cs.onSecondaryContainer)
                }
                Spacer(Modifier.height(10.dp))
                Text(r.tryTitle, style = MaterialTheme.typography.titleLarge, color = cs.onSecondaryContainer)
                Spacer(Modifier.height(4.dp))
                Text(r.tryText, style = MaterialTheme.typography.bodyMedium, color = cs.onSecondaryContainer)
            }
        }
    }
}

/** Today's quiet "Your week is ready" line, Sunday evening and Monday, until opened. */
@Composable
fun RecapRow(onOpen: () -> Unit) {
    GroupItem("Your week is ready", 0, 1, icon = Icons.Rounded.CalendarMonth, onClick = onOpen, trailing = { Chevron() })
}

/** The always-there way into the recap. */
@Composable
fun RecapEntry(m: Model, onOpen: () -> Unit) {
    val end = Recap.weekEnd(m.insights.today)
    GroupItem(
        "Your week", 0, 1, supporting = Recap.rangeText(end.minusDays(6), end), icon = Icons.Rounded.CalendarMonth,
        onClick = onOpen, trailing = { Chevron() },
    )
}
