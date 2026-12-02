package app.baseline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.ZoneId
import java.util.zip.ZipInputStream

class ExportTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val s = Summary(
        timezone = zone.id,
        days = listOf(Day(date = "2026-12-02", steps = 9000.0, sleepHrv = 61.5), Day(date = "2026-12-01", restingHr = 54.0)),
        sleeps = listOf(Sleep(start = 1_764_525_600, end = 1_764_554_400, durationMin = 480)),
    )

    @Test fun daysAreSortedWithEmptyCellsForMissingReadings() {
        val lines = Export.daysCsv(s).trim().lines()
        val header = lines[0].split(",")
        assertEquals("date", header[0])
        assertEquals(3, lines.size)
        val first = lines[1].split(",")
        assertEquals("2026-12-01", first[0])
        assertEquals("54.0", first[header.indexOf("restingHr")])
        assertEquals("", first[header.indexOf("steps")])
    }

    @Test fun sleepsGetLocalTimesAndNoStageBlob() {
        val csv = Export.sleepsCsv(s, zone)
        assertTrue(csv.lines()[0].contains("startLocal"))
        assertTrue(!csv.lines()[0].contains("stages"))
        assertTrue(csv, csv.contains("2025-11-30T23:30"))
    }

    @Test fun commasAndQuotesAreEscaped() {
        assertEquals("\"a,b\"", Export.escape("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", Export.escape("say \"hi\""))
        assertEquals("plain", Export.escape("plain"))
    }

    @Test fun zipHoldsEveryFile() {
        val out = ByteArrayOutputStream()
        Export.zip(out, s, Journal().withTags(java.time.LocalDate.parse("2026-12-01"), listOf(Tags.LATE_MEAL)))
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { z -> while (true) { names += (z.nextEntry ?: break).name } }
        assertEquals(listOf("README.txt", "days.csv", "sleeps.csv", "workouts.csv", "journal.json", "summary.json"), names)
    }
}
