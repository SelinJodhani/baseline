package app.baseline.labs

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** What the Body tab says about scans and lab results. Pure, and careful to state only what the numbers show. */
object BodyStory {
    /** The latest scan is compared with one at least this much older, so a week's water swing isn't a "change". */
    const val COMPARE_AFTER_DAYS = 56L
    private const val FAT_KG = 0.5
    private const val FAT_PCT = 0.5
    private const val MUSCLE_KG = 0.3
    private const val WEIGHT_KG = 0.5

    /** The latest scan against [base] (null with a single scan). Deltas are null when either sheet lacks the value. */
    data class Composition(val scans: List<InBodyScan>, val latest: InBodyScan, val base: InBodyScan?) {
        val weightDelta: Double? get() = delta { it.weightKg }
        val muscleDelta: Double? get() = delta { it.skeletalMuscleKg }
        val fatPctDelta: Double? get() = delta { it.percentBodyFat }
        val fatKgDelta: Double? get() = delta { it.bodyFatKg }

        private fun delta(f: (InBodyScan) -> Double?): Double? {
            val b = base?.let(f) ?: return null
            return f(latest)?.minus(b)
        }
    }

    /** Null without a dated scan. The base is the newest scan at least [COMPARE_AFTER_DAYS] older, else the oldest one. */
    fun composition(scans: List<InBodyScan>): Composition? {
        val dated = scans.filter { it.localDate != LocalDate.MIN }.sortedBy { it.localDate }
        val latest = dated.lastOrNull() ?: return null
        val earlier = dated.dropLast(1)
        val base = earlier.lastOrNull { !it.localDate.isAfter(latest.localDate.minusDays(COMPARE_AFTER_DAYS)) } ?: earlier.firstOrNull()
        return Composition(dated, latest, base)
    }

    /** "Less fat and more muscle since 14 August." Neutral when nothing clearly changed; null without a scan. */
    fun lead(c: Composition?): String? {
        c ?: return null
        val base = c.base ?: return "One scan so far, from ${day(c.latest.localDate, null)}."
        val since = day(base.localDate, c.latest.localDate)
        val fat = c.fatKgDelta?.let { sign(it, FAT_KG) } ?: c.fatPctDelta?.let { sign(it, FAT_PCT) }
        val muscle = c.muscleDelta?.let { sign(it, MUSCLE_KG) }
        fun word(s: Int) = if (s < 0) "less" else "more"
        return when {
            fat == null && muscle == null -> c.weightDelta?.let {
                if (abs(it) < WEIGHT_KG) "Weight is about the same as on $since." else "Weight is ${if (it < 0) "down" else "up"} ${fmtNum(abs(it))} kg since $since."
            }
            fat == 0 && muscle == 0 -> "Muscle and fat are about the same as on $since."
            fat != null && fat != 0 && muscle != null && muscle != 0 ->
                (if (fat < 0) "${word(fat)} fat and ${word(muscle)} muscle" else "${word(muscle)} muscle and ${word(fat)} fat").cap() + " since $since."
            fat != null && fat != 0 -> if (muscle == 0) "${word(fat).cap()} fat since $since, with muscle about the same." else "${word(fat).cap()} fat since $since."
            muscle != null && muscle != 0 -> if (fat == 0) "${word(muscle).cap()} muscle since $since, with fat about the same." else "${word(muscle).cap()} muscle since $since."
            else -> if (fat == 0) "Body fat is about the same as on $since." else "Muscle is about the same as on $since."
        }
    }

    private fun sign(d: Double, threshold: Double) = if (abs(d) < threshold - 1e-9) 0 else if (d < 0) -1 else 1
    private fun String.cap() = replaceFirstChar { it.uppercase() }

    private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault())
    private val dayMonthYear = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault())

    /** The year is left out when it's the same as [other]'s. */
    private fun day(d: LocalDate, other: LocalDate?): String = d.format(if (other != null && other.year == d.year) dayMonth else dayMonthYear)

    /** "+0.6 kg", "−2 pts", "no change". Percent changes are percentage points. */
    fun signed(d: Double, unit: String): String {
        val n = String.format(Locale.ROOT, "%.1f", abs(d))
        if (n == "0.0") return "no change"
        return "${if (d > 0) "+" else "−"}$n ${if (unit == "%") "pts" else unit}".trim()
    }

    enum class Dot { InRange, Out, NoRange }

    /**
     * The newest value of every marker. [title] counts only markers the lab gave a range for; [parts] is one sentence
     * whose accented pieces name what's outside it.
     */
    data class Labs(val dots: List<Dot>, val title: String, val parts: List<Pair<String, Boolean>>) {
        val sentence: String get() = parts.joinToString("") { it.first }
    }

    const val NAMED = 2

    /** One report in a few words. Results without a lab range are never counted as in range. */
    fun rangeWords(markers: List<LabMarker>): String {
        val out = markers.count { it.outOfRange }
        val inside = markers.count { it.status == LabFlag.Normal }
        return when {
            out > 0 -> "$out outside range"
            inside == 0 -> "no lab ranges"
            inside == markers.size -> "all in range"
            else -> "$inside in range"
        }
    }

    fun labs(data: LabsData): Labs? = labs(data.latestMarkers().map { it.second })

    fun labs(markers: List<LabMarker>): Labs? {
        if (markers.isEmpty()) return null
        val out = markers.filter { it.outOfRange }
        val judged = markers.count { it.outOfRange || it.status == LabFlag.Normal }
        val rest = markers.size - judged
        val dots = markers.map { if (it.outOfRange) Dot.Out else if (it.status == LabFlag.Normal) Dot.InRange else Dot.NoRange }
        val title = if (judged == 0) "${markers.size} lab ${if (markers.size == 1) "result" else "results"}" else "${judged - out.size} of $judged labs in range"
        val parts = buildList {
            if (judged == 0) { add("Your lab gave no range for these." to false); return@buildList }
            if (out.isEmpty()) add("Every result with a range is inside it." to false)
            out.take(NAMED).forEachIndexed { i, m ->
                if (i > 0) add((if (out.size > NAMED) ", " else " and ") to false)
                add(("${m.name} is " + when (m.status) { LabFlag.Low -> "low"; LabFlag.High -> "high"; else -> "flagged" }) to true)
            }
            if (out.size > NAMED) add(" and ${out.size - NAMED} more" to false)
            if (rest > 0) add((if (out.isEmpty()) " " else ". ") + (if (rest == 1) "1 has no range." else "$rest have no range.") to false)
        }
        return Labs(dots, title, parts)
    }
}
