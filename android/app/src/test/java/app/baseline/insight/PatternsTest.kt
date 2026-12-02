package app.baseline.insight

import app.baseline.data.AppSettings
import app.baseline.data.Day
import app.baseline.data.Journal
import app.baseline.data.Sleep
import app.baseline.data.Summary
import app.baseline.data.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

class PatternsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 2)

    /** 150 days of ordinary noise; nights after a day in [hit] get HRV × [hrvFactor]. */
    private fun summary(hit: Set<LocalDate>, hrvFactor: Double = 0.88): Summary {
        val r = Random(5)
        fun gauss() = generateSequence { r.nextDouble() }.take(12).sum() - 6.0
        val days = (149 downTo 0).map { i ->
            val d = today.minusDays(i.toLong())
            val after = d.minusDays(1) in hit
            val hrv = exp(ln(60.0) + 0.07 * gauss()) * (if (after) hrvFactor else 1.0)
            Day(date = d.toString(), sleepHrv = hrv, restingHr = 55 + gauss(), steps = 8000.0)
        }
        val sleeps = (149 downTo 0).map { i ->
            val min = (450 + 25 * gauss()).toInt()
            val wake = ZonedDateTime.of(today.minusDays(i.toLong()), LocalTime.of(7, 0), zone).toEpochSecond()
            Sleep(start = wake - min * 60L, end = wake, durationMin = min)
        }
        return Summary(timezone = zone.id, days = days, sleeps = sleeps)
    }

    /** Every day in the last 100 reviewed; [tags] says which tags a day carries. */
    private fun journal(tags: (LocalDate) -> List<String>): Journal {
        var j = Journal()
        (1..100).forEach { k -> val d = today.minusDays(k.toLong()); j = j.withReviewed(d).withTags(d, tags(d)) }
        return j
    }

    private fun run(s: Summary, j: Journal): Patterns.Result {
        val e = InsightEngine(s, AppSettings(), ZonedDateTime.of(today, LocalTime.of(9, 0), zone).toInstant(), j)
        return Patterns.compute(e, j, e.today)
    }

    private fun pick(seed: Int, p: Double): Set<LocalDate> {
        val r = Random(seed)
        return (1..100).map { today.minusDays(it.toLong()) }.filter { r.nextDouble() < p }.toSet()
    }

    @Test fun drinksThatLowerHrvShowUpAsACard() {
        val drinks = pick(3, 0.25)
        val meals = pick(4, 0.25)
        val res = run(summary(drinks), journal { d -> listOfNotNull(Tags.ALCOHOL_2.takeIf { d in drinks }, Tags.LATE_MEAL.takeIf { d in meals }) })
        val f = res.findings.first()
        assertEquals(Patterns.Outcome.Hrv, f.outcome)
        assertTrue(f.text, f.text.contains("lower HRV") && f.text.startsWith("Nights after"))
        assertTrue(f.worse)
        assertTrue("late meals have no effect", res.findings.none { it.group.id == Tags.LATE_MEAL })
        assertTrue(res.noClearLink.toString(), "A late meal" in res.noClearLink)
        assertTrue(Patterns.tip(res)!!.first == "Fewer drinks")
    }

    @Test fun randomTagsWithNoEffectShowNothing() {
        val sets = Tags.others.mapIndexed { i, t -> t to pick(20 + i, 0.3) }.toMap()
        val res = run(summary(emptySet()), journal { d -> sets.filterValues { d in it }.keys.toList() })
        assertTrue(res.findings.toString(), res.findings.isEmpty())
        assertEquals(Tags.others.size, res.noClearLink.size)
    }

    @Test fun tooFewTaggedDaysSaysHowManySoFar() {
        val few = (2..6).map { today.minusDays(it * 7L) }.toSet()
        val res = run(summary(few), journal { d -> if (d in few) listOf(Tags.LATE_MEAL) else emptyList() })
        assertTrue(res.findings.isEmpty())
        assertEquals(listOf("A late meal" to 5), res.building)
    }

    @Test fun demoDataShowsItsDrinksPattern() {
        val s = app.baseline.data.DemoData.generate(today, zone)
        val j = app.baseline.data.DemoData.journal(today)
        val res = run(s, j)
        assertTrue(res.toString(), res.findings.any { it.group.id.startsWith("alcohol") && it.worse })
        assertTrue(res.toString(), res.findings.none { it.group.id == Tags.LATE_MEAL || it.group.id == Tags.STRESS })
    }

    @Test fun benjaminiHochbergDropsALoneMarginalHit() {
        // One p of 0.04 among 20 tests: fine on its own, not after controlling false discoveries.
        assertEquals(0, Patterns.bhCount(listOf(0.04) + List(19) { 0.5 }, 0.10))
        assertEquals(2, Patterns.bhCount(listOf(0.001, 0.004) + List(18) { 0.6 }, 0.10))
    }

    @Test fun olsRecoversCoefficients() {
        val r = Random(1)
        val x = List(200) { doubleArrayOf(1.0, if (it % 3 == 0) 1.0 else 0.0, r.nextDouble()) }
        val y = x.map { 2.0 - 0.5 * it[1] + 3.0 * it[2] }
        val b = Ols.fit(x, y)!!
        assertEquals(2.0, b[0], 1e-3); assertEquals(-0.5, b[1], 1e-3); assertEquals(3.0, b[2], 1e-3)
    }
}
