package app.baseline.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

/**
 * The `baseline.v1` document served by Baseline Bridge (`GET /api/v1/summary`). Every field is optional:
 * a missing reading is null, never zero — the bridge copies ZeppBridge's "no fabricated values" rule.
 * Times are Unix epoch seconds.
 */
@Serializable
data class Summary(
    val schema: String = "baseline.v1",
    val bridgeVersion: String? = null,
    val generatedAt: Long = 0,
    val timezone: String? = null,
    val utcOffsetMinutes: Int? = null,
    val freshness: Freshness = Freshness(),
    val profile: Profile = Profile(),
    val days: List<Day> = emptyList(),
    val sleeps: List<Sleep> = emptyList(),
    val hourly: Hourly = Hourly(),
    val workouts: List<Workout> = emptyList(),
    val weights: List<Weight> = emptyList(),
    val capabilities: Capabilities = Capabilities(),
) {
    companion object {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
    }
}

@Serializable
data class Capabilities(
    val sync: Boolean = false,
    /** Bridge 0.6+: `/api/v1/samples` serves raw readings (used to write Health Connect). */
    val samples: Boolean = false,
    /** Bridge 0.7+: days carry Zepp's nightly skin-temperature deviation (`skinTempDelta`). */
    val skinTemp: Boolean = false,
    /** Bridge 0.8+: `/api/v1/workout` serves one workout with its series ([WorkoutDetail]). */
    val workout: Boolean = false,
)

@Serializable
data class Freshness(val lastReadingAt: Long? = null, val libraryModifiedAt: Long? = null)

@Serializable
data class Profile(val maxHr: Double? = null)

@Serializable
data class Day(
    val date: String,
    val steps: Double? = null,
    val stepGoal: Double? = null,
    val distanceM: Double? = null,
    val calories: Double? = null,
    val activeCalories: Double? = null,
    val calorieGoal: Double? = null,
    val activeMinutes: Double? = null,
    val activeMinutesGoal: Double? = null,
    val restingHr: Double? = null,
    val deviceRestingHr: Double? = null,
    val maxHr: Double? = null,
    val sleepHrv: Double? = null,
    val sleepRhr: Double? = null,
    val respRate: Double? = null,
    val spo2NightScore: Double? = null,
    val spo2Odi: Double? = null,
    val spo2Minutes: Double? = null,
    val stress: Double? = null,
    val stressMin: Double? = null,
    val stressMax: Double? = null,
    val stressRelaxedPct: Double? = null,
    val stressNormalPct: Double? = null,
    val stressMediumPct: Double? = null,
    val stressHighPct: Double? = null,
    val pai: Double? = null,
    val paiWeek: Double? = null,
    val lowZoneMin: Double? = null,
    val moderateZoneMin: Double? = null,
    val vigorousZoneMin: Double? = null,
    val zeppReadiness: Double? = null,
    val zeppHrvScore: Double? = null,
    val zeppRhrScore: Double? = null,
    val zeppSkinTempScore: Double? = null,
    val physicalCharge: Double? = null,
    val mentalCharge: Double? = null,
    val charge: Double? = null,
    val trainingLoad: Double? = null,
    val vo2max: Double? = null,
    /** Bridge 0.4+: the day's lowest 5-minute heart rate (the Coachable Health Age's resting-HR input). */
    val minHr: Double? = null,
    /** Bridge 0.4+: Fitbit-style Active Zone Minutes from minute heart rate (fat burn ×1, cardio and peak ×2). */
    val azm: Double? = null,
    /** Bridge 0.7+: the night's skin temperature against the wearer's baseline, °C (filed under the wake-up day). */
    val skinTempDelta: Double? = null,
) {
    val localDate: LocalDate get() = LocalDate.parse(date)
}

@Serializable
data class Sleep(
    val start: Long,
    val end: Long,
    val durationMin: Int? = null,
    val deepMin: Int? = null,
    val lightMin: Int? = null,
    val remMin: Int? = null,
    val awakeMin: Int? = null,
    val wakeCount: Int? = null,
    val score: Int? = null,
    /** [startEpoch, endEpoch, stage] where stage is deep | light | rem | awake (mixed JSON types). */
    val stages: List<List<JsonPrimitive>>? = null,
    /**
     * Lowest heart rate of this sleep and when it happened (bridge 0.3.0+, recent nights only): the minimum of
     * a 5-minute rolling mean of the per-minute readings. Null when the bridge didn't send it.
     */
    val hrNadir: HrNadir? = null,
) {
    /** Stages as (start, end, name), skipping malformed rows. */
    val stageSpans: List<Triple<Long, Long, String>>
        get() = stages.orEmpty().mapNotNull { r ->
            val a = r.getOrNull(0)?.content?.toDoubleOrNull()?.toLong()
            val b = r.getOrNull(1)?.content?.toDoubleOrNull()?.toLong()
            val k = r.getOrNull(2)?.content
            if (a != null && b != null && k != null && b > a) Triple(a, b, k) else null
        }

    /** Minutes actually asleep (time in bed minus awake), falling back to stage sums. */
    val asleepMin: Int
        get() = durationMin ?: listOfNotNull(deepMin, lightMin, remMin).sum()
}

/** A night's lowest heart rate: [bpm] at epoch second [at]. */
@Serializable
data class HrNadir(val bpm: Double, val at: Long)

/** Hourly aggregates: [epochHourStart, min, avg, max]. */
@Serializable
data class Hourly(
    val heartRate: List<List<Double>> = emptyList(),
    val stress: List<List<Double>> = emptyList(),
    val spo2: List<List<Double>> = emptyList(),
)

@Serializable
data class Workout(
    val id: String,
    val type: String = "workout",
    val start: Long,
    val end: Long? = null,
    val distanceM: Double? = null,
    val calories: Double? = null,
    val avgHr: Double? = null,
    val maxHr: Double? = null,
    val trainingLoad: Double? = null,
    val aerobicTe: Double? = null,
    val anaerobicTe: Double? = null,
    val vo2max: Double? = null,
    val steps: Double? = null,
    val elevationGainM: Double? = null,
    val zoneSeconds: List<Int>? = null,
    /** Bridge 0.8+: time without pauses. */
    val movingSec: Int? = null,
) {
    val durationMin: Double? get() = end?.let { (it - start) / 60.0 }
}

@Serializable
data class Weight(val t: Long, val kg: Double)
