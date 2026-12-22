package app.baseline.labs.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material.icons.rounded.Science
import androidx.compose.runtime.Composable
import app.baseline.labs.LabsData
import app.baseline.ui.common.Chevron
import app.baseline.ui.common.Group
import app.baseline.ui.common.GroupItem

/** Quiet rows on the Body tab that open Body composition and Lab reports while there's nothing to draw a card from. */
@Composable
fun LabsEntries(data: LabsData, bodyComp: Boolean, labs: Boolean, onLabs: () -> Unit, onBodyComp: () -> Unit) {
    val count = (if (bodyComp) 1 else 0) + (if (labs) 1 else 0)
    Group {
        if (bodyComp) GroupItem(
            "Body composition", 0, count, supporting = if (data.scans.isEmpty()) "Add an InBody result sheet" else "Open your scans",
            icon = Icons.Rounded.MonitorWeight, onClick = onBodyComp, trailing = { Chevron() },
        )
        if (labs) GroupItem(
            "Lab reports", count - 1, count, supporting = if (data.reports.isEmpty()) "Add a blood test to follow your results" else "Open your reports",
            icon = Icons.Rounded.Science, onClick = onLabs, trailing = { Chevron() },
        )
    }
}
