package app.baseline.insight

import app.baseline.data.Workout
import app.baseline.data.WorkoutDetail
import app.baseline.data.WorkoutSplit
import kotlin.math.abs
import kotlin.math.roundToInt

/** What a workout page says and shows, worked out from the numbers alone. Pure, so every sentence is tested. */
object WorkoutStory {
    enum class Kind(val one: String, val many: String) { Run("run", "runs"), Walk("walk", "walks"), Ride("ride", "rides"), Other("session", "sessions") }

    /** A sentence and the part of it that matters most. */
    data class Sentence(val text: String, val strong: String)

    data class Stat(val label: String, val value: String, val unit: String = "")

    enum class Direction { Up, Down, Same }
    data class Comparison(val title: String, val text: String, val direction: Direction)

    data class Zone(val name: String, val seconds: Int)

    fun kind(type: String): Kind = when {
        "run" in type || "treadmill" in type -> Kind.Run
        "walk" in type || "hik" in type -> Kind.Walk
        "cycl" in type || "bik" in type -> Kind.Ride
        else -> Kind.Other
    }

    /** Whether to keep a place for a route while the detail loads. */
    fun expectsRoute(w: Workout): Boolean =
        kind(w.type) != Kind.Other && (w.distanceM ?: 0.0) > 0 && "treadmill" !in w.type && "indoor" !in w.type

    // ---- Numbers -------------------------------------------------------------------------------------------

    /** 346 seconds per km as "5:46". */
    fun pace(secPerKm: Double): String = secPerKm.roundToInt().let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" }

    fun kmh(secPerKm: Double): String = "%.1f".format(3600 / secPerKm)

    /** Time without pauses where the bridge knows it, else start to end. */
    private fun activeSec(w: Workout): Double? = w.movingSec?.toDouble()?.takeIf { it > 0 } ?: w.durationMin?.times(60)?.takeIf { it > 0 }

    /** Seconds per km over the whole workout; null for sports where that says nothing. */
    fun averagePace(w: Workout): Double? {
        val km = (w.distanceM ?: 0.0) / 1000
        val secs = activeSec(w) ?: return null
        return if (kind(w.type) == Kind.Other || km < 0.1) null else secs / km
    }

    /** At most six numbers, only those that exist. */
    fun stats(w: Workout): List<Stat> {
        val far = w.distanceM?.takeIf { it > 0 }
        val elapsed = w.durationMin
        val moving = w.movingSec?.let { it / 60.0 }?.takeIf { elapsed != null && it > 0 && elapsed - it >= 1 }
        val average = averagePace(w)
        return listOfNotNull(
            far?.let { Stat("Distance", "%.1f".format(it / 1000), "km") },
            // With pauses, the pace only adds up against the time spent moving.
            if (moving != null) time("Moving time", moving) else elapsed?.let { time("Time", it) },
            average?.let { if (kind(w.type) == Kind.Ride) Stat("Speed", kmh(it), "km/h") else Stat("Pace", pace(it), "/km") },
            w.avgHr?.let { Stat("Avg heart", "${it.roundToInt()}", "bpm") },
            w.maxHr?.takeIf { far == null }?.let { Stat("Highest", "${it.roundToInt()}", "bpm") },
            w.elevationGainM?.takeIf { far != null && it > 0 }?.let { Stat("Climb", "${it.roundToInt()}", "m") },
            w.calories?.takeIf { it > 0 }?.let { Stat("Energy", "${it.roundToInt()}", "kcal") },
            w.trainingLoad?.takeIf { it > 0 }?.let { Stat("Load", "${it.roundToInt()}") },
            w.aerobicTe?.takeIf { it > 0 }?.let { Stat("Effect", "%.1f".format(it), "of 5") },
        ).take(6)
    }

    private fun time(label: String, minutes: Double): Stat = minutes.roundToInt().let { m ->
        if (m < 60) Stat(label, "$m", "min") else Stat(label, "${m / 60}h ${(m % 60).toString().padStart(2, '0')}m")
    }

    // ---- Zones ---------------------------------------------------------------------------------------------

    /** Easiest first. Zepp sends the time below the first zone too, which makes six. */
    fun zoneNames(count: Int): List<String> = when (count) {
        5 -> listOf("Warm-up", "Easy", "Steady", "Hard", "Hardest")
        6 -> listOf("Very light", "Warm-up", "Easy", "Steady", "Hard", "Hardest")
        else -> List(count) { "Zone ${it + 1}" }
    }

