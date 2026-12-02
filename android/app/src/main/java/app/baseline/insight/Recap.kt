package app.baseline.insight

import app.baseline.data.Journal
import app.baseline.data.showNumbers
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The Sunday recap: one week (Monday to Sunday) in three lines, how many suggestions you followed, and one
 * thing to try next week. Pure: built from the engine and the journal, so it's testable and works offline.
 */
data class Recap(
    val start: LocalDate,
    val end: LocalDate,
    val lines: List<RecapLine>,
    /** (done, answered) "Did you?" answers this week; null when fewer than 3 answers. */
    val didYou: Pair<Int, Int>?,
    val tryTitle: String,
    val tryText: String,
) {
    val range: String get() = rangeText(start, end)

    enum class Area { Sleep, Recovery, Movement }

    data class RecapLine(val area: Area, val title: String, val text: String, val level: Level)

    companion object {
        /** The week a recap is about on [today]: this week on Sunday, otherwise the week that ended last Sunday. */
        fun weekEnd(today: LocalDate): LocalDate =
            if (today.dayOfWeek == DayOfWeek.SUNDAY) today else today.with(TemporalAdjusters.previous(DayOfWeek.SUNDAY))

        /** Today offers the recap from Sunday 18:00 to the end of Monday. */
        fun offeredOn(today: LocalDate, hour: Int): Boolean =
            (today.dayOfWeek == DayOfWeek.SUNDAY && hour >= 18) || today.dayOfWeek == DayOfWeek.MONDAY

        fun rangeText(a: LocalDate, b: LocalDate): String {
            val day = DateTimeFormatter.ofPattern("d", Locale.getDefault())
            val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
            return if (a.month == b.month) "${a.format(day)}–${b.format(dayMonth)}" else "${a.format(dayMonth)} – ${b.format(dayMonth)}"
        }

        /** [strongestPattern]: the best Patterns finding as (title, try-text), used ahead of the generic tips. */
        fun of(e: InsightEngine, i: Insights, journal: Journal, end: LocalDate, strongestPattern: Pair<String, String>? = null): Recap {
            val start = end.minusDays(6)
            val numbers = e.settings.showNumbers()
            val week = e.dates(7, end)
            val prev = e.dates(7, end.minusDays(7))

            // Sleep: average total sleep against the goal, and the change from the week before.
            val need = e.settings.sleepNeedMin
            val nights = week.mapNotNull { e.advanced.totalSleep(it) }
            val prevNights = prev.mapNotNull { e.advanced.totalSleep(it) }
            val sleepLine = if (nights.size < 3) {
                Recap.RecapLine(Area.Sleep, "Sleep", "Too few nights recorded this week to say much.", Level.Unknown)
            } else {
                val avg = nights.average()
                val level = when { avg >= need - 15 -> Level.Good; avg >= need - 60 -> Level.Fair; else -> Level.Low }
                val delta = if (prevNights.size >= 3) avg - prevNights.average() else null
                val text = if (numbers) {
                    val change = delta?.let { d ->
                        when {
                            abs(d) < 10 -> ", about the same as the week before"
                            d > 0 -> ", ${mins(d)} more than the week before"
                            else -> ", ${mins(-d)} less than the week before"
                        }
                    }.orEmpty()
                    "${hm(avg)} a night on average$change. Your goal is ${hm(need.toDouble())}."
                } else {
                    val vsGoal = when (level) { Level.Good -> "Close to your goal"; Level.Fair -> "A little short of your goal"; else -> "Well short of your goal" }
                    val change = delta?.let { d -> when { abs(d) < 10 -> ", much like the week before"; d > 0 -> ", more than the week before"; else -> ", less than the week before" } }.orEmpty()
                    "$vsGoal$change."
                }
                Recap.RecapLine(Area.Sleep, "Sleep", text, level)
            }

            // Recovery: nights with HRV in or above your normal range.
            val band = i.hrv.baseline
            val hrvNights = week.mapNotNull { d -> e.day(d)?.sleepHrv }
            val recoveryLine = if (band == null || hrvNights.size < 3) {
                Recap.RecapLine(Area.Recovery, "Recovery", "Not enough HRV readings this week to compare with your normal.", Level.Unknown)
            } else {
                // "Held up" = not clearly low: above mean − 1 SD. The ±0.5 SD Today band would call a third of
                // perfectly ordinary nights "below normal", which reads wrong over a whole week.
                val ok = hrvNights.count { it >= band.mean - band.sd }
                val share = ok.toDouble() / hrvNights.size
                val level = when { share >= .7 -> Level.Good; share >= .4 -> Level.Fair; else -> Level.Low }
                val pct = ((hrvNights.average() / band.mean - 1) * 100).roundToInt()
                val text = if (numbers) {
                    val avgText = when { abs(pct) < 3 -> "right on your normal"; pct > 0 -> "$pct% above your normal"; else -> "${-pct}% below your normal" }
                    "HRV held up on $ok of ${hrvNights.size} nights; the week averaged $avgText."
                } else when (level) {
                    Level.Good -> "Most nights, your body recovered well."
                    Level.Fair -> "A mixed week: some nights recovered well, some didn't."
                    else -> "Most nights ran below your normal. Your body was working hard."
                }
                Recap.RecapLine(Area.Recovery, "Recovery", text, level)
            }

            // Movement: active minutes against the weekly goal, and steps per day.
            val goal = e.settings.weeklyActiveGoal
            val days = week.mapNotNull { e.day(it) }
            val active = days.mapNotNull { e.activeMinutes(it) }.sum().roundToInt()
            val steps = days.mapNotNull { it.steps }.takeIf { it.isNotEmpty() }?.average()
            val moveLine = if (days.isEmpty()) {
                Recap.RecapLine(Area.Movement, "Movement", "No activity recorded this week.", Level.Unknown)
            } else {
                val level = when { active >= goal -> Level.Good; active >= goal / 2 -> Level.Fair; else -> Level.Low }
                val text = if (numbers) {
                    val stepsText = steps?.let { ", and ${"%,d".format(Locale.getDefault(), (it / 100).roundToInt() * 100)} steps a day" }.orEmpty()
                    "$active of $goal active minutes$stepsText."
                } else when (level) {
                    Level.Good -> "You met your weekly movement goal."
                    Level.Fair -> "Part of the way to your movement goal."
                    else -> "A quiet week for movement."
                }
                Recap.RecapLine(Area.Movement, "Movement", text, level)
            }

            val lines = listOf(sleepLine, recoveryLine, moveLine)
            val answers = week.mapNotNull { journal.entry(it)?.focusDone }
            val didYou = if (answers.size >= 3) answers.count { it } to answers.size else null

            val (tryTitle, tryText) = strongestPattern ?: tip(lines)
            return Recap(start, end, lines, didYou, tryTitle, tryText)
        }

        private val rank = mapOf(Level.Low to 0, Level.Fair to 1, Level.Good to 2, Level.Great to 3)

        /** One small, doable thing for the weakest area (sleep first on a tie). */
        internal fun tip(lines: List<Recap.RecapLine>): Pair<String, String> {
            val weakest = lines.filter { it.level != Level.Unknown }.minByOrNull { rank[it.level] ?: 9 }
            if (weakest == null || (rank[weakest.level] ?: 0) >= 2) {
                return "Keep the rhythm" to "A good week. Keep the same bedtime and the same mix of easy and harder days."
            }
            return when (weakest.area) {
                Area.Sleep -> "Lights out 30 minutes earlier" to "On three nights this week, start winding down half an hour earlier. Extra sleep is the quickest win."
                Area.Recovery -> "Two easy days in a row" to "Put two easy days back to back this week, and protect the night after your hardest session."
                Area.Movement -> "Two brisk walks" to "Add a 30-minute brisk walk on two days you'd usually skip. It counts towards your goal and helps sleep."
            }
        }

        private fun hm(min: Double): String {
            val m = min.roundToInt()
            return if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} min"
        }

        private fun mins(m: Double): String = "${m.roundToInt()} min"
    }
}
