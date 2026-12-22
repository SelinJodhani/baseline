package app.baseline.ui.story

import app.baseline.insight.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoryLeadTest {
    @Test fun `the comparison comes first`() {
        val n = Now("65", "ms", "In your normal range", Level.Good)
        assertEquals("In your normal range. 7-day average 63 ms.", pageLead(Metric.Hrv, n, "7-day average 63 ms."))
        assertEquals("nothing to compare yet", "Not enough readings yet.", pageLead(Metric.Hrv, n.copy(level = Level.Unknown), "Not enough readings yet."))
        assertEquals("already in the takeaway", "8,000 steps.", pageLead(Metric.Steps, n, "8,000 steps."))
    }

    @Test fun `good news is found word for word`() {
        val text = "Up 7%. Recovery is trending well."
        assertEquals("Recovery is trending well", text.substring(goodPhrase(text)!!))
        assertNull(goodPhrase("Go lighter for a few days."))
    }

    @Test fun `names inside a sentence`() {
        assertEquals("HRV", inSentence(Metric.Hrv))
        assertEquals("VO₂ max", inSentence(Metric.Vo2))
        assertEquals("resting heart rate", inSentence(Metric.RestingHr))
    }
}
