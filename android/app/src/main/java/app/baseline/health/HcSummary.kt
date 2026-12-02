package app.baseline.health

import app.baseline.data.Capabilities
import app.baseline.data.Day
import app.baseline.data.Freshness
import app.baseline.data.Hourly
import app.baseline.data.Sleep
import app.baseline.data.Summary
import app.baseline.data.Weight
import app.baseline.data.Workout
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Health Connect mode: turns plain record lists into the same [Summary] the bridge sends, so every screen works
 * unchanged. Records Baseline wrote itself are dropped (it must never read its own copies back). Pure, so the
 * mapping is unit-tested without Health Connect. Fields only Zepp's cloud has (stress, Zepp scores, PAI, training
 * load, VO₂max) stay empty.
 */
object HcSummary {
    data class Sample(val t: Long, val v: Double, val origin: String)
    data class Interval(val start: Long, val end: Long, val v: Double, val origin: String)
    data class SleepRec(val start: Long, val end: Long, val origin: String, val stages: List<Triple<Long, Long, String>>)
    data class WorkoutRec(val start: Long, val end: Long, val type: String, val origin: String, val distanceM: Double? = null, val calories: Double? = null)

    data class Input(
        val heartRate: List<Sample> = emptyList(),
        val hrv: List<Sample> = emptyList(),
        val restingHr: List<Sample> = emptyList(),
        val respRate: List<Sample> = emptyList(),
        val steps: List<Interval> = emptyList(),
        val distance: List<Interval> = emptyList(),
        val activeCalories: List<Interval> = emptyList(),
        val sleeps: List<SleepRec> = emptyList(),
        val workouts: List<WorkoutRec> = emptyList(),
        val weights: List<Sample> = emptyList(),
    )

    fun build(raw: Input, zone: ZoneId, self: String, now: Long): Summary {
        // Never read back what Baseline itself wrote.
        val i = Input(
            raw.heartRate.filter { it.origin != self }, raw.hrv.filter { it.origin != self }, raw.restingHr.filter { it.origin != self },
            raw.respRate.filter { it.origin != self }, raw.steps.filter { it.origin != self }, raw.distance.filter { it.origin != self },
            raw.activeCalories.filter { it.origin != self }, raw.sleeps.filter { it.origin != self }, raw.workouts.filter { it.origin != self },
            raw.weights.filter { it.origin != self },
        )
        fun date(t: Long): LocalDate = Instant.ofEpochSecond(t).atZone(zone).toLocalDate()

        // One main sleep per wake date: the longest session (several apps may record the same night).
        val sleeps = i.sleeps.groupBy { date(it.end) }.mapValues { (_, s) -> s.maxBy { it.end - it.start } }.values.sortedBy { it.start }.map(::toSleep)
        val sleepByDate = sleeps.associateBy { date(it.end) }

        // Interval totals per day; when several apps count the same thing, keep the app with the biggest total
        // for that day instead of adding them up (a phone and a watch both counting steps).
        fun daily(xs: List<Interval>): Map<LocalDate, Double> = xs.groupBy { date(it.start) }.mapValues { (_, day) ->
            day.groupBy { it.origin }.values.maxOf { it.sumOf { r -> r.v } }
        }
        val steps = daily(i.steps)
        val distance = daily(i.distance)
        val active = daily(i.activeCalories)

        fun inSleep(xs: List<Sample>, s: Sleep): List<Double> = xs.filter { it.t >= s.start && it.t <= s.end }.map { it.v }

        val dates = (steps.keys + distance.keys + sleepByDate.keys + i.restingHr.map { date(it.t) } + i.hrv.map { date(it.t) } + i.heartRate.map { date(it.t) })
            .toSortedSet()
        val days = dates.map { d ->
            val night = sleepByDate[d]
            val hrvNight = night?.let { inSleep(i.hrv, it) }.orEmpty()
            val hrNight = night?.let { inSleep(i.heartRate, it) }.orEmpty().sorted()
            val respNight = night?.let { inSleep(i.respRate, it) }.orEmpty()
            val dayHr = i.heartRate.filter { date(it.t) == d }.map { it.v }
            Day(
                date = d.toString(),
                steps = steps[d],
                distanceM = distance[d],
                activeCalories = active[d],
                // Resting HR: the watch's own value for that day, else the 10th percentile of the night's heart rate.
                restingHr = i.restingHr.filter { date(it.t) == d }.maxByOrNull { it.t }?.v,
                sleepRhr = hrNight.takeIf { it.size >= 10 }?.let { it[(it.size * 0.1).toInt()] },
                sleepHrv = hrvNight.takeIf { it.isNotEmpty() }?.average(),
                respRate = respNight.takeIf { it.isNotEmpty() }?.average() ?: i.respRate.filter { date(it.t) == d }.map { it.v }.takeIf { it.isNotEmpty() }?.average(),
                maxHr = dayHr.maxOrNull(),
                minHr = dayHr.minOrNull(),
            )
        }

        val hourly = i.heartRate.groupBy { it.t - Math.floorMod(it.t, 3600L) }.toSortedMap().map { (h, xs) ->
            val v = xs.map { it.v }
            listOf(h.toDouble(), v.min(), v.average(), v.max())
        }

        val workouts = i.workouts.sortedBy { it.start }.map { w ->
            val hr = i.heartRate.filter { it.t >= w.start && it.t <= w.end }.map { it.v }
            Workout(
                id = "hc-${w.start}", type = w.type, start = w.start, end = w.end, distanceM = w.distanceM, calories = w.calories,
                avgHr = hr.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.toDouble(), maxHr = hr.maxOrNull(),
            )
        }

        val last = listOfNotNull(
            i.heartRate.maxOfOrNull { it.t }, i.hrv.maxOfOrNull { it.t }, i.steps.maxOfOrNull { it.end }, i.sleeps.maxOfOrNull { it.end },
        ).maxOrNull()
        return Summary(
            schema = "baseline.v1",
            bridgeVersion = null,
            generatedAt = now,
            timezone = zone.id,
            freshness = Freshness(lastReadingAt = last, libraryModifiedAt = now),
            days = days,
            sleeps = sleeps,
            hourly = Hourly(heartRate = hourly),
            workouts = workouts,
            weights = i.weights.sortedBy { it.t }.map { Weight(it.t, it.v) },
            capabilities = Capabilities(sync = false, samples = false),
        )
    }

    private fun toSleep(s: SleepRec): Sleep {
        fun mins(kind: String) = s.stages.filter { it.third == kind }.sumOf { it.second - it.first } / 60
        val staged = s.stages.any { it.third in setOf("deep", "light", "rem") }
        val awake = mins("awake").toInt()
        val total = ((s.end - s.start) / 60).toInt()
        return Sleep(
            start = s.start, end = s.end,
            durationMin = (if (staged) (mins("deep") + mins("light") + mins("rem")).toInt() else total - awake).coerceAtLeast(0),
            deepMin = if (staged) mins("deep").toInt() else null,
            lightMin = if (staged) mins("light").toInt() else null,
            remMin = if (staged) mins("rem").toInt() else null,
            awakeMin = awake,
            wakeCount = s.stages.count { it.third == "awake" },
            stages = s.stages.filter { it.third in setOf("deep", "light", "rem", "awake") }
                .map { (a, b, k) -> listOf(JsonPrimitive(a), JsonPrimitive(b), JsonPrimitive(k)) }.takeIf { it.isNotEmpty() },
        )
    }
}
