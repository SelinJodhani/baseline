package app.baseline.notify

import app.baseline.data.AppSettings
import app.baseline.data.Journal
import app.baseline.data.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class NotifyPlannerTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val all = AppSettings(notifyMorning = true, notifySignals = true, notifyWindDown = true, notifyEvening = true, notifyRecap = true)
    private fun at(day: Int, h: Int, m: Int = 0) = ZonedDateTime.of(LocalDate.of(2026, 12, day), LocalTime.of(h, m), zone)

    @Test fun offTypesNeverGoOut() {
        assertFalse(NotifyPlanner.decide(NotifyType.Morning, at(2, 8), NotifyState(), AppSettings()).first)
    }

    @Test fun quietHoursWrapMidnightButWindDownIsExempt() {
        assertTrue(NotifyPlanner.inQuietHours(LocalTime.of(23, 0), 22 * 60 + 30, 7 * 60))
        assertTrue(NotifyPlanner.inQuietHours(LocalTime.of(6, 59), 22 * 60 + 30, 7 * 60))
        assertFalse(NotifyPlanner.inQuietHours(LocalTime.of(7, 0), 22 * 60 + 30, 7 * 60))
        assertFalse(NotifyPlanner.decide(NotifyType.Evening, at(2, 23), NotifyState(), all).first)
        assertTrue(NotifyPlanner.decide(NotifyType.WindDown, at(2, 23), NotifyState(), all).first)
    }

    @Test fun twoADayAndOneOfEachKind() {
        var st = NotifyState()
        st = NotifyPlanner.sent(st, NotifyType.Morning, at(2, 8))
        assertFalse("same kind twice a day", NotifyPlanner.decide(NotifyType.Morning, at(2, 12), st, all).first)
        st = NotifyPlanner.sent(st, NotifyType.Evening, at(2, 21))
        assertFalse("third of the day", NotifyPlanner.decide(NotifyType.WindDown, at(2, 22), st, all).first)
        assertTrue("next day is fine", NotifyPlanner.decide(NotifyType.Morning, at(3, 8), st, all).first)
    }

    @Test fun tenAWeekAndThreeWindDowns() {
        var st = NotifyState()
        (1..3).forEach { d -> st = NotifyPlanner.sent(st, NotifyType.WindDown, at(d, 22)) }
        assertFalse(NotifyPlanner.decide(NotifyType.WindDown, at(4, 22), st, all).first)
        var busy = NotifyState()
        (1..5).forEach { d ->
            busy = NotifyPlanner.opened(NotifyPlanner.sent(busy, NotifyType.Morning, at(d, 8)), NotifyType.Morning)
            busy = NotifyPlanner.opened(NotifyPlanner.sent(busy, NotifyType.Evening, at(d, 21)), NotifyType.Evening)
        }
        assertFalse("ten this week already", NotifyPlanner.decide(NotifyType.Morning, at(6, 8), busy, all).first)
        assertTrue("a week later", NotifyPlanner.decide(NotifyType.Morning, at(9, 8), busy, all).first)
    }

    @Test fun ignoredThreeTimesHalvesUntilOpened() {
        var st = NotifyState()
        (1..4).forEach { d -> st = NotifyPlanner.sent(st, NotifyType.Evening, at(d, 21)) } // 3 ignored before the 4th
        assertEquals(3, st.ignored["evening"])
        val results = (5..8).map { d ->
            val (ok, next) = NotifyPlanner.decide(NotifyType.Evening, at(d, 21), st, all)
            st = if (ok) NotifyPlanner.sent(next, NotifyType.Evening, at(d, 21)) else next
            ok
        }
        assertEquals(listOf(false, true, false, true), results)
        st = NotifyPlanner.opened(st, NotifyType.Evening)
        assertTrue(NotifyPlanner.decide(NotifyType.Evening, at(9, 21), st, all).first)
    }

    @Test fun signalsAtMostWeekly() {
        val st = NotifyPlanner.sent(NotifyState(), NotifyType.Signals, at(1, 9))
        assertFalse(NotifyPlanner.decide(NotifyType.Signals, at(5, 9), st, all).first)
        assertTrue(NotifyPlanner.decide(NotifyType.Signals, at(8, 10), st, all).first)
    }

    @Test fun eveningOnlyWhenNothingTagged() {
        val d = LocalDate.of(2026, 12, 2)
        assertNotNull(NotifyPlanner.evening(Journal(), d))
        assertNull(NotifyPlanner.evening(Journal().withTags(d, listOf(Tags.STRESS)), d))
    }

    @Test fun schedulingTimes() {
        val now = at(2, 22, 30)
        assertEquals(at(3, 22, 15), NotifyPlanner.windDownAt(now, LocalTime.of(23, 0)))
        assertEquals(at(2, 22, 45), NotifyPlanner.windDownAt(now, LocalTime.of(23, 30)))
        assertEquals(at(3, 21, 30), NotifyPlanner.nextAt(now, 21 * 60 + 30))
        val recap = NotifyPlanner.nextRecapAt(now)
        assertEquals(DayOfWeek.SUNDAY, recap.dayOfWeek)
        assertEquals(19, recap.hour)
        assertTrue(recap.isAfter(now))
    }
}
