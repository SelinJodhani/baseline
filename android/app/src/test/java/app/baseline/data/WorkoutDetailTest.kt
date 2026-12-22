package app.baseline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import kotlin.math.abs

class WorkoutDetailTest {
    @get:Rule val folder = TemporaryFolder()

    private fun detail(id: String) = WorkoutDetail(id = id, start = 1000, end = 2000, heartRate = listOf(listOf(0.0, 100.0)), route = listOf(listOf(.001, .002)))

    @Test fun `reads the bridge's document`() {
        val json = """{"schema":"baseline.workout.v1","id":"7","start":1000,"end":4600,"heartRate":[[0,98],[5,101.5]],"pace":[],
            "splits":[{"km":1,"seconds":346,"distanceM":1000,"avgHr":148}],"zones":[{"upperBpm":113,"seconds":60}],"later":true}"""
        val d = Summary.json.decodeFromString(WorkoutDetail.serializer(), json)
        assertEquals(3600, d.spanSec)
        assertEquals(101.5, d.heartRate[1][1], 0.0)
        assertFalse(d.splits.single().partial)
        assertTrue(d.route.isEmpty())
    }

    @Test fun `cache survives a restart and keeps the newest`() {
        val dir = File(folder.root, "workouts")
        val cache = WorkoutCache(dir, keep = 2)
        listOf("a", "b", "c").forEach { cache.put(detail(it), cache.generation()); Thread.sleep(20) }
        assertEquals(2, dir.listFiles()!!.size)
        val restarted = WorkoutCache(dir, keep = 2)
        assertNull(restarted.get("a"))
        assertEquals(detail("c"), restarted.get("c"))
        assertTrue("ids stay out of file names", dir.listFiles()!!.none { it.name.startsWith("c.") })
    }

    @Test fun `clearing removes everything and a late download stays out`() {
        val dir = File(folder.root, "workouts")
        val cache = WorkoutCache(dir)
        val before = cache.generation()
        cache.put(detail("a"), before)
        cache.clear()
        assertNull(cache.get("a"))
        assertFalse(dir.exists())
        cache.put(detail("a"), before)
        assertNull(cache.get("a"))
        assertFalse(dir.exists())
    }

    @Test fun `demo detail fits its workout`() {
        val workouts = DemoData.generate(LocalDate.of(2026, 12, 1)).workouts.takeLast(20)
        assertTrue(workouts.any { it.type == "running" } && workouts.any { it.type == "strength_training" })
        workouts.forEach { w ->
            val d = DemoData.workoutDetail(w)
            assertEquals("same every time", d, DemoData.workoutDetail(w))
            assertTrue(d.heartRate.size in 100..601)
            assertEquals(w.avgHr!!, d.heartRate.map { it[1] }.average(), 1.0)
            assertEquals(w.maxHr!!, d.heartRate.maxOf { it[1] }, 1.0)
            assertEquals(5, d.zones.size)
            if (w.distanceM == null) {
                assertTrue(d.route.isEmpty() && d.splits.isEmpty() && d.pace.isEmpty())
            } else {
                assertEquals(w.distanceM!!, d.splits.sumOf { it.distanceM }, w.distanceM!! * .02)
                assertTrue("open sea around 0,0", d.route.size > 50 && d.route.all { p -> p.all { abs(it) < .2 } })
                assertNotNull(d.splits.first().avgHr)
            }
        }
    }

    @Test fun `only a failed request offers another try`() {
        assertEquals(listOf(NoDetail.Offline, NoDetail.Failed), NoDetail.entries.filter { it.canRetry })
    }
}