    /** Time in each zone, easiest first; empty when the watch recorded none. */
    fun zones(w: Workout, detail: WorkoutDetail?): List<Zone> {
        val seconds = detail?.zones?.map { it.seconds }?.takeIf { it.isNotEmpty() } ?: w.zoneSeconds.orEmpty()
        if (seconds.none { it > 0 }) return emptyList()
        return zoneNames(seconds.size).zip(seconds) { name, s -> Zone(name, s.coerceAtLeast(0)) }
    }

    // ---- The sentence under the title ----------------------------------------------------------------------

    /** One sentence about how it went, or null when the numbers show nothing worth saying. */
    fun lead(w: Workout, detail: WorkoutDetail?): Sentence? =
        halves(kind(w.type), detail?.splits.orEmpty())
            ?: detail?.let { hardest(it) }
            ?: mostly(zones(w, detail))

    /** The second half of the distance against the first; needs four full kilometres. */
    private fun halves(kind: Kind, all: List<WorkoutSplit>): Sentence? {
        val splits = all.filter { it.distanceM > 0 }
        val full = splits.filter { !it.partial && it.seconds > 0 }
        if (full.size < 4 || kind == Kind.Other) return null
        val verb = when (kind) { Kind.Run -> "ran"; Kind.Walk -> "walked"; else -> "rode" }
        val total = splits.sumOf { it.distanceM }
        val time = splits.sumOf { it.seconds }.toDouble()
        var toHalf = 0.0
        var covered = 0.0
        for (s in splits) {
            val part = ((total / 2 - covered) / s.distanceM).coerceIn(0.0, 1.0)
            toHalf += s.seconds * part
            covered += s.distanceM
            if (covered >= total / 2) break
        }
        val gap = ((time - toHalf) - toHalf) / (total / 2000) // seconds per km, second half minus first
        val share = abs(gap) / (time / (total / 1000))
        val secs = abs(gap).roundToInt()
        if (secs >= 5 && share >= .02) {
            val way = if (gap < 0) "faster" else "slower"
            val strong = if (kind == Kind.Ride) "the second half $way" else "the second half $secs seconds per km $way"
            return Sentence("You $verb $strong than the first.", strong)
        }
        if (kind == Kind.Ride) return null
        val spread = full.maxOf { it.seconds } - full.minOf { it.seconds }
        if (spread > full.map { it.seconds }.average() * .05) return null
        return Sentence("You kept an even pace, with every full kilometre within ${spread.coerceAtLeast(1)} seconds of the others.", "even pace")
    }

    private const val STRETCH_MIN = 5

    /** The five minutes with the highest average heart rate, when they clearly stand out from the rest. */
    private fun hardest(d: WorkoutDetail): Sentence? {
        val points = SeriesMath.points(d.heartRate)
        if (d.spanSec < 20 * 60 || points.size < 20) return null
        val average = points.map { it.value }.average()
        val best = (0..d.spanSec / 60 - STRETCH_MIN).mapNotNull { from ->
            val part = points.filter { it.sec >= from * 60 && it.sec < (from + STRETCH_MIN) * 60 }
            // Mostly missing readings can't be called the hardest part.
            if (part.size < 3 || part.last().sec - part.first().sec < STRETCH_MIN * 60 * .8) null else from to part.map { it.value }.average()
        }.maxByOrNull { it.second } ?: return null
        if (best.second - average < 8) return null
        val strong = "from minute ${best.first} to ${best.first + STRETCH_MIN}"
        return Sentence("Your heart worked hardest $strong, averaging ${best.second.roundToInt()} bpm.", strong)
    }

    /** Where most of the time went, when one zone took more than half of it. */
    private fun mostly(zones: List<Zone>): Sentence? {
        if (zones.size !in 5..6) return null
        val total = zones.sumOf { it.seconds }
        val top = zones.maxBy { it.seconds }
        if (total < 5 * 60 || top.seconds < total * .5) return null
        val strong = "${top.name.lowercase()} zone"
        return Sentence("You spent ${(top.seconds / 60.0).roundToInt()} of ${(total / 60.0).roundToInt()} minutes in the $strong.", strong)
    }

    // ---- Against your own earlier ones ---------------------------------------------------------------------

    private const val DAYS = 90
    private const val FEWEST = 5
    private const val MOST = 10

