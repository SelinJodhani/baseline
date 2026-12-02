package app.baseline.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.baseline.data.Summary
import app.baseline.health.HcSummary.Interval
import app.baseline.health.HcSummary.Sample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.reflect.KClass

/** Health Connect mode's reader: everything other apps wrote in the last [DAYS] days, turned into a [Summary]. */
class HcSource(private val context: Context) {
    private val client: HealthConnectClient by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun granted(): Set<String> = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())

    /** Whether enough is granted to make a useful summary: heart rate or sleep or steps. */
    suspend fun canRead(): Boolean = HealthConnectSync.available(context) && granted().let { g ->
        listOf(HeartRateRecord::class, SleepSessionRecord::class, StepsRecord::class).any { HealthPermission.getReadPermission(it) in g }
    }

    suspend fun read(): Summary = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val range = TimeRangeFilter.between(now.minus(Duration.ofDays(DAYS)), now)
        val g = granted()

        suspend fun <T : Record> all(type: KClass<T>): List<T> {
            if (HealthPermission.getReadPermission(type) !in g) return emptyList()
            val out = mutableListOf<T>()
            var token: String? = null
            do {
                val page = runCatching { client.readRecords(ReadRecordsRequest(type, range, pageSize = 5000, pageToken = token)) }.getOrNull() ?: break
                out += page.records
                token = page.pageToken
            } while (token != null)
            return out
        }

        val input = HcSummary.Input(
            heartRate = all(HeartRateRecord::class).flatMap { r -> r.samples.map { Sample(it.time.epochSecond, it.beatsPerMinute.toDouble(), r.metadata.dataOrigin.packageName) } },
            hrv = all(HeartRateVariabilityRmssdRecord::class).map { Sample(it.time.epochSecond, it.heartRateVariabilityMillis, it.metadata.dataOrigin.packageName) },
            restingHr = all(RestingHeartRateRecord::class).map { Sample(it.time.epochSecond, it.beatsPerMinute.toDouble(), it.metadata.dataOrigin.packageName) },
            respRate = all(RespiratoryRateRecord::class).map { Sample(it.time.epochSecond, it.rate, it.metadata.dataOrigin.packageName) },
            steps = all(StepsRecord::class).map { Interval(it.startTime.epochSecond, it.endTime.epochSecond, it.count.toDouble(), it.metadata.dataOrigin.packageName) },
            distance = all(DistanceRecord::class).map { Interval(it.startTime.epochSecond, it.endTime.epochSecond, it.distance.inMeters, it.metadata.dataOrigin.packageName) },
            activeCalories = all(ActiveCaloriesBurnedRecord::class).map { Interval(it.startTime.epochSecond, it.endTime.epochSecond, it.energy.inKilocalories, it.metadata.dataOrigin.packageName) },
            sleeps = all(SleepSessionRecord::class).map { s ->
                HcSummary.SleepRec(s.startTime.epochSecond, s.endTime.epochSecond, s.metadata.dataOrigin.packageName, s.stages.map { Triple(it.startTime.epochSecond, it.endTime.epochSecond, stage(it.stage)) })
            },
            workouts = all(ExerciseSessionRecord::class).map { HcSummary.WorkoutRec(it.startTime.epochSecond, it.endTime.epochSecond, exercise(it.exerciseType), it.metadata.dataOrigin.packageName) },
            weights = all(WeightRecord::class).map { Sample(it.time.epochSecond, it.weight.inKilograms, it.metadata.dataOrigin.packageName) },
        )
        HcSummary.build(input, ZoneId.systemDefault(), context.packageName, now.epochSecond)
    }

    companion object {
        const val DAYS = 90L
        private const val READ_HISTORY = "android.permission.health.READ_HEALTH_DATA_HISTORY"
        private const val READ_BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"

        /** What Health Connect mode asks for: read access to every type, plus older history and background reads. */
        val PERMISSIONS: Set<String> = HcInspector.READ + READ_HISTORY + READ_BACKGROUND

        private fun stage(type: Int): String = when (type) {
            SleepSessionRecord.STAGE_TYPE_LIGHT -> "light"
            SleepSessionRecord.STAGE_TYPE_DEEP -> "deep"
            SleepSessionRecord.STAGE_TYPE_REM -> "rem"
            SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> "awake"
            else -> "asleep"
        }

        private fun exercise(type: Int): String = when (type) {
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "running"
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "walking"
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING, ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "cycling"
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "strength_training"
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL, ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "swimming"
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "hiking"
            ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "yoga"
            else -> "workout"
        }
    }
}
