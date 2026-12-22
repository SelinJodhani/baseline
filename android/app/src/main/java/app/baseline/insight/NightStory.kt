package app.baseline.insight

import app.baseline.data.Sleep
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Plain sentences about last night, compared only with this person's own recent nights. Pure, so it's testable. */
object NightStory {
    /** "Usual" needs this many other nights; with fewer the app says nothing about it. */
    const val MIN_OTHER_NIGHTS = 7
    const val USUAL_WINDOW_DAYS = 28

    enum class Usual { More, Same, Less }

    data class VsUsual(val diffMin: Int, val usual: Usual) {
        val text: String get() = when (usual) {
            Usual.Same -> "About your usual"
            Usual.More -> "${span(diffMin)} more than usual"
            Usual.Less -> "${span(-diffMin)} less than usual"
        }
    }

    /** "23 min", "1h 05m". */
    fun span(min: Int): String = if (min < 60) "$min min" else InsightEngine.fmtDuration(min)

    /** The nights before [last] that "usual" is measured on. */
    fun otherNights(mains: Map<LocalDate, Sleep>, last: LocalDate): List<Sleep> =
        (1..USUAL_WINDOW_DAYS).mapNotNull { mains[last.minusDays(it.toLong())] }

    /** [value] minutes against the median of [others]; "about usual" within 10 minutes or half their spread. */
    fun vsUsual(value: Int?, others: List<Int?>): VsUsual? {
        val xs = others.filterNotNull().map { it.toDouble() }
        if (value == null || xs.size < MIN_OTHER_NIGHTS) return null
        val diff = value - (Stats.median(xs) ?: return null)
        val band = max(10.0, (Stats.sd(xs) ?: 0.0) * 0.5)
        return VsUsual(diff.roundToInt(), if (abs(diff) <= band) Usual.Same else if (diff > 0) Usual.More else Usual.Less)
    }

    /** The page title: how long the night was against your need, and whether it was deeper than your usual. */
    fun title(level: Level, deep: VsUsual?): String {
        val deeper = deep?.usual == Usual.More
        return when (level) {
            Level.Great -> if (deeper) "A long, deep night" else "A full night"
            Level.Good -> if (deeper) "Nearly a full night, and a deep one" else "Nearly a full night"
            Level.Fair -> if (deeper) "A short but deep night" else "A short night"
            Level.Low -> "A very short night"
            Level.Unknown -> "No recent night"
        }
    }

    /** One or two sentences under the title; the accent is the part worth noticing. Null without a night. */
    fun lead(asleepMin: Int?, needMin: Int, level: Level, deep: VsUsual?, rem: VsUsual?, debt7Min: Int): Headline? {
        asleepMin ?: return null
        val need = hours(needMin)
        val first = when {
            asleepMin >= needMin -> "You got your full $need"
            level == Level.Great -> "You got about the $need you need"
            else -> "You slept ${hours(asleepMin)} of the $need you need"
        }
        val accent = when {
            deep?.usual == Usual.More -> "more deep sleep than usual"
            deep?.usual == Usual.Less -> "less deep sleep than usual"
            rem?.usual == Usual.More -> "more REM sleep than usual"
            rem?.usual == Usual.Less -> "less REM sleep than usual"
            else -> null
        }
        val week = when {
            debt7Min < 60 -> ""
            level == Level.Great -> " You're still catching up from earlier this week."
            else -> " It adds to a short week."
        }
        return if (accent == null) Headline("$first.$week", "") else Headline("$first, with ", accent, ".$week")
    }

    enum class Kind { Deep, Rem, Heart, Awake }

    /** One row of "What made this night". [good] null = nothing to judge it against. */
    data class Factor(val kind: Kind, val title: String, val detail: String?, val value: String, val good: Boolean?)

