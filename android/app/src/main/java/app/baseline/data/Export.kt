package app.baseline.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * "Export your data": everything Baseline holds about you in one zip. CSVs open in any spreadsheet; the JSON files
 * are complete. Pure apart from the stream it writes to, so the CSV shape is unit-tested.
 */
object Export {
    private val flat = Json { encodeDefaults = true; explicitNulls = true }
    private val pretty = Json { prettyPrint = true; encodeDefaults = true; explicitNulls = false }

    /** One row per item; columns follow the class's field order; nested values are written as JSON text. */
    fun <T> csv(items: List<T>, serializer: KSerializer<T>, drop: Set<String> = emptySet(), extra: (T) -> Map<String, String> = { emptyMap() }): String {
        if (items.isEmpty()) return ""
        val rows = items.map { item ->
            val obj = flat.encodeToJsonElement(serializer, item).jsonObject
            obj.filterKeys { it !in drop }.mapValues { (_, v) -> cell(v) } + extra(item)
        }
        val header = LinkedHashSet<String>().apply { rows.forEach { addAll(it.keys) } }.toList()
        return buildString {
            appendLine(header.joinToString(",") { escape(it) })
            rows.forEach { r -> appendLine(header.joinToString(",") { escape(r[it].orEmpty()) }) }
        }
    }

    private fun cell(v: kotlinx.serialization.json.JsonElement): String = when (v) {
        is JsonNull -> ""
        is JsonPrimitive -> v.content
        else -> v.toString()
    }

    internal fun escape(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    private fun local(epochSec: Long, zone: ZoneId) = Instant.ofEpochSecond(epochSec).atZone(zone).toLocalDateTime().toString()

    fun daysCsv(s: Summary): String = csv(s.days.sortedBy { it.date }, Day.serializer())

    fun sleepsCsv(s: Summary, zone: ZoneId): String = csv(s.sleeps.sortedBy { it.start }, Sleep.serializer(), drop = setOf("stages")) {
        mapOf("startLocal" to local(it.start, zone), "endLocal" to local(it.end, zone))
    }

    fun workoutsCsv(s: Summary, zone: ZoneId): String = csv(s.workouts.sortedBy { it.start }, Workout.serializer()) {
        mapOf("startLocal" to local(it.start, zone))
    }

    /** Writes the zip: days.csv, sleeps.csv, workouts.csv, journal.json, summary.json and a short README. */
    fun zip(out: OutputStream, s: Summary, journal: Journal) {
        val zone = runCatching { ZoneId.of(s.timezone ?: "") }.getOrElse { ZoneId.systemDefault() }
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) {
                z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry()
            }
            put("README.txt", README)
            put("days.csv", daysCsv(s))
            put("sleeps.csv", sleepsCsv(s, zone))
            put("workouts.csv", workoutsCsv(s, zone))
            put("journal.json", pretty.encodeToString(Journal.serializer(), journal))
            put("summary.json", pretty.encodeToString(Summary.serializer(), s))
        }
    }

    private val README = """
        Baseline export

        days.csv      one row per day: steps, resting heart rate, HRV, breathing rate, scores and more
        sleeps.csv    one row per sleep, with start and end in your local time
        workouts.csv  one row per workout
        journal.json  what you told Baseline: modes, tags and your answers to "Did you?"
        summary.json  everything above in one file, exactly as Baseline reads it

        Empty cells mean there was no reading that day. Nothing is filled in or estimated.
    """.trimIndent() + "\n"
}
