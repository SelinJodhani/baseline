package app.baseline.health

import app.baseline.health.HcSummary.Interval
import app.baseline.health.HcSummary.Sample
import app.baseline.health.HcSummary.SleepRec
import app.baseline.insight.InsightEngine
import app.baseline.data.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class HcSummaryTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val zepp = "com.huami.watch.hmwatchmanager"
    private val phone = "com.google.android.apps.fitness"
    private val self = "app.baseline"
    private fun t(d: Int, h: Int, m: Int = 0) = ZonedDateTime.of(LocalDate.of(2026, 12, d), LocalTime.of(h, m), zone).toEpochSecond()

    private val night = SleepRec(
        t(1, 23), t(2, 7), zepp,
        listOf(Triple(t(1, 23), t(2, 1), "light"), Triple(t(2, 1), t(2, 2), "deep"), Triple(t(2, 2), t(2, 2, 20), "awake"), Triple(t(2, 2, 20), t(2, 7), "rem")),
    )

    private fun input() = HcSummary.Input(
        heartRate = (0 until 40).map { Sample(t(2, 1) + it * 300L, 50.0 + it % 7, zepp) } + listOf(Sample(t(2, 12), 120.0, zepp)),
        hrv = listOf(Sample(t(2, 3), 60.0, zepp), Sample(t(2, 5), 70.0, zepp), Sample(t(2, 5), 999.0, self), Sample(t(2, 15), 20.0, zepp)),
        restingHr = listOf(Sample(t(2, 8), 53.0, zepp)),
        respRate = listOf(Sample(t(2, 4), 14.5, zepp)),
        steps = listOf(Interval(t(2, 9), t(2, 10), 3000.0, zepp), Interval(t(2, 11), t(2, 12), 2000.0, zepp), Interval(t(2, 9), t(2, 12), 4000.0, phone), Interval(t(2, 9), t(2, 10), 9999.0, self)),
        sleeps = listOf(night, night.copy(start = t(2, 0), origin = phone, stages = emptyList()), night.copy(start = t(1, 20), origin = self)),
    )

    @Test fun recordsBecomeOneDayAndOneNight() {
        val s = HcSummary.build(input(), zone, self, t(2, 20))
        val day = s.days.single { it.date == "2026-12-02" }
        assertEquals(5000.0, day.steps!!, 0.0) // Zepp's 5,000 beat the phone's 4,000; never added together
        assertEquals(65.0, day.sleepHrv!!, 0.001) // only readings inside the night, and never Baseline's own
        assertEquals(53.0, day.restingHr!!, 0.0)
        assertEquals(14.5, day.respRate!!, 0.0)
        val sleep = s.sleeps.single()
        assertEquals(t(1, 23), sleep.start) // the longest session that isn't Baseline's own
        assertEquals(60, sleep.deepMin)
        assertEquals(20, sleep.awakeMin)
        assertEquals(460, sleep.asleepMin)
        assertEquals(4, sleep.stageSpans.size)
        assertTrue(s.hourly.heartRate.isNotEmpty())
        assertEquals(t(2, 15), s.freshness.lastReadingAt) // the latest reading of any kind
    }

    @Test fun nothingButBaselinesOwnRecordsMeansNoData() {
        val own = HcSummary.Input(hrv = listOf(Sample(t(2, 3), 60.0, self)), steps = listOf(Interval(t(2, 9), t(2, 10), 100.0, self)))
        val s = HcSummary.build(own, zone, self, t(2, 20))
        assertTrue(s.days.isEmpty())
        assertNull(s.freshness.lastReadingAt)
    }

    @Test fun theEngineRunsOnAHealthConnectSummary() {
        val s = HcSummary.build(input(), zone, self, t(2, 20))
        val i = InsightEngine(s, AppSettings(), java.time.Instant.ofEpochSecond(t(2, 20))).compute()
        assertEquals(LocalDate.of(2026, 12, 2), i.today)
        assertEquals(460, i.sleep.asleepMin)
    }
}