    fun factors(night: Sleep, others: List<Sleep>, dip: HrDip?, clock: (Long) -> String): List<Factor> = buildList {
        fun stage(kind: Kind, title: String, min: Int?, of: (Sleep) -> Int?) {
            if (min == null || min <= 0) return
            val v = vsUsual(min, others.map(of))
            add(Factor(kind, title, v?.text, InsightEngine.fmtDuration(min), v?.let { it.usual != Usual.Less }))
        }
        stage(Kind.Deep, "Deep sleep", night.deepMin) { it.deepMin }
        stage(Kind.Rem, "REM sleep", night.remMin) { it.remMin }
        dip?.takeIf { it.at in night.start..night.end }?.let { d ->
            val (title, detail) = when (d.timing) {
                DipTiming.Early -> "Heart settled early" to "A sign your body had time to recover"
                DipTiming.Middle -> "Heart settled mid-night" to "Around the middle of your sleep"
                DipTiming.Late -> "Heart settled late" to "Often follows alcohol or a late meal"
            }
            add(Factor(Kind.Heart, title, if (d.approximate) "$detail. Time to the nearest hour." else detail, clock(d.at), d.timing != DipTiming.Late))
        }
        val awake = night.awakeMin
        val woke = night.wakeCount
        if (awake != null || woke != null) {
            val v = vsUsual(awake, others.map { it.awakeMin })
            add(
                Factor(
                    Kind.Awake,
                    when { woke == null -> "Time awake"; woke <= 0 -> "Slept through"; woke == 1 -> "Woke once"; else -> "Woke $woke times" },
                    if (woke == null) v?.text else awake?.let { if (it > 0) "${span(it)} awake in total" else null },
                    if (woke == null) InsightEngine.fmtDuration(awake ?: 0)
                    else when (v?.usual) { Usual.Same -> "Normal"; Usual.More -> "More than usual"; Usual.Less -> "Less than usual"; null -> "" },
                    v?.let { it.usual != Usual.More },
                ),
            )
        }
    }

    /** The week's shortfall as (accented part, rest, sentence). [nights] is how many of the 7 were recorded. */
    fun week(debt7Min: Int, nights: Int, lastLevel: Level): Pair<Headline, String> = when {
        nights == 0 -> Headline("No nights recorded this week", "") to "Wear your watch to bed and this fills in."
        debt7Min < 60 -> Headline("On track over ${nights(nights)}", "") to "You're getting about the sleep you need."
        else -> Headline("", "${InsightEngine.fmtDuration(debt7Min)} short", " over ${nights(nights)}") to
            if (lastLevel == Level.Great) "One good night doesn't clear it. An earlier night or two will." else "An earlier night or two will help."
    }

    fun bedtimes(sdMin: Double?): String = when {
        sdMin == null -> "Not enough nights to see a rhythm"
        sdMin <= 30 -> "Regular bedtimes"
        sdMin <= 45 -> "Fairly regular bedtimes"
        sdMin <= 75 -> "Bedtimes vary"
        else -> "Bedtimes vary a lot"
    }

    /** How free days differ from work days, or how much bedtime moves when that isn't known yet. */
    fun drift(freeDayShiftMin: Double?, sdMin: Double?): String? = when {
        freeDayShiftMin != null && abs(freeDayShiftMin) < 30 -> "Weekends look much the same as weekdays."
        freeDayShiftMin != null -> "You drift about ${span(abs(freeDayShiftMin).roundToInt())} ${if (freeDayShiftMin > 0) "later" else "earlier"} on free days."
        sdMin != null -> "Your bedtime moves about ${sdMin.roundToInt()} min from night to night."
        else -> null
    }

    private fun nights(n: Int) = if (n == 1) "1 night" else "$n nights"

    /** "8 hours", or "7h 30m" when it isn't a whole number. */
    fun hours(min: Int): String = if (min >= 60 && min % 60 == 0) "${min / 60} hour${if (min == 60) "" else "s"}" else InsightEngine.fmtDuration(min)
}
