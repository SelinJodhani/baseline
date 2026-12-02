package app.baseline.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class JournalCompatTest {
    // Same configuration as JournalStore.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun journalsWrittenBeforeTagsStillDecode() {
        val old = """{"entries":{"2026-11-20":{"feel":"Drained","mode":"Sick","tags":[]}},"mode":{"mode":"Rest","start":"2026-11-28"}}"""
        val j = json.decodeFromString(Journal.serializer(), old)
        val e = j.entry(LocalDate.parse("2026-11-20"))!!
        assertEquals(LifeMode.Sick, e.mode)
        assertTrue(e.tags.isEmpty())
        assertNull(e.focus)
        assertNull(e.focusDone)
        assertEquals(false, e.reviewed)
        assertEquals(LifeMode.Rest, j.mode?.mode)
    }

    @Test fun newFieldsRoundTripAndUnknownTagsSurvive() {
        val d = LocalDate.parse("2026-12-01")
        val j = Journal().withFocus(d, "Keep it easy").withFocusDone(d, true).withTags(d, listOf(Tags.LATE_MEAL, "something_new")).withReviewed(d)
        val back = json.decodeFromString(Journal.serializer(), json.encodeToString(Journal.serializer(), j))
        assertEquals(j, back)
        assertEquals(listOf(Tags.LATE_MEAL, "something_new"), back.tagsOn(d))
    }

    @Test fun firstFocusOfTheDayIsKept() {
        val d = LocalDate.parse("2026-12-01")
        val j = Journal().withFocus(d, "Make today a recovery day").withFocus(d, "Get some steps in")
        assertEquals("Make today a recovery day", j.entry(d)?.focus)
    }

    @Test fun drinkCountsAreExclusiveOthersToggle() {
        var t = Tags.toggle(emptyList(), Tags.ALCOHOL_1)
        t = Tags.toggle(t, Tags.STRESS)
        t = Tags.toggle(t, Tags.ALCOHOL_3)
        assertEquals(listOf(Tags.ALCOHOL_3, Tags.STRESS), t)
        assertEquals(listOf(Tags.ALCOHOL_3), Tags.toggle(t, Tags.STRESS))
    }
}
