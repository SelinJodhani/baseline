package app.baseline.insight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoveStoryTest {
    @Test fun `lead follows the week`() {
        assertEquals("You've hit this week's target", MoveStory.lead(150, 150, false))
        assertEquals("30 minutes to this week's target", MoveStory.lead(120, 150, false))
        assertEquals("1 minute to this week's target", MoveStory.lead(149, 150, false))
        assertEquals("No active minutes in the last 7 days", MoveStory.lead(0, 150, false))
        assertEquals("Targets are paused for now", MoveStory.lead(200, 150, true))
    }

    @Test fun `detail states only what the numbers support`() {
        assertEquals("More than double your weekly target of 150.", MoveStory.detail(318, 150, false))
        assertEquals("Your weekly target is 150.", MoveStory.detail(300, 150, false))
        assertEquals("Your weekly target is 150. Up to 300 brings extra benefit.", MoveStory.detail(160, 150, false))
        assertEquals("Your weekly target is 150. One brisk 30 minute walk gets you there.", MoveStory.detail(125, 150, false))
        assertEquals("Your weekly target is 150. About 5 brisk 30 minute walks get you there.", MoveStory.detail(0, 150, false))
    }

    @Test fun `zone shares need recorded zones`() {
        assertNull(MoveStory.zoneShares(null))
        assertNull(MoveStory.zoneShares(emptyList()))
        assertNull(MoveStory.zoneShares(listOf(0, 0, 0)))
        assertEquals(listOf(.5f, 1f, 0f), MoveStory.zoneShares(listOf(300, 600, 0)))
    }
}