    /** [w] against the person's own earlier workouts of the same type in the last 90 days; null with fewer than five. */
    fun compare(w: Workout, all: List<Workout>): Comparison? {
        val earlier = all.filter { it.id != w.id && it.type == w.type && it.start < w.start && it.start >= w.start - DAYS * 86_400L }
            .sortedByDescending { it.start }
        return samePace(w, earlier) ?: usual(w, earlier)
    }

    /** Pace and heart rate, against runs, walks or rides of about this distance. */
    private fun samePace(w: Workout, earlier: List<Workout>): Comparison? {
        val kind = kind(w.type)
        val pace = averagePace(w) ?: return null
        val heart = w.avgHr ?: return null
        val far = w.distanceM ?: return null
        val peers = earlier.filter {
            // Paces with and without pauses can't be compared.
            it.avgHr != null && averagePace(it) != null && (it.movingSec != null) == (w.movingSec != null) && abs(it.distanceM!! - far) <= far * .25
        }.take(MOST)
        if (peers.size < FEWEST) return null
        val usualPace = peers.map { averagePace(it)!! }.average()
        val beats = (heart - peers.map { it.avgHr!! }.average()).roundToInt()
        val gap = pace - usualPace
        val your = "your last ${peers.size} ${kind.many} of about this distance"
        if (abs(gap) <= usualPace * .03) return when {
            beats <= -3 -> Comparison("Same pace, lower heart rate", "Your heart rate was ${-beats} bpm lower than on $your.", Direction.Down)
            beats >= 3 -> Comparison("Same pace, higher heart rate", "Your heart rate was $beats bpm higher than on $your.", Direction.Up)
            else -> Comparison("A typical ${kind.one} for you", "About the same pace and heart rate as $your.", Direction.Same)
        }
        val way = if (gap < 0) "faster" else "slower"
        val by = if (kind == Kind.Ride) "${"%.1f".format(abs(3600 / pace - 3600 / usualPace))} km/h" else "${abs(gap).roundToInt()} seconds per km"
        val pulse = when { beats <= -3 -> "a ${-beats} bpm lower heart rate"; beats >= 3 -> "a $beats bpm higher heart rate"; else -> "about the same heart rate" }
        return Comparison("${way.replaceFirstChar { it.uppercase() }} than usual", "$by $way than $your, at $pulse.", if (gap < 0) Direction.Up else Direction.Down)
    }

    /** Length and average heart rate, for everything else. */
    private fun usual(w: Workout, earlier: List<Workout>): Comparison? {
        val minutes = w.durationMin?.takeIf { it > 0 } ?: return null
        val peers = earlier.filter { (it.durationMin ?: 0.0) > 0 && (w.avgHr == null || it.avgHr != null) }.take(MOST)
        if (peers.size < FEWEST) return null
        val usualMinutes = peers.map { it.durationMin!! }.average()
        val usualHeart = if (w.avgHr != null) peers.map { it.avgHr!! }.average() else null
        val beats = if (w.avgHr != null && usualHeart != null) (w.avgHr - usualHeart).roundToInt() else 0
        val (title, direction) = when {
            minutes > usualMinutes * 1.2 -> "Longer than usual" to Direction.Up
            minutes < usualMinutes * .8 -> "Shorter than usual" to Direction.Down
            beats > 5 -> "Higher heart rate than usual" to Direction.Up
            beats < -5 -> "Lower heart rate than usual" to Direction.Down
            else -> "A typical ${kind(w.type).one} for you" to Direction.Same
        }
        return Comparison(title, "Your last ${peers.size} averaged ${usualMinutes.roundToInt()} minutes${usualHeart?.let { " at ${it.roundToInt()} bpm" }.orEmpty()}.", direction)
    }
}

/** A reading [sec] seconds after the start. */
data class SeriesPoint(val sec: Int, val value: Double)

/** Geometry behind the workout charts, without anything from Android. */
object SeriesMath {
    fun points(rows: List<List<Double>>): List<SeriesPoint> = rows.filter { it.size >= 2 }.map { SeriesPoint(it[0].toInt(), it[1]) }

