package app.baseline.labs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class BodyStoryTest {
    private fun scan(date: String, weight: Double? = null, muscle: Double? = null, fat: Double? = null, fatKg: Double? = null) =
        InBodyScan(id = date, date = date, weightKg = weight, skeletalMuscleKg = muscle, percentBodyFat = fat, bodyFatKg = fatKg)

    private fun lead(vararg scans: InBodyScan) = BodyStory.lead(BodyStory.composition(scans.toList()))
    private fun day(date: String, pattern: String = "d MMMM") = LocalDate.parse(date).format(DateTimeFormatter.ofPattern(pattern))

    @Test fun `no scan says nothing`() {
        assertNull(BodyStory.composition(emptyList()))
        assertNull(lead())
        assertNull(lead(scan("not a date", weight = 70.0)))
    }

    @Test fun `one scan has no comparison`() {
        val c = BodyStory.composition(listOf(scan("2026-11-20", 76.8, 34.2, 20.4)))!!
        assertNull(c.base)
        assertNull(c.muscleDelta)
        assertEquals("One scan so far, from ${day("2026-11-20", "d MMMM yyyy")}.", BodyStory.lead(c))
    }

    @Test fun `compares with the newest scan that is far enough back`() {
        val c = BodyStory.composition(listOf(scan("2026-11-20"), scan("2026-04-02"), scan("2026-08-14"), scan("2026-11-01")))!!
        assertEquals("2026-08-14", c.base!!.date)
        assertEquals("2026-11-20", c.latest.date)
        assertEquals("2026-11-10", BodyStory.composition(listOf(scan("2026-11-10"), scan("2026-11-20")))!!.base!!.date)
    }

    @Test fun `less fat and more muscle`() {
        assertEquals("Less fat and more muscle since ${day("2026-08-14")}.", lead(scan("2026-08-14", 78.1, 33.6, 22.4), scan("2026-11-20", 76.8, 34.2, 20.4)))
        assertEquals("More muscle and more fat since ${day("2026-08-14")}.", lead(scan("2026-08-14", 78.1, 33.6, 20.0), scan("2026-11-20", 80.0, 34.2, 22.0)))
    }

    @Test fun `the year shows when it differs`() {
        assertEquals("Less fat since ${day("2025-11-14", "d MMMM yyyy")}.", lead(scan("2025-11-14", fat = 24.0), scan("2026-02-20", fat = 21.0)))
    }

    @Test fun `small changes stay neutral`() {
        assertEquals("Muscle and fat are about the same as on ${day("2026-08-14")}.", lead(scan("2026-08-14", 78.1, 34.0, 20.6), scan("2026-11-20", 77.9, 34.2, 20.4)))
    }

    @Test fun `missing values are not guessed`() {
        assertEquals("Weight is down 1.3 kg since ${day("2026-08-14")}.", lead(scan("2026-08-14", 78.1), scan("2026-11-20", 76.8)))
        assertNull(lead(scan("2026-08-14", weight = 78.1), scan("2026-11-20", fat = 20.0)))
        assertEquals("Muscle is about the same as on ${day("2026-08-14")}.", lead(scan("2026-08-14", muscle = 34.0, fat = 20.0), scan("2026-11-20", muscle = 34.1)))
    }

    @Test fun `signed changes`() {
        assertEquals("+0.6 kg", BodyStory.signed(0.6, "kg"))
        assertEquals("−2.0 pts", BodyStory.signed(-2.0, "%"))
        assertEquals("no change", BodyStory.signed(0.04, "kg"))
    }

    private fun marker(name: String, value: Double, low: Double? = 10.0, high: Double? = 20.0) = LabMarker(key = name, name = name, value = value, unit = "", refLow = low, refHigh = high)
    private fun labs(vararg m: LabMarker) = BodyStory.labs(LabsData(reports = listOf(LabReport("r", "2026-10-01", markers = m.toList()))))

    @Test fun `no report says nothing`() {
        assertNull(BodyStory.labs(LabsData()))
        assertNull(labs())
    }

    @Test fun `names what is outside the range`() {
        val l = labs(marker("Vitamin D", 5.0), marker("LDL", 30.0), marker("Iron", 15.0))!!
        assertEquals("1 of 3 labs in range", l.title)
        assertEquals("Vitamin D is low and LDL is high", l.sentence)
        assertEquals(listOf(BodyStory.Dot.Out, BodyStory.Dot.Out, BodyStory.Dot.InRange), l.dots)
    }

    @Test fun `at most two names`() {
        assertEquals("A is low, B is high and 2 more", labs(marker("A", 5.0), marker("B", 30.0), marker("C", 30.0), marker("D", 5.0))!!.sentence)
    }

    @Test fun `results without a range are counted apart`() {
        val l = labs(marker("Iron", 15.0), marker("Other", 15.0, null, null))!!
        assertEquals("1 of 1 labs in range", l.title)
        assertEquals("Every result with a range is inside it. 1 has no range.", l.sentence)
        val none = labs(marker("Other", 15.0, null, null))!!
        assertEquals("1 lab result", none.title)
        assertEquals("Your lab gave no range for these.", none.sentence)
    }

    @Test fun `a report in a few words`() {
        val fine = marker("Iron", 15.0)
        val noRange = marker("Other", 15.0, null, null)
        assertEquals("all in range", BodyStory.rangeWords(listOf(fine, fine)))
        assertEquals("1 in range", BodyStory.rangeWords(listOf(fine, noRange)))
        assertEquals("1 outside range", BodyStory.rangeWords(listOf(fine, marker("LDL", 30.0), noRange)))
        assertEquals("no lab ranges", BodyStory.rangeWords(listOf(noRange)))
        assertEquals("no lab ranges", BodyStory.rangeWords(emptyList()))
    }

    @Test fun `only the newest value of a marker counts`() {
        val data = LabsData(
            reports = listOf(
                LabReport("old", "2026-01-01", markers = listOf(marker("LDL", 30.0))),
                LabReport("new", "2026-10-01", markers = listOf(marker("LDL", 15.0))),
            ),
        )
        assertEquals("1 of 1 labs in range", BodyStory.labs(data)!!.title)
    }
}
