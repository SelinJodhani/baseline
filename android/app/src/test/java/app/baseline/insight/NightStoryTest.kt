package app.baseline.insight

import app.baseline.data.Sleep
import app.baseline.insight.NightStory.Usual
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NightStoryTest {
    private fun night(deep: Int? = 90, rem: Int? = 100, awake: Int? = 20, wakes: Int? = 2) =
        Sleep(start = 0, end = 8 * 3600L, durationMin = 460, deepMin = deep, lightMin = 270, remMin = rem, awakeMin = awake, wakeCount = wakes)

    @Test fun usualNeedsSevenOtherNights() {
        assertNull(NightStory.vsUsual(120, List(6) { 90 }))
        assertNull(NightStory.vsUsual(null, List(20) { 90 }))
        assertNull("nights without a reading don't count", NightStory.vsUsual(120, List(6) { 90 } + List(10) { null }))
        val v = NightStory.vsUsual(113, List(7) { 90 })!!
        assertEquals(Usual.More, v.usual)
        assertEquals("23 min more than usual", v.text)
        assertEquals("About your usual", NightStory.vsUsual(95, List(7) { 90 })!!.text)
        assertEquals("30 min less than usual", NightStory.vsUsual(60, List(7) { 90 })!!.text)
    }

    @Test fun otherNightsLeavesTheNightItselfOut() {
        val d = LocalDate.of(2026, 3, 10)
        val mains = (0..40).associate { d.minusDays(it.toLong()) to night(deep = it) }
        val others = NightStory.otherNights(mains, d)
        assertEquals(28, others.size)
        assertEquals(1, others.first().deepMin)
    }

    @Test fun titles() {
        val more = NightStory.VsUsual(30, Usual.More)
        assertEquals("A long, deep night", NightStory.title(Level.Great, more))
        assertEquals("A full night", NightStory.title(Level.Great, null))
        assertEquals("A short but deep night", NightStory.title(Level.Fair, more))
        assertEquals("No recent night", NightStory.title(Level.Unknown, null))
    }

    @Test fun leads() {
        val more = NightStory.VsUsual(30, Usual.More)
        assertEquals(
            "You got your full 8 hours, with more deep sleep than usual. You're still catching up from earlier this week.",
            NightStory.lead(481, 480, Level.Great, more, null, 281)!!.text,
        )
        assertEquals("You got about the 8 hours you need.", NightStory.lead(470, 480, Level.Great, null, null, 10)!!.text)
        assertEquals("You slept 6h 10m of the 7h 30m you need. It adds to a short week.", NightStory.lead(370, 450, Level.Fair, null, null, 120)!!.text)
        assertNull(NightStory.lead(null, 480, Level.Unknown, null, null, 0))
    }

    @Test fun factorsSkipWhatIsMissing() {
        assertTrue(NightStory.factors(night(null, null, null, null), emptyList(), null) { "" }.isEmpty())
        val few = NightStory.factors(night(), emptyList(), null) { "" }
        assertEquals(listOf("Deep sleep", "REM sleep", "Woke 2 times"), few.map { it.title })
        assertNull("no history, no comparison", few[0].detail)
        assertNull(few[0].good)
        assertEquals("", few[2].value)
    }

    @Test fun lateHeartRateLowIsAmberAndOutsideTheNightIsIgnored() {
        fun dip(at: Long, t: DipTiming) = HrDip(LocalDate.of(2026, 3, 10), 51.0, at, .8, t, approximate = false)
        val late = NightStory.factors(night(), emptyList(), dip(3600, DipTiming.Late)) { "1:00 AM" }.first { it.kind == NightStory.Kind.Heart }
        assertEquals(false, late.good); assertEquals("1:00 AM", late.value)
        assertFalse(NightStory.factors(night(), emptyList(), dip(9 * 3600L, DipTiming.Late)) { "" }.any { it.kind == NightStory.Kind.Heart })
    }

    @Test fun weekAndRhythm() {
        val (short, more) = NightStory.week(281, 7, Level.Great)
        assertEquals("4h 41m short over 7 nights", short.text); assertEquals("4h 41m short", short.accent)
        assertTrue(more.startsWith("One good night"))
        assertEquals("On track over 5 nights", NightStory.week(20, 5, Level.Good).first.text)
        assertEquals("No nights recorded this week", NightStory.week(0, 0, Level.Unknown).first.text)
        assertEquals("You drift about 50 min later on free days.", NightStory.drift(50.0, 40.0))
        assertEquals("Weekends look much the same as weekdays.", NightStory.drift(-10.0, 40.0))
        assertNull(NightStory.drift(null, null))
        assertEquals("Fairly regular bedtimes", NightStory.bedtimes(40.0))
    }
}
