package app.baseline.insight

import app.baseline.data.Journal
import app.baseline.data.Tags
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * "What moves your sleep and HRV": compares the night after tagged days with the night after logged days without
 * that tag. Each night is measured against your own previous 28 nights, adjusted for the day of the week, the day's
 * training load and (for HRV and resting HR) how long you slept. A finding is shown only when
 *  - there are at least [MIN_NIGHTS] tagged and untagged nights in the last [WINDOW_DAYS] days,
 *  - a bootstrap 90% interval of the difference excludes zero,
 *  - it survives Benjamini–Hochberg false-discovery control (q = [FDR_Q]) across every tag × outcome tested,
 *  - and it is bigger than a smallest worthwhile change.
 * Wording says "associated with": this is your data, not a trial. Pure and deterministic (seeded bootstrap).
 */
object Patterns {
    const val MIN_NIGHTS = 8
    const val WINDOW_DAYS = 90
    const val BASELINE_NIGHTS = 28
    const val MIN_BASELINE = 14
    const val BOOTSTRAP = 2000
    const val FDR_Q = 0.10
    const val MAX_CARDS = 3

    enum class Outcome(val label: String) { Hrv("HRV"), Sleep("sleep"), Score("sleep score"), Rhr("resting heart rate") }

    /** A tag group: one tag, or several (any drink). */
    data class Group(val id: String, val subject: String, val tags: Set<String>, val untaggedExcludes: Set<String> = tags)

    val groups = listOf(
        Group("alcohol", "Nights after a drink", Tags.alcohol.toSet()),
        Group("alcohol_2plus", "Nights after 2 or more drinks", setOf(Tags.ALCOHOL_2, Tags.ALCOHOL_3), Tags.alcohol.toSet()),
        Group(Tags.LATE_CAFFEINE, "Nights after late caffeine", setOf(Tags.LATE_CAFFEINE)),
        Group(Tags.LATE_MEAL, "Nights after a late meal", setOf(Tags.LATE_MEAL)),
        Group(Tags.HARD_WORKOUT, "Nights after a hard workout", setOf(Tags.HARD_WORKOUT)),
        Group(Tags.STRESS, "Nights after a stressful day", setOf(Tags.STRESS)),
        Group(Tags.TRAVEL, "Nights after travel", setOf(Tags.TRAVEL)),
    )

    data class Finding(
        val group: Group, val outcome: Outcome,
        /** Adjusted difference: ln units for HRV, minutes for sleep, points for score, bpm for RHR. */
        val effect: Double, val lo: Double, val hi: Double,
        val tagged: Int, val untagged: Int, val p: Double,
        /** |effect| in smallest-worthwhile-change units, for ranking. */
        val strength: Double,
    ) {
        /** Whether this is the unwelcome direction (lower HRV, less sleep, lower score, higher RHR). */
        val worse: Boolean get() = if (outcome == Outcome.Rhr) effect > 0 else effect < 0

        val text: String get() {
            val what = when (outcome) {
                Outcome.Hrv -> { val pct = ((exp(effect) - 1) * 100).roundToInt(); "${abs(pct)}% ${if (pct < 0) "lower" else "higher"} HRV" }
                Outcome.Sleep -> "${abs(effect).roundToInt()} min ${if (effect < 0) "less" else "more"} sleep"
                Outcome.Score -> "a sleep score ${abs(effect).roundToInt()} points ${if (effect < 0) "lower" else "higher"}"
                Outcome.Rhr -> "a resting heart rate ${"%.1f".format(abs(effect))} bpm ${if (effect > 0) "higher" else "lower"}"
            }
            return "${group.subject} are associated with $what."
        }

        val detail: String get() = "Compared over $tagged tagged and $untagged other nights in the last $WINDOW_DAYS days."
    }

    data class Result(
        val findings: List<Finding>,
        /** Tags with some tagged days but not enough yet: (label, tagged nights). */
        val building: List<Pair<String, Int>>,
        /** Tags with enough nights and no clear link. */
        val noClearLink: List<String>,
        /** Logged days (answered or tagged) in the window. */
        val loggedDays: Int,
    ) {
        val empty: Boolean get() = findings.isEmpty() && building.isEmpty() && noClearLink.isEmpty()
    }

    private data class Row(val tags: List<String>, val y: Double, val dow: Int, val load: Double, val sleepDev: Double?)

