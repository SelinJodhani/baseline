package app.baseline.insight

import app.baseline.data.LifeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HeadlineTest {
    @Test fun sleepAndReadinessTogether() {
        assertEquals("You slept well and you're ready", todayHeadline(Verb.Ready, false, Level.Great).text)
        assertEquals("ready", todayHeadline(Verb.Ready, false, Level.Great).accent)
        assertEquals("A short night, but you're ready for more", todayHeadline(Verb.Push, false, Level.Fair).text)
        assertEquals("You slept well, but take it easy today", todayHeadline(Verb.Easy, false, Level.Great).text)
        assertEquals("A very short night, so today is for recovery", todayHeadline(Verb.Recover, false, Level.Low).text)
    }

    @Test fun missingOrHeldSleepIsNotMentioned() {
        assertEquals("You are ready", todayHeadline(Verb.Ready, false, Level.Unknown).text)
        val held = todayHeadline(Verb.Easy, false, Level.Low, holdSleep = true).text
        assertEquals("Take it easy today", held)
        assertFalse(held.contains("night"))
    }

    @Test fun noVerdictYet() {
        assertEquals("Learning your normal", todayHeadline(null, true, Level.Great).text)
        assertEquals("Waiting for last night's readings", todayHeadline(null, false, Level.Unknown).text)
        assertEquals("No readiness for this day", todayHeadline(null, false, Level.Unknown, past = true).text)
    }

    @Test fun modesComeFirstButNotOnPastDays() {
        assertEquals("Rest and recover", todayHeadline(Verb.Ready, false, Level.Great, LifeMode.Sick, signalsOff = true).text)
        assertEquals("Your signals are off", todayHeadline(Verb.Ready, false, Level.Great, signalsOff = true).text)
        assertEquals("You slept well and you were ready", todayHeadline(Verb.Ready, false, Level.Great, LifeMode.Rest, past = true).text)
    }

    @Test fun neverUsesDashes() {
        for (v in listOf(null) + Verb.entries) for (l in Level.entries) for (past in listOf(true, false)) {
            val t = todayHeadline(v, false, l, past = past).text
            assertFalse(t, t.contains("—") || t.contains("–") || t.contains(" - "))
        }
    }
}