    /** Splits the readings wherever they stop for a while, so a gap is never drawn over. */
    fun runs(points: List<SeriesPoint>): List<List<SeriesPoint>> {
        if (points.size < 2) return if (points.isEmpty()) emptyList() else listOf(points)
        val steps = points.zipWithNext { a, b -> b.sec - a.sec }.sorted()
        val limit = maxOf(steps[steps.size / 2] * 3, 20)
        val out = mutableListOf(mutableListOf(points.first()))
        for (i in 1..points.lastIndex) {
            if (points[i].sec - points[i - 1].sec > limit) out.add(mutableListOf(points[i])) else out[out.lastIndex].add(points[i])
        }
        return out
    }

    /** Averages the readings of each [everySec] seconds. Apply it per run, so it never reaches across a gap. */
    fun thin(run: List<SeriesPoint>, everySec: Int): List<SeriesPoint> {
        if (everySec <= 1 || run.size < 3) return run
        val start = run.first().sec
        return run.groupBy { (it.sec - start) / everySec }.values
            .map { part -> SeriesPoint(part.map { it.sec }.average().toInt(), part.map { it.value }.average()) }
    }

    /** The values a chart shows. With [trim] a few extreme ones (slowing down for a crossing) don't squeeze the rest. */
    fun range(points: List<SeriesPoint>, least: Double, trim: Boolean): Pair<Double, Double> {
        val v = points.map { it.value }.sorted()
        val skip = if (trim) (v.size * .03).toInt() else 0
        var low = v[skip]
        var high = v[v.lastIndex - skip]
        if (high - low < least) { val mid = (high + low) / 2; low = mid - least / 2; high = mid + least / 2 }
        val pad = (high - low) * .1
        return low - pad to high + pad
    }

    /** Round times for the axis in seconds, starting at 0, at most [most] of them. */
    fun timeTicks(spanSec: Int, most: Int = 5): List<Int> {
        val step = listOf(1, 2, 5, 10, 15, 20, 30, 60, 120, 180, 240, 360, 720).map { it * 60 }.firstOrNull { spanSec / it < most } ?: spanSec
        return (0..spanSec step step.coerceAtLeast(1)).toList()
    }

    /** Round paces (seconds per km) between two others: whole and half minutes before anything finer. */
    fun paceTicks(lo: Double, hi: Double): List<Double> {
        val step = listOf(5, 10, 15, 30, 60, 120, 300, 600).firstOrNull { (hi - lo) / it <= 4 } ?: 1200
        return generateSequence(kotlin.math.ceil(lo / step) * step) { it + step }.takeWhile { it <= hi }.toList()
    }

    /** The middle of each zone, from the limits they end at. */
    fun zoneMiddles(upper: List<Int>): List<Double> = upper.mapIndexed { i, u -> if (i == 0) u - 10.0 else (upper[i - 1] + u) / 2.0 }

    fun timeLabel(sec: Int): String {
        val m = sec / 60
        return when { m == 0 -> "0"; m < 60 -> "$m min"; m % 60 == 0 -> "${m / 60} h"; else -> "${m / 60}h ${(m % 60).toString().padStart(2, '0')}" }
    }

    /** "12:34", or "1:02:34" past the hour. */
    fun clock(sec: Int): String {
        fun two(n: Int) = n.toString().padStart(2, '0')
        return if (sec < 3600) "${sec / 60}:${two(sec % 60)}" else "${sec / 3600}:${two(sec / 60 % 60)}:${two(sec % 60)}"
    }

    /**
     * [lat, lon] pairs as x, y inside [width] x [height], centred, north up, true to shape: a degree of longitude
     * shrinks with the cosine of the latitude.
     */
    fun project(route: List<List<Double>>, width: Float, height: Float): List<Pair<Float, Float>> {
        val points = route.filter { it.size >= 2 }
        if (points.isEmpty()) return emptyList()
        val south = points.minOf { it[0] }; val north = points.maxOf { it[0] }
        val squeeze = kotlin.math.cos(Math.toRadians((south + north) / 2))
        val west = points.minOf { it[1] }; val east = points.maxOf { it[1] }
        val wide = (east - west) * squeeze
        val tall = north - south
        val scale = minOf(if (wide > 0) width / wide else Double.MAX_VALUE, if (tall > 0) height / tall else Double.MAX_VALUE)
            .takeIf { it < Double.MAX_VALUE } ?: 0.0
        return points.map { (lat, lon) ->
            (width / 2 + ((lon - (west + east) / 2) * squeeze * scale)).toFloat() to (height / 2 - (lat - (south + north) / 2) * scale).toFloat()
        }
    }
}
