package app.baseline.ui.recap

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.baseline.Model
import app.baseline.insight.Level
import app.baseline.insight.Patterns
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.baseline.insight.Recap
import app.baseline.labs.ui.OverlayPage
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
            SectionCard {
                r.lines.forEachIndexed { i, line ->
                    if (i > 0) Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        val tint = if (line.level == Level.Unknown) cs.onSurfaceVariant else h.of(line.level)
                        Box(Modifier.size(36.dp).clip(CircleShape).background(tint.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                            Icon(areaIcon(line.area), null, tint = tint, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(line.title, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(2.dp))
                            Text(line.text, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        r.didYou?.let { (done, asked) ->
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.TaskAlt, null, tint = cs.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(
                            "You followed $done of $asked suggestions you answered for.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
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
    val cs = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = cs.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable(onClick = onOpen).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.CalendarMonth, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text("Your week is ready", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = cs.primary, modifier = Modifier.size(20.dp))
        }
    }
}

/** The Body tab's always-there way into the recap. */
@Composable
fun RecapEntry(m: Model, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val end = Recap.weekEnd(m.insights.today)
    Surface(shape = RoundedCornerShape(28.dp), color = cs.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(cs.primary.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.CalendarMonth, null, tint = cs.primary, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Your week", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(Recap.rangeText(end.minusDays(6), end), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = cs.onSurfaceVariant)
        }
    }
}
