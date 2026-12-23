package app.baseline.insight

import app.baseline.data.Workout
import app.baseline.data.WorkoutDetail
import app.baseline.data.WorkoutSplit
import app.baseline.data.ZoneTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutStoryTest {
    private val day = 86_400L
    private val now = 1_790_000_000L

    private fun workout(
        id: String = "now", type: String = "running", daysAgo: Int = 0, minutes: Int = 50, km: Double? = 10.0, hr: Double? = 150.0,
        moving: Int? = null, zones: List<Int>? = null, maxHr: Double? = null,
    ) = Workout(
        id = id, type = type, start = now - daysAgo * day, end = now - daysAgo * day + minutes * 60, distanceM = km?.times(1000),
        avgHr = hr, maxHr = maxHr, movingSec = moving, zoneSeconds = zones,
    )

    private fun detail(
        splits: List<Int> = emptyList(), last: WorkoutSplit? = null, heart: List<List<Double>> = emptyList(), minutes: Int = 50,
        zones: List<ZoneTime> = emptyList(),
    ) = WorkoutDetail(
        id = "now", start = now, end = now + minutes * 60, heartRate = heart,
        splits = splits.mapIndexed { i, s -> WorkoutSplit(i + 1, s) } + listOfNotNull(last), zones = zones,
    )

    // ---- The sentence

    @Test fun `faster second half`() {
        val s = WorkoutStory.lead(workout(), detail(listOf(360, 360, 340, 340)))!!
        assertEquals("You ran the second half 20 seconds per km faster than the first.", s.text)
        assertTrue(s.strong in s.text)
    }

    @Test fun `slower second half counts the part kilometre at the end`() {
        // 4.5 km: the first half ends a quarter into the third kilometre.
        val s = WorkoutStory.lead(workout(type = "walking"), detail(listOf(600, 600, 660, 660), WorkoutSplit(5, 330, 500.0, partial = true)))!!
        assertEquals("You walked the second half 53 seconds per km slower than the first.", s.text)
    }

    @Test fun `even pace only when every kilometre was close`() {
        assertEquals(
            "You kept an even pace, with every full kilometre within 4 seconds of the others.",
            WorkoutStory.lead(workout(), detail(listOf(350, 352, 354, 351)))!!.text,
        )
        // Halves alike, kilometres not: nothing to say about pace.
        assertNull(WorkoutStory.lead(workout(), detail(listOf(330, 380, 380, 330))))
    }

    @Test fun `three kilometres say nothing about halves`() = assertNull(WorkoutStory.lead(workout(), detail(listOf(400, 350, 300))))

    @Test fun `hardest stretch must stand out`() {
        fun heart(peak: Double) = (0..3000 step 10).map { listOf(it.toDouble(), if (it in 1800 until 2100) peak else 120.0) }
        assertEquals(
            "Your heart worked hardest from minute 30 to 35, averaging 150 bpm.",
            WorkoutStory.lead(workout(type = "badminton", km = null), detail(heart = heart(150.0)))!!.text,
        )
        assertNull(WorkoutStory.lead(workout(type = "badminton", km = null), detail(heart = heart(125.0))))
    }

    @Test fun `without detail the zones of the summary can speak`() {
        val s = WorkoutStory.lead(workout(zones = listOf(300, 1800, 600, 300, 0)), null)!!
        assertEquals("You spent 30 of 50 minutes in the easy zone.", s.text)
        assertNull(WorkoutStory.lead(workout(zones = listOf(600, 700, 700, 600, 400)), null))
        assertNull(WorkoutStory.lead(workout(), null))
    }

    // ---- Numbers

    @Test fun `stats show only what exists`() {
        assertEquals(listOf("Time"), WorkoutStory.stats(workout(type = "surfing", km = null, hr = null)).map { it.label })
        val run = WorkoutStory.stats(workout(maxHr = 172.0))
        assertEquals(listOf("Distance", "Time", "Pace", "Avg heart"), run.map { it.label })
        assertEquals("5:00", run[2].value)
        assertTrue("Highest" in WorkoutStory.stats(workout(type = "strength_training", km = null, maxHr = 146.0)).map { it.label })
    }

    @Test fun `pauses change time and pace together`() {
        val s = WorkoutStory.stats(workout(minutes = 60, moving = 3000))
        assertEquals("Moving time", s[1].label)
        assertEquals("50", s[1].value)
        assertEquals("5:00", s[2].value)
    }

    @Test fun `rides get speed and swims get neither`() {
        assertEquals("km/h", WorkoutStory.stats(workout(type = "cycling", minutes = 60, km = 25.0))[2].unit)
        assertNull(WorkoutStory.averagePace(workout(type = "swimming", km = 1.0)))
    }

    @Test fun `zones prefer the detail and hide when empty`() {
        val w = workout(zones = listOf(60, 0, 0, 0, 0))
        assertEquals(5, WorkoutStory.zones(w, null).size)
        assertEquals(listOf("Very light", "Hardest"), WorkoutStory.zones(w, detail(zones = List(6) { ZoneTime(110 + it * 15, 60) })).let { listOf(it.first().name, it.last().name) })
        assertTrue(WorkoutStory.zones(workout(zones = listOf(0, 0, 0, 0, 0)), null).isEmpty())
    }

    @Test fun `a route is expected only outdoors`() {
        assertTrue(WorkoutStory.expectsRoute(workout()))
        assertFalse(WorkoutStory.expectsRoute(workout(type = "treadmill")))
        assertFalse(WorkoutStory.expectsRoute(workout(type = "strength_training", km = null)))
    }

    // ---- Comparison

    private fun earlier(n: Int, minutes: Int = 50, km: Double? = 10.0, hr: Double? = 150.0, type: String = "running", firstDay: Int = 3) =
        (0 until n).map { workout("e$it", type, firstDay + it * 3, minutes, km, hr) }

    @Test fun `needs five earlier ones in ninety days`() {
        assertNull(WorkoutStory.compare(workout(), earlier(4)))
        assertNotNull(WorkoutStory.compare(workout(), earlier(5)))
        assertNull(WorkoutStory.compare(workout(), earlier(6, firstDay = 91)))
        assertNull(WorkoutStory.compare(workout(), earlier(6, type = "walking")))
        assertNull("later ones don't count", WorkoutStory.compare(workout(), earlier(6, firstDay = -30)))
    }

    @Test fun `same pace with a lower heart rate`() {
        val c = WorkoutStory.compare(workout(hr = 146.0), earlier(5))!!
        assertEquals("Same pace, lower heart rate", c.title)
        assertEquals("Your heart rate was 4 bpm lower than on your last 5 runs of about this distance.", c.text)
        assertEquals("A typical run for you", WorkoutStory.compare(workout(hr = 149.0), earlier(5))!!.title)
    }

    @Test fun `faster than usual`() {
        val c = WorkoutStory.compare(workout(minutes = 45), earlier(5))!!
        assertEquals("Faster than usual", c.title)
        assertEquals("30 seconds per km faster than your last 5 runs of about this distance, at about the same heart rate.", c.text)
    }

    @Test fun `other distances only compare length and heart rate`() {
        val c = WorkoutStory.compare(workout(minutes = 25, km = 5.0), earlier(5))!!
        assertEquals("Shorter than usual", c.title)
        assertEquals("Your last 5 averaged 50 minutes at 150 bpm.", c.text)
    }

    @Test fun `strength compares with the last ten at most`() {
        val c = WorkoutStory.compare(workout(type = "strength_training", km = null, hr = 118.0), earlier(14, 55, null, 116.0, "strength_training"))!!
        assertEquals("A typical session for you", c.title)
        assertEquals("Your last 10 averaged 55 minutes at 116 bpm.", c.text)
    }

    // ---- Chart geometry

    @Test fun `readings split at gaps`() {
        val points = (listOf(0, 5, 10, 15, 20) + listOf(100, 105, 110)).map { SeriesPoint(it, 100.0) }
        assertEquals(listOf(5, 3), SeriesMath.runs(points).map { it.size })
        assertTrue(SeriesMath.runs(emptyList()).isEmpty())
    }

    @Test fun `time ticks are round and few`() {
        assertEquals(listOf(0, 10, 20, 30, 40).map { it * 60 }, SeriesMath.timeTicks(41 * 60))
        assertTrue((1..30_000 step 97).all { SeriesMath.timeTicks(it).size in 1..5 })
        assertEquals(listOf("0", "10 min", "1 h", "1h 30"), listOf(0, 600, 3600, 5400).map { SeriesMath.timeLabel(it) })
        assertEquals("12:34", SeriesMath.clock(754))
        assertEquals("1:02:03", SeriesMath.clock(3723))
    }

    @Test fun `thinning averages each stretch and keeps few points as they are`() {
        val points = List(600) { SeriesPoint(it * 4, if (it % 2 == 0) 100.0 else 110.0) }
        val thin = SeriesMath.thin(points, 16)
        assertEquals(150, thin.size)
        assertTrue(thin.all { it.value == 105.0 })
        assertTrue(thin.zipWithNext().all { (a, b) -> a.sec < b.sec })
        assertEquals(points.take(2), SeriesMath.thin(points.take(2), 16))
        assertEquals(points, SeriesMath.thin(points, 1))
    }

    @Test fun `pace ticks fall on round paces`() = assertEquals(listOf(330.0, 360.0, 390.0), SeriesMath.paceTicks(310.0, 405.0))

    @Test fun `range keeps a least height and trims outliers`() {
        val (lo, hi) = SeriesMath.range(List(10) { SeriesPoint(it, 120.0) }, 30.0, trim = false)
        assertEquals(36.0, hi - lo, 1e-6)
        val points = List(100) { SeriesPoint(it, 300.0 + it) } + SeriesPoint(100, 2000.0)
        assertTrue(SeriesMath.range(points, 10.0, trim = true).second < 500)
    }

    @Test fun `routes keep their shape`() {
        // At 60 degrees north a degree of longitude is half as long as one of latitude.
        val square = listOf(listOf(60.0, 10.0), listOf(60.01, 10.0), listOf(60.01, 10.02), listOf(60.0, 10.02))
        val p = SeriesMath.project(square, 300f, 100f)
        val wide = p.maxOf { it.first } - p.minOf { it.first }
        val tall = p.maxOf { it.second } - p.minOf { it.second }
        assertEquals(tall, wide, .1f)
        assertEquals(100f, tall, .1f)
        assertTrue("north is up", p[1].second < p[0].second)
        assertTrue("east is right", p[2].first > p[1].first)
        assertEquals(150f to 50f, SeriesMath.project(listOf(listOf(1.0, 1.0)), 300f, 100f).single())
    }
}
