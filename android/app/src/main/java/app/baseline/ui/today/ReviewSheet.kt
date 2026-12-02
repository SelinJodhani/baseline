package app.baseline.ui.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.baseline.Model
import app.baseline.data.Journal
import app.baseline.data.Tags
import java.time.LocalDate

/**
 * Whether Today should offer the "How was yesterday?" row: yesterday isn't reviewed yet, and Baseline was in use
 * then (yesterday has an entry, or there's data from before it) so the very first day doesn't ask.
 */
fun wantsReview(m: Model): Boolean {
    val y = m.insights.today.minusDays(1)
    val e = m.journal.entry(y)
    if (e?.reviewed == true) return false
    if (m.journal.activeMode(m.insights.today) != null) return false
    // Anything filed before today means Baseline was in use then; today's own entry doesn't count.
    val todayKey = m.insights.today.toString()
    return e?.focus != null || m.journal.entries.keys.any { it < todayKey }
}

/** One quiet line under the hero; it disappears once yesterday is answered or waved away. */
@Composable
fun ReviewRow(onOpen: () -> Unit, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = cs.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable(onClick = onOpen).padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.EditNote, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text("How was yesterday?", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text("Add", style = MaterialTheme.typography.labelLarge, color = cs.primary)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = cs.primary, modifier = Modifier.size(20.dp))
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, "Not today", tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * The review sheet for one [day]: "Did you?" on that day's suggestion (when one was recorded), then context tags.
 * Changes apply as you tap; closing the sheet in any way marks the day reviewed.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReviewSheet(
    journal: Journal, day: LocalDate, isToday: Boolean,
    onFocusDone: (Boolean?) -> Unit, onTags: (List<String>) -> Unit, onClose: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cs = MaterialTheme.colorScheme
    val entry = journal.entry(day)
    var tags by rememberSaveable(day.toString()) { mutableStateOf(entry?.tags.orEmpty()) }
    var done by rememberSaveable(day.toString()) { mutableStateOf(entry?.focusDone) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = state, containerColor = cs.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text(if (isToday) "How was today?" else "How was yesterday?", style = MaterialTheme.typography.headlineSmall)
            val focus = entry?.focus
            if (focus != null && !isToday) {
                Spacer(Modifier.height(16.dp))
                Text("The suggestion was", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                Text(focus, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                val options = listOf(true to "Did it", false to "Skipped")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    options.forEachIndexed { i, (v, label) ->
                        SegmentedButton(
                            selected = done == v,
                            onClick = { done = if (done == v) null else v; onFocusDone(done) },
                            shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        ) { Text(label) }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(if (isToday) "Anything that might affect tonight?" else "Anything that might have affected last night?", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(
                "Tag a few weeks of days and Baseline shows what actually moves your sleep and HRV.",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Tags.all.forEach { id ->
                    val on = id in tags
                    FilterChip(
                        selected = on,
                        onClick = { tags = Tags.toggle(tags, id); onTags(tags) },
                        label = { Text(Tags.label(id)) },
                        leadingIcon = if (on) ({ Icon(Icons.Rounded.Check, null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }) else null,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }
    }
}
