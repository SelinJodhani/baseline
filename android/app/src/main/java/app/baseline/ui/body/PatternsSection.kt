package app.baseline.ui.body

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.baseline.AppViewModel
import app.baseline.insight.Level
import app.baseline.insight.Patterns
import app.baseline.ui.common.SectionCard
import app.baseline.ui.common.SectionLabel
import app.baseline.ui.theme.Brand

/** "What moves your sleep and HRV": up to three findings from your tags, or how far along you are. */
@Composable
fun PatternsSection(vm: AppViewModel = viewModel()) {
    val res by vm.patterns.collectAsStateWithLifecycle()
    val r = res ?: return
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("What moves your sleep and HRV")
        if (r.empty) {
            SectionCard {
                Text(
                    "Tag your days (a drink, a late meal, a hard workout, stress) from the \"How was yesterday?\" row on Today. " +
                        "After a few weeks, Baseline shows which ones go with a different night for you.",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                )
            }
            return@Column
        }
        r.findings.forEach { f ->
            SectionCard {
                Row(verticalAlignment = Alignment.Top) {
                    val tint = Brand.health.of(if (f.worse) Level.Fair else Level.Good)
                    Box(Modifier.size(36.dp).clip(CircleShape).background(tint.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                        Icon(
                            if ((f.effect < 0) xor (f.outcome == Patterns.Outcome.Rhr)) Icons.AutoMirrored.Rounded.TrendingDown else Icons.AutoMirrored.Rounded.TrendingUp,
                            null, tint = tint, modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.text, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(f.detail, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }
        }
        if (r.noClearLink.isNotEmpty() || r.building.isNotEmpty()) {
            SectionCard {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.Insights, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp).padding(top = 2.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        if (r.noClearLink.isNotEmpty()) {
                            Text("No clear link yet: ${r.noClearLink.joinToString(", ") { it.lowercase() }}.", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (r.building.isNotEmpty()) {
                            if (r.noClearLink.isNotEmpty()) Spacer(Modifier.height(6.dp))
                            Text(
                                "Tag a few more days: " + r.building.joinToString(", ") { (label, n) -> "${label.lowercase()} $n of ${Patterns.MIN_NIGHTS}" } + ".",
                                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Each night is compared with your own previous four weeks, allowing for the day of the week, training and sleep length. Links aren't proof of cause.",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