    fun compute(e: InsightEngine, journal: Journal, today: LocalDate): Result {
        val excluded = journal.excludedDates(today)
        val loads = e.dailyLoad(WINDOW_DAYS + 1).let { l -> e.dates(WINDOW_DAYS + 1).zip(l).toMap() }

        // Per-night values, then each night as a deviation from its own trailing 28 nights.
        fun hrv(d: LocalDate) = e.day(d)?.sleepHrv?.takeIf { it > 0 }?.let { ln(it) }
        fun sleep(d: LocalDate) = e.mainSleeps[d]?.asleepMin?.toDouble()
        fun score(d: LocalDate) = e.mainSleeps[d]?.score?.toDouble()
        fun rhr(d: LocalDate) = e.day(d)?.let { it.restingHr ?: it.sleepRhr }
        fun deviation(n: LocalDate, f: (LocalDate) -> Double?): Double? {
            val v = f(n) ?: return null
            val prior = (1..BASELINE_NIGHTS).mapNotNull { k -> n.minusDays(k.toLong()).takeIf { it !in excluded }?.let(f) }
            if (prior.size < MIN_BASELINE) return null
            return v - prior.average()
        }

        val logged = (1..WINDOW_DAYS).map { today.minusDays(it.toLong()) }.filter { d ->
            val en = journal.entry(d)
            (en?.reviewed == true || en?.tags?.isNotEmpty() == true) && d !in excluded && d.plusDays(1) !in excluded && !d.plusDays(1).isAfter(today)
        }
        val tagCount = { g: Group -> logged.count { d -> journal.tagsOn(d).any { it in g.tags } } }

        val tests = mutableListOf<Finding>()
        val building = mutableListOf<Pair<String, Int>>()
        val enough = mutableSetOf<Group>()
        for (g in groups) {
            val n = tagCount(g)
            if (n == 0) continue
            if (n < MIN_NIGHTS) {
                if (g.id != "alcohol_2plus") building += g.subject.removePrefix("Nights after ").let { it.replaceFirstChar(Char::uppercase) } to n
                continue
            }
            enough += g
            for (o in Outcome.entries) {
                val rows = logged.mapNotNull { d ->
                    val night = d.plusDays(1)
                    val y = when (o) {
                        Outcome.Hrv -> deviation(night, ::hrv)
                        Outcome.Sleep -> deviation(night, ::sleep)
                        Outcome.Score -> deviation(night, ::score)
                        Outcome.Rhr -> deviation(night, ::rhr)
                    } ?: return@mapNotNull null
                    val tags = journal.tagsOn(d)
                    val isTagged = tags.any { it in g.tags }
                    if (!isTagged && tags.any { it in g.untaggedExcludes }) return@mapNotNull null // e.g. 1 drink vs "2+"
                    val sd = if (o == Outcome.Hrv || o == Outcome.Rhr) deviation(night, ::sleep)?.div(60.0) else null
                    Row(tags, y, night.dayOfWeek.value, (loads[d] ?: 0.0) / 100.0, sd)
                }
                val tagged = rows.count { r -> r.tags.any { it in g.tags } }
                val untagged = rows.size - tagged
                if (tagged < MIN_NIGHTS || untagged < MIN_NIGHTS) continue
                val useLoad = g.id != Tags.HARD_WORKOUT // a hard workout *is* the load
                val useSleep = (o == Outcome.Hrv || o == Outcome.Rhr) && rows.all { it.sleepDev != null }
                fun design(r: Row): DoubleArray = buildList {
                    add(1.0); add(if (r.tags.any { it in g.tags }) 1.0 else 0.0)
                    for (w in 2..7) add(if (r.dow == w) 1.0 else 0.0) // day of week (Monday is the reference)
                    if (useLoad) add(r.load)
                    if (useSleep) add(r.sleepDev!!)
                }.toDoubleArray()
                val x = rows.map(::design)
                val y = rows.map { it.y }
                val effect = Ols.fit(x, y)?.get(1) ?: continue
                // Stratified bootstrap: resample tagged and untagged nights separately, keep their counts.
                val rng = Random(("${g.id}/${o.name}").hashCode())
                val tIdx = rows.indices.filter { x[it][1] == 1.0 }
                val uIdx = rows.indices.filter { x[it][1] == 0.0 }
                val boots = DoubleArray(BOOTSTRAP)
                var ok = 0
                repeat(BOOTSTRAP) {
                    val pick = List(tIdx.size) { tIdx[rng.nextInt(tIdx.size)] } + List(uIdx.size) { uIdx[rng.nextInt(uIdx.size)] }
                    Ols.fit(pick.map { x[it] }, pick.map { y[it] })?.get(1)?.let { boots[ok++] = it }
                }
                if (ok < BOOTSTRAP / 2) continue
                val b = boots.copyOf(ok).sorted()
                val lo = b[(0.05 * (ok - 1)).roundToInt()]
                val hi = b[(0.95 * (ok - 1)).roundToInt()]
                val below = b.count { it <= 0 }.toDouble() / ok
                val p = (2 * minOf(below, 1 - below)).coerceIn(1.0 / ok, 1.0)
                val swc = when (o) {
                    Outcome.Hrv -> (0.2 * (Stats.sd(y) ?: 0.25)).coerceAtLeast(0.02)
                    Outcome.Sleep -> 15.0
                    Outcome.Score -> 3.0
                    Outcome.Rhr -> 1.0
                }
                tests += Finding(g, o, effect, lo, hi, tagged, untagged, p, abs(effect) / swc)
            }
        }

        // Benjamini–Hochberg across everything tested.
        val sorted = tests.sortedBy { it.p }
        val discoveries = sorted.take(bhCount(sorted.map { it.p }, FDR_Q))
        val shown = discoveries
            .filter { (it.lo > 0 || it.hi < 0) && it.strength >= 1.0 }
            // One card per tag: its strongest outcome. "2+ drinks" only when it says more than "a drink".
            .groupBy { it.group }.mapNotNull { (_, fs) -> fs.maxByOrNull { it.strength } }
            .let { fs ->
                val any = fs.firstOrNull { it.group.id == "alcohol" }
                fs.filterNot { it.group.id == "alcohol_2plus" && any != null && it.strength <= any.strength * 1.2 }
            }
            .sortedByDescending { it.strength }
            .take(MAX_CARDS)
        val linked = shown.map { it.group }.toSet()
        val noLink = enough.filter { it !in linked && it.id != "alcohol_2plus" && !(it.id == "alcohol" && linked.any { l -> l.id == "alcohol_2plus" }) }
            .map { it.subject.removePrefix("Nights after ").replaceFirstChar(Char::uppercase) }
        return Result(shown, building, noLink, logged.size)
    }

