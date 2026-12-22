package app.baseline.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.baseline.R

/**
 * Google Sans Flex (SIL OFL, see assets/licenses), bundled as three small static files with Latin letters, numbers and
 * signs; other scripts show in the system font. Bundled because a downloaded font can arrive one weight at a time, which
 * mixes two typefaces on a page. Nothing heavier than SemiBold: Regular for headlines, Medium for numbers.
 */
val AppFontFamily = FontFamily(
    Font(R.font.google_sans_flex_regular, FontWeight.Normal),
    Font(R.font.google_sans_flex_medium, FontWeight.Medium),
    Font(R.font.google_sans_flex_semibold, FontWeight.SemiBold),
)

private val base = Typography()

private fun TextStyle.app(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Float = 0f) =
    copy(fontFamily = AppFontFamily, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp)

/** Smallest text in the app is 12 sp. */
internal val BaselineTypography = Typography(
    displayLarge = base.displayLarge.app(60, 68, spacing = -2f),
    displayMedium = base.displayMedium.app(40, 46, spacing = -1.2f),
    displaySmall = base.displaySmall.app(36, 42, FontWeight.Medium, -.8f),
    headlineLarge = base.headlineLarge.app(34, 39, spacing = -.6f),
    headlineMedium = base.headlineMedium.app(28, 34, FontWeight.Medium, -.5f),
    headlineSmall = base.headlineSmall.app(24, 30, spacing = -.3f),
    titleLarge = base.titleLarge.app(20, 26, FontWeight.Medium),
    titleMedium = base.titleMedium.app(16, 22, FontWeight.Medium),
    titleSmall = base.titleSmall.app(14, 20, FontWeight.Medium),
    bodyLarge = base.bodyLarge.app(16, 23),
    bodyMedium = base.bodyMedium.app(14, 20),
    bodySmall = base.bodySmall.app(13, 18),
    labelLarge = base.labelLarge.app(14, 20, FontWeight.Medium),
    labelMedium = base.labelMedium.app(13, 18, FontWeight.Medium),
    labelSmall = base.labelSmall.app(12, 16, FontWeight.Medium),
)

/**
 * Marks text that is mostly numbers. No tabular figures: in Google Sans Flex they also widen the spaces and the decimal
 * point ("34 . 2 kg").
 */
val Numeric = TextStyle()

/** The sentence under a page title. */
val Typography.lead: TextStyle get() = bodyLarge.copy(fontSize = 17.sp, lineHeight = 25.sp)

/** The number on a small comparison card. */
val Typography.cardValue: TextStyle get() = headlineMedium.copy(fontSize = 26.sp, lineHeight = 32.sp).merge(Numeric)

/** The number inside a ring, or at the top of a timeline card. */
val Typography.ringValue: TextStyle get() = headlineMedium.copy(fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-.6).sp).merge(Numeric)

/** A heading over a set of cards. */
val Typography.sectionHeading: TextStyle get() = titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp)
