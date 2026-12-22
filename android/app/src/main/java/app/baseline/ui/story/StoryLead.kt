package app.baseline.ui.story

import app.baseline.insight.Level

/** Metrics whose one-word status isn't already part of their takeaway. */
private val statusFirst = setOf(
    Metric.Hrv, Metric.RestingHr, Metric.Breathing, Metric.Sleep, Metric.Consistency, Metric.Stress, Metric.Spo2, Metric.HrvTrend,
)

/** The sentence under the number: how it compares, then what your readings say. */
internal fun pageLead(metric: Metric, n: Now, takeaway: String): String =
    if (metric in statusFirst && n.level != Level.Unknown && n.status.isNotBlank() && !takeaway.startsWith(n.status)) "${n.status}. $takeaway" else takeaway

/** Good news that [takeaway] can contain, word for word. */
internal val goodPhrases = listOf(
    "Recovery is trending well", "no meaningful debt", "target met", "a well-anchored body clock", "easy on your body clock", "You're keeping up over the last 7 nights",
)

/** Where the good news sits in [text], for colouring; null when there is none. */
internal fun goodPhrase(text: String): IntRange? = goodPhrases.firstNotNullOfOrNull { p ->
    text.indexOf(p).takeIf { it >= 0 }?.let { it until it + p.length }
}

/** The metric's name inside a sentence: "HRV" and "VO₂ max" keep their capitals. */
internal fun inSentence(metric: Metric): String =
    if (metric.label.drop(1).any { it.isUpperCase() }) metric.label else metric.label.lowercase()
