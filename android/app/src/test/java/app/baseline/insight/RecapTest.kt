package app.baseline.insight

import app.baseline.data.AppSettings
import app.baseline.data.Day
import app.baseline.data.Journal
import app.baseline.data.Sleep
import app.baseline.data.Summary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class RecapTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val sunday = LocalDate.of(2026, 11, 29)
    private val settings = AppSettings(sleepNeedMin = 480, weeklyActiveGoal = 150)

    /** 60 days ending [end]; the last 7 sleep [weekSleep] min, earlier ones [prevSleep]. */
    private fun summary(end: LocalDate, weekSleep: Int, prevSleep: Int = 480, activePerDay: Double = 25.0, hrvWeek: Double = 60.0): Summary {
        val days = (59 downTo 0).map { i ->
            val d = end.minusDays(i.toLong())
            val wobble = if (i % 2 == 0) 2.0 else -2.0
            Day(date = d.toString(), sleepHrv = (if (i < 7) hrvWeek else 60.0) + wobble, restingHr = 55.0, steps = 8000.0, activeMinutes = activePerDay)
        }
        val sleeps = (59 downTo 0).map { i ->
            val min = if (i < 7) weekSleep else prevSleep
            val wake = ZonedDateTime.of(end.minusDays(i.toLong()), LocalTime.of(7, 0), zone).toEpochSecond()
            Sleep(start = wake - min * 60L, end = wake, durationMin = min)
        }
        return Summary(timezone = zone.id, days = days, sleeps = sleeps)
    }

    private fun recap(s: Summary, journal: Journal = Journal(), st: AppSettings = settings): Recap {
        val at = ZonedDateTime.of(sunday, LocalTime.of(19, 0), zone).toInstant()
        val e = InsightEngine(s, st, at, journal)
        return Recap.of(e, e.compute(), journal, Recap.weekEnd(e.today))
    }

    @Test fun weekIsMondayToSunday() {
        assertEquals(sunday, Recap.weekEnd(sunday))
        assertEquals(sunday, Recap.weekEnd(sunday.plusDays(1)))
        assertEquals(sunday, Recap.weekEnd(sunday.plusDays(6)))
        assertEquals(DayOfWeek.MONDAY, Recap.weekEnd(sunday).minusDays(6).dayOfWeek)
        assertTrue(Recap.offeredOn(sunday, 19))
        assertFalse(Recap.offeredOn(sunday, 10))
        assertTrue(Recap.offeredOn(sunday.plusDays(1), 8))
        assertFalse(Recap.offeredOn(sunday.plusDays(2), 8))
    }

    @Test fun shortSleepWeekSaysSoAndSuggestsSleep() {
        val r = recap(summary(sunday, weekSleep = 380, prevSleep = 470))
        val sleep = r.lines.first { it.area == Recap.Area.Sleep }
        assertEquals(Level.Low, sleep.level)
        assertTrue(sleep.text, sleep.text.contains("6 h 20 min a night"))
        assertTrue(sleep.text, sleep.text.contains("90 min less than the week before"))
        assertEquals("Lights out 30 minutes earlier", r.tryTitle)
    }

    @Test fun goodWeekKeepsTheRhythmAndCalmModeHasNoNumbers() {
        val r = recap(summary(sunday, weekSleep = 480, activePerDay = 30.0))
        assertEquals("Keep the rhythm", r.tryTitle)
        val calm = recap(summary(sunday, weekSleep = 480, activePerDay = 30.0), st = settings.copy(calmMode = true))
        calm.lines.forEach { assertTrue(it.text, it.text.none(Char::isDigit)) }
    }

    @Test fun lowActivityWeekPointsAtMovement() {
        val r = recap(summary(sunday, weekSleep = 480, activePerDay = 5.0))
        assertEquals(Level.Low, r.lines.first { it.area == Recap.Area.Movement }.level)
        assertEquals("Two brisk walks", r.tryTitle)
    }

    @Test fun didYouNeedsThreeAnswers() {
        val s = summary(sunday, weekSleep = 480)
        var j = Journal().withFocusDone(sunday.minusDays(1), true).withFocusDone(sunday.minusDays(2), false)
        assertNull(recap(s, j).didYou)
        j = j.withFocusDone(sunday.minusDays(3), true)
        assertEquals(2 to 3, recap(s, j).didYou)
    }
}