    /** How many of the ascending p-values [ps] Benjamini–Hochberg keeps at false-discovery rate [q]. */
    internal fun bhCount(ps: List<Double>, q: Double): Int {
        var keep = 0
        ps.forEachIndexed { k, p -> if (p <= (k + 1).toDouble() / ps.size * q) keep = k + 1 }
        return keep
    }

    /** A Recap "one thing to try" from the strongest unwelcome finding, or null. */
    fun tip(r: Result): Pair<String, String>? {
        val f = r.findings.firstOrNull { it.worse } ?: return null
        val action = when (f.group.id) {
            "alcohol", "alcohol_2plus" -> "Fewer drinks" to "Keep it to one drink this week, and none before a hard day."
            Tags.LATE_CAFFEINE -> "Earlier coffee" to "Keep coffee and tea before 2 pm this week."
            Tags.LATE_MEAL -> "Earlier dinners" to "On a few nights this week, finish dinner about 3 hours before bed."
            Tags.HARD_WORKOUT -> "Protect the night after" to "After a hard session, keep your usual bedtime and go easy on screens late."
            Tags.STRESS -> "Unwind on hard days" to "On stressful days, try 10 minutes of slow breathing or a walk before bed."
            Tags.TRAVEL -> "Keep your bedtime" to "When you travel, keep close to your usual bedtime."
            else -> return null
        }
        return action.first to "${f.text} ${action.second}"
    }
}

/** Ordinary least squares by the normal equations, with a whisper of ridge so a constant column can't break it. */
internal object Ols {
    fun fit(x: List<DoubleArray>, y: List<Double>): DoubleArray? {
        if (x.isEmpty()) return null
        val k = x[0].size
        val a = Array(k) { DoubleArray(k + 1) }
        for (r in x.indices) {
            val row = x[r]
            for (i in 0 until k) {
                for (j in 0 until k) a[i][j] += row[i] * row[j]
                a[i][k] += row[i] * y[r]
            }
        }
        for (i in 1 until k) a[i][i] += 1e-6
        // Gaussian elimination with partial pivoting.
        for (c in 0 until k) {
            var p = c
            for (r in c + 1 until k) if (abs(a[r][c]) > abs(a[p][c])) p = r
            if (abs(a[p][c]) < 1e-12) return null
            val t = a[c]; a[c] = a[p]; a[p] = t
            for (r in 0 until k) if (r != c) {
                val f = a[r][c] / a[c][c]
                if (f != 0.0) for (j in c..k) a[r][j] -= f * a[c][j]
            }
        }
        return DoubleArray(k) { a[it][k] / a[it][it] }
    }
}
