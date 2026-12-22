package app.baseline.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.baseline.insight.Level
import app.baseline.ui.theme.Brand
import app.baseline.ui.theme.Numeric
import app.baseline.ui.theme.cardValue
import app.baseline.ui.theme.isLight
import app.baseline.ui.theme.lead
import app.baseline.ui.theme.sectionHeading

/** One spacing system for every screen: page margins, gaps between cards, padding inside cards. */
object Space {
    val page = 16.dp
    val gap = 8.dp
    val card = 20.dp
}

// ---- Titles ------------------------------------------------------------------------------------------------

/** The top of a tab: a title or a one-sentence verdict, then an optional line under it. */
@Composable
fun ScreenTitle(title: String, subtitle: String? = null) = ScreenTitle(AnnotatedString(title), subtitle?.let { AnnotatedString(it) })

@Composable
fun ScreenTitle(title: AnnotatedString, lead: AnnotatedString? = null) {
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
        if (lead != null) Text(lead, style = MaterialTheme.typography.lead, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }
}

/** The header of every inner page: a plain back arrow, then the title (and an optional line) below it. */
@Composable
fun PageHeader(title: String, onBack: () -> Unit, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        BackArrow(onBack)
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp).semantics { heading() })
        if (subtitle != null) Text(
            subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
        )
    }
}

@Composable
fun BackArrow(onBack: () -> Unit) {
    // The icon, not its 48 dp touch area, lines up with the text below.
    IconButton(onClick = onBack, modifier = Modifier.offset(x = (-8).dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
}

/** A heading over a set of cards ("Compared with your normal"). */
@Composable
fun SectionHeading(text: String) {
    Text(
        text, style = MaterialTheme.typography.sectionHeading,
        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 2.dp).semantics { heading() },
    )
}

/** A small label above a group of rows (same everywhere: See all, Settings, Healthspan, Labs). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp).semantics { heading() },
    )
}

// ---- Cards -------------------------------------------------------------------------------------------------

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    padding: Dp = Space.card,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = container)
    val shape = MaterialTheme.shapes.large
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, colors = colors) {
            Column(Modifier.padding(padding), content = content)
        }
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = colors) {
            Column(Modifier.padding(padding), content = content)
        }
    }
}

/** A card's title, with a quiet fact or a chevron on the right. */
@Composable
fun CardHeader(title: String, trailing: String? = null, chevron: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        trailing?.let {
            Text(
                it, style = MaterialTheme.typography.bodySmall.merge(Numeric), color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End, modifier = Modifier.weight(1.2f).padding(start = 12.dp),
            )
        }
        if (chevron) Chevron()
    }
}

/** Same, for screens that still pass an icon. */
@Composable
fun CardHeader(title: String, icon: ImageVector, tint: Color, trailing: String? = null, chevron: Boolean = false) = CardHeader(title, trailing, chevron)

@Composable
fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Chevron(tint: Color = MaterialTheme.colorScheme.outline) {
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = tint)
}

/** Two cards a row; one when text is very large. Cards in a row share the taller one's height. */
@Composable
fun CardGrid(cards: List<@Composable (Modifier) -> Unit>) {
    val columns = if (LocalDensity.current.fontScale > 1.5f) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(Space.gap)) {
        cards.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
                row.forEach { card -> card(Modifier.weight(1f).fillMaxHeight()) }
                if (row.size < columns) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** A value with its unit in small print; one text, so it wraps instead of being cut. */
@Composable
fun ValueText(value: String, unit: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.cardValue) {
    val muted = MaterialTheme.colorScheme.outline
    Text(
        buildAnnotatedString {
            append(value)
            if (unit.isNotBlank()) withStyle(SpanStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, color = muted, letterSpacing = 0.sp)) { append(" $unit") }
        },
        style = style, modifier = modifier,
    )
}

/**
 * "Compared with your normal": a label, tonight's value, and a small picture of it. [note] only when there's something
 * to say; [words] when the value is a word rather than a number (calm mode).
 */
@Composable
fun CompareCard(
    label: String, value: String, unit: String, modifier: Modifier = Modifier,
    note: String? = null, words: Boolean = false, onClick: () -> Unit, visual: @Composable () -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier.clip(shape).clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (words) Text(value, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 2.dp)) else ValueText(value, unit)
            Spacer(Modifier.height(8.dp))
            visual()
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

// ---- Grouped rows ------------------------------------------------------------------------------------------

/** Rows that belong together: big corners outside, small corners and a hairline gap between. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}

fun groupShape(index: Int, count: Int): Shape {
    val top = if (index == 0) 24.dp else 6.dp
    val bottom = if (index == count - 1) 24.dp else 6.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** One row of a [Group]: icon square, title, a quieter line, and whatever belongs on the right. */
@Composable
fun GroupItem(
    title: String, index: Int, count: Int, modifier: Modifier = Modifier,
    supporting: String? = null, icon: ImageVector? = null, tint: Color? = null,
    onClick: (() -> Unit)? = null, trailing: @Composable (RowScope.() -> Unit)? = null,
    below: @Composable (ColumnScope.() -> Unit)? = null,
) {
    val shape = groupShape(index, count)
    Surface(
        shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth().clip(shape).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 11.dp)) {
            Row(Modifier.heightIn(min = 42.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    TintIcon(icon, tint)
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (trailing != null) {
                    Spacer(Modifier.width(12.dp))
                    trailing()
                }
            }
            if (below != null) below()
        }
    }
}

/** An icon on a soft square of its own colour; without a [tint] it takes the theme's. */
@Composable
fun TintIcon(icon: ImageVector, tint: Color? = null, size: Dp = 40.dp) {
    val cs = MaterialTheme.colorScheme
    val soft = tint?.copy(alpha = if (cs.isLight) .16f else .22f) ?: cs.secondaryContainer
    Box(Modifier.size(size).clip(RoundedCornerShape(size * .325f)).background(soft), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint ?: cs.onSecondaryContainer, modifier = Modifier.size(size * .55f))
    }
}

// ---- Small pieces ------------------------------------------------------------------------------------------

/** Time ranges as one row of joined buttons; the chosen one is fully round. */
@Composable
fun PeriodSelector(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val start = if (on || i == 0) 24.dp else 10.dp
            val end = if (on || i == options.lastIndex) 24.dp else 10.dp
            val shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end)
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                    .background(if (on) cs.secondaryContainer else cs.surfaceContainerHighest)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(i) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun LevelPill(text: String, level: Level, modifier: Modifier = Modifier) {
    val c = Brand.health.of(level)
    Surface(shape = CircleShape, color = c.copy(alpha = .16f), modifier = modifier) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(c))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun KeyValue(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge.merge(Numeric), color = valueColor)
    }
}

@Composable
fun Explainer(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
