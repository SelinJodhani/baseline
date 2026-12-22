package app.baseline.data

import kotlinx.serialization.Serializable
import java.io.File
import java.security.MessageDigest

/**
 * One workout with its series: the `baseline.workout.v1` document (`GET /api/v1/workout`, bridge 0.8+). What the watch
 * didn't record is empty. Times in the series are seconds from the start. Routes reveal where someone lives: this never
 * goes into logs, AI prompts, notifications, widgets or the data export.
 */
@Serializable
data class WorkoutDetail(
    val schema: String = SCHEMA,
    val id: String,
    val start: Long,
    val end: Long,
    /** [sec, bpm] */
    val heartRate: List<List<Double>> = emptyList(),
    /** [sec, seconds per km]; stops are left out. */
    val pace: List<List<Double>> = emptyList(),
    /** [sec, metres] */
    val altitude: List<List<Double>> = emptyList(),
    /** [lat, lon] */
    val route: List<List<Double>> = emptyList(),
    val splits: List<WorkoutSplit> = emptyList(),
    val laps: List<WorkoutLap> = emptyList(),
    /** [fromSec, toSec] */
    val pauses: List<List<Double>> = emptyList(),
    /** Easiest first. */
    val zones: List<ZoneTime> = emptyList(),
) {
    val spanSec: Int get() = (end - start).toInt().coerceAtLeast(1)

    companion object {
        const val SCHEMA = "baseline.workout.v1"
    }
}

/** One kilometre; [partial] for what's left at the end. [seconds] leaves pauses out. */
@Serializable
data class WorkoutSplit(val km: Int, val seconds: Int, val distanceM: Double = 1000.0, val avgHr: Double? = null, val partial: Boolean = false)

@Serializable
data class WorkoutLap(val seconds: Int, val avgHr: Double? = null, val maxHr: Double? = null)

/** Time spent in one heart rate zone, which ends at [upperBpm]. */
@Serializable
data class ZoneTime(val upperBpm: Int, val seconds: Int)

/** Why a workout page has no detail; [canRetry] only when asking again could help. */
enum class NoDetail(val message: String, val canRetry: Boolean) {
    HealthConnect("There's no heart rate graph when your data comes from Health Connect.", false),
    OldBridge("Update your bridge to 0.8 or later to see the heart rate graph.", false),
    Unknown("Your bridge has no heart rate graph for this workout.", false),
    Token("The bridge rejected the token, so there's no heart rate graph. Check the token in Settings.", false),
    Offline("Couldn't reach your bridge to load the heart rate graph.", true),
    Failed("The bridge couldn't load the heart rate graph.", true),
}

sealed interface WorkoutLoad {
    data object Loading : WorkoutLoad
    data class Ready(val detail: WorkoutDetail) : WorkoutLoad
    data class Missing(val why: NoDetail) : WorkoutLoad
}

/**
 * The last [keep] opened workouts, in memory and in [dir] (inside the app's private cache, which Android never backs
 * up). File names are hashes. A download that was under way during [clear] can't write its result afterwards.
 */
class WorkoutCache(private val dir: File, private val keep: Int = 20) {
    private val memory = LinkedHashMap<String, WorkoutDetail>(16, .75f, true)
    private var generation = 0

    @Synchronized fun generation(): Int = generation

    @Synchronized fun get(id: String): WorkoutDetail? {
        memory[id]?.let { return it }
        val file = file(id)
        val saved = runCatching {
            if (file.exists()) Summary.json.decodeFromString(WorkoutDetail.serializer(), file.readText()) else null
        }.getOrNull()?.takeIf { it.id == id } ?: return null
        file.setLastModified(System.currentTimeMillis())
        remember(saved)
        return saved
    }

    /** Keeps [detail] unless the cache was cleared since [generation] was read. */
    @Synchronized fun put(detail: WorkoutDetail, generation: Int) {
        if (generation != this.generation) return
        remember(detail)
        runCatching {
            dir.mkdirs()
            file(detail.id).writeText(Summary.json.encodeToString(WorkoutDetail.serializer(), detail))
            dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(keep).forEach { it.delete() }
        }
    }

    @Synchronized fun clear() {
        generation++
        memory.clear()
        dir.deleteRecursively()
    }

    private fun remember(detail: WorkoutDetail) {
        memory[detail.id] = detail
        while (memory.size > keep) memory.remove(memory.keys.first())
    }

    private fun file(id: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(id.toByteArray())
        return File(dir, hash.take(16).joinToString("") { "%02x".format(it.toInt() and 0xff) } + ".json")
    }
}
