package app.baseline.data

import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthetic, deterministic data for demo mode and screenshots — a fictional person, never real readings.
 * ~7 months: a steady base, a training block, a short illness (HRV down, RHR + breathing rate up, skin-temperature
 * score down — a 2+-night "signals off" episode 12–16 days ago) and a clean recovery since. Stage timelines for the
 * last 50 nights (Sleep Regularity Index), later weekend sleep (social jet lag), some Sunday naps, and an overnight
 * HR low for the last 30 nights.
 */
object DemoData {
    private const val DAYS = 210

    /** SplitMix64 finaliser: nearby seeds give unrelated streams (plain Random(seed) doesn't mix them well). */
    private fun mix(x: Long): Long {
        var z = x + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    /** The demo person's drinks on [d] (a tag id), or null. Seeded by the date so data and journal agree every day. */
    fun drinks(d: LocalDate): String? {
        val r = Random(mix(d.toEpochDay() * 31 + 5))
        if (r.nextDouble() >= 0.22) return null
        return when (r.nextDouble()) { in 0.0..0.4 -> Tags.ALCOHOL_1; in 0.4..0.8 -> Tags.ALCOHOL_2; else -> Tags.ALCOHOL_3 }
    }

    /**
     * The demo person's journal: 100 days answered, with drinks (which really do dip HRV, above), late meals and
     * stressful days (which don't), and "Did you?" answers for the last three weeks. Yesterday is left open so
     * Today shows the review row.
     */
    fun journal(today: LocalDate = LocalDate.now()): Journal {
        var j = Journal()
        val focuses = listOf("Keep it moderate", "A good day to train", "Make today a recovery day", "Get some steps in", "Steady day")
        for (k in 2..100) {
            val d = today.minusDays(k.toLong())
            val r = Random(mix(d.toEpochDay() * 17 + 3))
            val tags = listOfNotNull(drinks(d), Tags.LATE_MEAL.takeIf { r.nextDouble() < 0.25 }, Tags.STRESS.takeIf { r.nextDouble() < 0.15 })
            j = j.withReviewed(d).withTags(d, tags)
            if (k <= 21) j = j.withFocus(d, focuses[(d.toEpochDay() % focuses.size).toInt()]).withFocusDone(d, r.nextDouble() < 0.7)
        }
        return j
    }

    fun generate(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Summary {
        val r = Random(7)
        val extra = Random(11)
        val days = mutableListOf<Day>()
        val sleeps = mutableListOf<Sleep>()
        val workouts = mutableListOf<Workout>()
        val weights = mutableListOf<Weight>()
        var vo2 = 43.5
        var weight = 78.6
        var paiWindow = ArrayDeque<Double>()
        val loadWindow = ArrayDeque<Double>() // Zepp's day-level training load is a rolling 7-day sum

        for (i in DAYS - 1 downTo 0) {
            val date = today.minusDays(i.toLong())
            val dow = date.dayOfWeek.value // 1 = Mon
            val weekend = dow >= 6
            // Illness 12–16 days ago, peaking at 14.
            val ill = when (i) { in 12..16 -> 1.0 - kotlin.math.abs(i - 14) * 0.28; else -> 0.0 }.coerceAtLeast(0.0)
            val fitness = (DAYS - i) / DAYS.toDouble() // slowly improving
            val trainingDay = !ill.isPositive() && (dow == 2 || dow == 4 || dow == 6 || (dow == 7 && r.nextDouble() < .5))

            // --- Sleep (ends on `date` morning)
            val bedMinutes = (if (weekend) 24 * 60 + 5 else 23 * 60 + 25) + r.gauss(0.0, 28.0) + ill * 20
            val asleepTarget = (if (weekend) 455.0 else 418.0) + r.gauss(0.0, 26.0) + ill * 40 - (if (dow == 4) 35 else 0)
            val bed = ZonedDateTime.of(date.minusDays(1), LocalTime.MIDNIGHT, zone).plusMinutes(bedMinutes.roundToInt().toLong())
            val sleep = buildSleep(r, bed.toEpochSecond(), asleepTarget.roundToInt(), ill, keepStages = i < 50)

            // --- Recovery signals
            val hrvLn = ln(58.0) + 0.10 * fitness + 0.06 * sin(i * 2 * PI / 7) - 0.38 * ill +
                (if (sleep.asleepMin < 400) -0.07 else 0.03) + r.gauss(0.0, 0.07)
            // A drink the evening before costs the demo person ~10% HRV and ~2 bpm (so Patterns has something real).
            val drank = i < 120 && ill == 0.0 && drinks(date.minusDays(1)) != null
            val hrv = exp(hrvLn - (if (drank) 0.11 else 0.0))
            val rhr = 57.0 - 2.2 * fitness + 6.5 * ill + (if (sleep.asleepMin < 400) 1.2 else 0.0) + r.gauss(0.0, 1.1) + (if (drank) 1.8 else 0.0)
            val resp = 15.2 + 2.1 * ill + r.gauss(0.0, 0.25)

            // Phase 3 extras use their own generator so the original series stay identical.
            // Overnight HR low (the bridge sends it for recent nights): usually early, later after Fri/Sat nights out or illness.
            val nadir = if (i < 30) {
                val late = dow == 6 || dow == 7 || ill > 0
                val frac = (if (late) 0.78 else 0.32) + extra.gauss(0.0, 0.08)
                HrNadir(bpm = (rhr - 5 + 4 * ill + extra.gauss(0.0, 1.0)).roundToInt().toDouble(),
                    at = sleep.start + ((sleep.end - sleep.start) * frac.coerceIn(0.05, 0.95)).toLong())
            } else null
            sleeps += sleep.copy(hrNadir = nadir)
            // An occasional Sunday-afternoon nap (no stage timeline, like many watch naps).
            if (dow == 7 && i < 60 && extra.nextDouble() < 0.5) {
                val napStart = ZonedDateTime.of(date, LocalTime.of(15, 10), zone).toEpochSecond()
                sleeps += Sleep(start = napStart, end = napStart + 25 * 60, durationMin = 22, lightMin = 22, awakeMin = 3)
            }
            val skinTemp = (82 + extra.gauss(0.0, 5.0) - 30 * ill).coerceIn(10.0, 100.0).roundToInt().toDouble()

            // --- Activity
            var steps = (if (weekend) 9800.0 else 7200.0) + r.gauss(0.0, 2300.0) - ill * 5200
            var moderate = max(0.0, r.gauss(14.0, 8.0) - ill * 12)
            var vigorous = 0.0
            var load = 0.0
            if (trainingDay) {
                val type = when (dow) { 2 -> "running"; 4 -> "strength_training"; 6 -> "running"; else -> "cycling" }
                val dur = when (type) { "strength_training" -> 52.0; "cycling" -> 75.0; else -> if (dow == 6) 62.0 else 38.0 } + r.gauss(0.0, 6.0)
                val startT = ZonedDateTime.of(date, LocalTime.of(if (weekend) 8 else 7, 10), zone).plusMinutes(r.nextInt(0, 40).toLong())
                val avgHr = when (type) { "strength_training" -> 118.0; "cycling" -> 136.0; else -> 148.0 } + r.gauss(0.0, 4.0)
                load = (dur * (avgHr - 60) / 60.0 * 1.25).coerceAtLeast(10.0)
                val dist = when (type) { "running" -> dur * 175 + r.gauss(0.0, 300.0); "cycling" -> dur * 410; else -> null }
                val zones = when (type) {
                    "strength_training" -> listOf(900, 1500, 600, 120, 0)
                    "cycling" -> listOf(600, 1700, 1800, 300, 60)
                    else -> if (dow == 6) listOf(240, 1900, 1400, 120, 0) else listOf(120, 300, 900, 840, 120)
                }.map { (it * dur / 60.0).roundToInt() } // shapes are per 60 min
                workouts += Workout(
                    id = "demo-${date}", type = type, start = startT.toEpochSecond(),
                    end = startT.plusMinutes(dur.roundToInt().toLong()).toEpochSecond(),
                    distanceM = dist?.let { it.roundToInt().toDouble() }, calories = (dur * (avgHr - 40) / 10).roundToInt().toDouble(),
                    avgHr = avgHr.roundToInt().toDouble(), maxHr = (avgHr + 22 + r.gauss(0.0, 4.0)).roundToInt().toDouble(),
                    trainingLoad = load.roundToInt().toDouble(), aerobicTe = (2.4 + load / 90).coerceAtMost(4.6).round1(),
                    anaerobicTe = if (dow == 2) 2.1 else 0.6, vo2max = if (type == "running") vo2.round1() else null,
                    steps = if (type == "running") dur * 165 else null, elevationGainM = if (type == "cycling") 240.0 else null,
                    zoneSeconds = zones,
                )
                steps += if (type == "running") dur * 165 else 1200.0
                if (type == "strength_training") moderate += dur * 0.55 else { moderate += dur * 0.6; vigorous += dur * 0.3 }
                vo2 += 0.035
            }
            steps = steps.coerceAtLeast(900.0)
            if (i == 0) { // today is still in progress
                val frac = (java.time.LocalTime.now(zone).toSecondOfDay() / 86400.0 * 1.25).coerceIn(0.05, 1.0)
                steps *= frac; moderate *= frac
            }
            val pai = (moderate * 0.09 + vigorous * 0.32).coerceAtMost(40.0)
            paiWindow.addLast(pai); if (paiWindow.size > 7) paiWindow.removeFirst()
            loadWindow.addLast(load); if (loadWindow.size > 7) loadWindow.removeFirst()
            val stress = (30 + 9 * (if (weekend) -1 else 1) + 18 * ill + r.gauss(0.0, 6.0)).coerceIn(8.0, 80.0)
            val relaxed = (62 - stress * 0.7 + r.gauss(0.0, 4.0)).coerceIn(5.0, 90.0)
            val zr = (78 + (hrvLn - ln(60.0)) * 70 - (rhr - 56) * 2.2 + (sleep.asleepMin - 420) / 9.0).coerceIn(20.0, 99.0)
            if (i % 3 == 0 || i < 4) {
                weight += -0.018 + r.gauss(0.0, 0.03)
                weights += Weight(ZonedDateTime.of(date, LocalTime.of(7, 5), zone).toEpochSecond(), (weight + r.gauss(0.0, 0.35)).round2())
            }

            days += Day(
                date = date.toString(),
                steps = steps.roundToInt().toDouble(), stepGoal = 8000.0,
                distanceM = (steps * 0.74).roundToInt().toDouble(),
                calories = (steps * 0.042 + load * 3).roundToInt().toDouble(), activeCalories = (steps * 0.04 + load * 3).roundToInt().toDouble(),
                activeMinutes = (moderate + vigorous).roundToInt().toDouble(), activeMinutesGoal = 30.0,
                restingHr = rhr.roundToInt().toDouble(), sleepHrv = hrv.roundToInt().toDouble(), sleepRhr = (rhr + 1).roundToInt().toDouble(),
                maxHr = 190.0, respRate = resp.round1(),
                spo2NightScore = (97 - ill * 6 + r.gauss(0.0, 1.5)).coerceIn(80.0, 100.0).roundToInt().toDouble(),
                spo2Odi = (0.6 + ill * 2 + r.nextDouble() * 0.8).round1(),
                stress = stress.roundToInt().toDouble(), stressMin = 4.0, stressMax = (stress + 30).coerceAtMost(98.0).roundToInt().toDouble(),
                stressRelaxedPct = relaxed.roundToInt().toDouble(), stressNormalPct = (100 - relaxed - 12).coerceAtLeast(0.0).roundToInt().toDouble(),
                stressMediumPct = 9.0, stressHighPct = 3.0,
                pai = pai.round1(), paiWeek = paiWindow.sum().round1() + 38,
                lowZoneMin = (moderate * 1.8).roundToInt().toDouble(), moderateZoneMin = moderate.roundToInt().toDouble(), vigorousZoneMin = vigorous.roundToInt().toDouble(),
                zeppReadiness = zr.roundToInt().toDouble(), zeppSkinTempScore = skinTemp, charge = (zr - 6 + r.gauss(0.0, 5.0)).coerceIn(5.0, 100.0).roundToInt().toDouble(),
                trainingLoad = loadWindow.sum().roundToInt().toDouble(), vo2max = vo2.round1(),
                minHr = (rhr - 4).roundToInt().toDouble(), azm = (moderate + 2 * vigorous).roundToInt().toDouble(),
            )
        }

        val hourly = buildHourly(r, today, zone, days.takeLast(8), workouts)
        val nowSec = System.currentTimeMillis() / 1000
        return Summary(
            bridgeVersion = "demo", generatedAt = nowSec, timezone = zone.id,
            freshness = Freshness(lastReadingAt = nowSec - 23 * 60, libraryModifiedAt = nowSec - 9 * 60),
            profile = Profile(maxHr = 190.0), days = days, sleeps = sleeps, hourly = hourly,
            workouts = workouts, weights = weights,
        )
    }

    /**
     * Invented detail for a demo workout, the same every time. The heart rate curve averages and peaks at the workout's
     * own numbers and spends its time in the zones in the workout's own proportions. Routes are made-up loops in the
     * sea around 0,0.
     */
    fun workoutDetail(w: Workout): WorkoutDetail {
        val r = Random(mix(w.id.hashCode().toLong()))
        val end = w.end ?: (w.start + 45 * 60)
        val span = (end - w.start).toInt().coerceAtLeast(60)
        val step = (span + 600) / 600
        val times = (0..span step step).toList()
        val run = w.type == "running"
        val ride = w.type == "cycling"

        // How hard each moment is, in no unit: only the order matters.
        val effort = times.map { t ->
            val x = t / span.toDouble()
            val warm = min(1.0, x / 0.1)
            when {
                run -> warm + 0.35 * x + 0.10 * sin(x * 17) + r.gauss(0.0, 0.03)
                ride -> warm + 0.30 * sin(x * 8 * PI) + 0.10 * x + r.gauss(0.0, 0.04)
                else -> 0.4 * warm + (if (x < 0.93) max(0.0, sin(t / 60.0 * 1.32)).let { it * it } * (0.7 + 0.5 * x) else 0.0) + r.gauss(0.0, 0.03)
            }
        }
        val seconds = w.zoneSeconds?.takeIf { z -> z.size == ZONE_UPPER.size && z.sum() > 0 } ?: listOf(300, 900, 900, 300, 0)
        val total = seconds.sum().toDouble()
        val raw = DoubleArray(times.size)
        times.indices.sortedBy { effort[it] }.forEachIndexed { rank, i ->
            var at = (rank + 0.5) / times.size * total
            var zone = 0
            while (zone < seconds.lastIndex && at > seconds[zone]) { at -= seconds[zone]; zone++ }
            val low = if (zone == 0) ZONE_UPPER[0] - 20 else ZONE_UPPER[zone - 1]
            raw[i] = low + (ZONE_UPPER[zone] - low) * (at / seconds[zone].coerceAtLeast(1)).coerceIn(0.0, 1.0)
        }
        // One stretch and shift for the curve and the zone limits alike, so they keep fitting each other.
        val mean = raw.average()
        val avg = w.avgHr ?: 130.0
        val scale = ((w.maxHr ?: (avg + 25)) - avg) / (raw.max() - mean).coerceAtLeast(1.0)
        fun bpm(v: Double) = avg + (v - mean) * scale
        val heart = times.mapIndexed { i, t -> listOf(t.toDouble(), bpm(raw[i]).roundToInt().toDouble()) }
        val zones = ZONE_UPPER.mapIndexed { i, u -> ZoneTime(bpm(u.toDouble()).roundToInt(), seconds[i]) }

        val distance = w.distanceM ?: return WorkoutDetail(id = w.id, start = w.start, end = end, heartRate = heart, zones = zones)
        // Speeds up a little towards the end; scaled so that it covers the workout's distance.
        val shape = times.map { t -> 0.96 + 0.08 * (t / span.toDouble()) + 0.02 * sin(t / 170.0) + r.gauss(0.0, 0.006) }
        val speed = shape.map { it / shape.average() * distance / span }
        val splits = mutableListOf<WorkoutSplit>()
        var from = 0.0; var travelled = 0.0; var beats = 0.0; var count = 0
        val inKm = { km: Int, seconds: Double, metres: Double, partial: Boolean ->
            WorkoutSplit(km, seconds.roundToInt(), metres.roundToInt().toDouble(), if (count > 0) (beats / count).roundToInt().toDouble() else null, partial)
        }
        for (i in 0 until times.lastIndex) {
            val before = travelled
            travelled += speed[i] * step
            beats += heart[i][1]; count++
            val mark = (splits.size + 1) * 1000.0
            if (travelled >= mark) {
                val at = times[i] + (mark - before) / speed[i]
                splits += inKm(splits.size + 1, at - from, 1000.0, false)
                from = at; beats = 0.0; count = 0
            }
        }
        val left = travelled - splits.size * 1000.0
        if (left > 1) splits += inKm(splits.size + 1, times.last() - from, left, true)

        val rise = (w.elevationGainM ?: 24.0) / 8 // four hills
        return WorkoutDetail(
            id = w.id, start = w.start, end = end, heartRate = heart,
            pace = times.mapIndexed { i, t -> listOf(t.toDouble(), (1000 / speed[i]).roundToInt().toDouble()) },
            altitude = times.map { t -> listOf(t.toDouble(), (40 + rise - rise * kotlin.math.cos(t / span.toDouble() * 8 * PI)).round1()) },
            route = demoLoop(r, distance), splits = splits, zones = zones,
        )
    }

    /** Zone limits for the demo person's maximum of 190. */
    private val ZONE_UPPER = listOf(114, 133, 152, 171, 190)

    /** A wobbly closed loop of [metres] in the open sea around 0,0. */
    private fun demoLoop(r: Random, metres: Double): List<List<Double>> {
        val a = r.nextDouble() * 2 * PI; val b = r.nextDouble() * 2 * PI
        val points = (0..180).map { i ->
            val angle = i / 180.0 * 2 * PI
            val radius = 1 + 0.28 * sin(2 * angle + a) + 0.16 * sin(3 * angle + b)
            0.7 * radius * sin(angle) to radius * kotlin.math.cos(angle)
        }
        val length = points.zipWithNext { p, q -> kotlin.math.hypot(q.first - p.first, q.second - p.second) }.sum()
        val degrees = metres / length / 111_195.0
        return points.map { (y, x) -> listOf(y * degrees, x * degrees) }
    }

    private fun buildSleep(r: Random, bed: Long, asleepTarget: Int, ill: Double, keepStages: Boolean): Sleep {
        val stages = mutableListOf<List<JsonPrimitive>>()
        var t = bed
        var asleep = 0
        var deep = 0; var light = 0; var rem = 0; var awake = 0; var wakes = 0
        var cycle = 0
        fun add(stage: String, minutes: Int) {
            val m = max(1, minutes)
            stages += listOf(JsonPrimitive(t), JsonPrimitive(t + m * 60), JsonPrimitive(stage))
            t += m * 60
            when (stage) { "deep" -> deep += m; "light" -> light += m; "rem" -> rem += m; else -> awake += m }
            if (stage != "awake") asleep += m
        }
        while (asleep < asleepTarget) {
            val early = cycle < 2
            add("light", (if (early) 18 else 28) + r.nextInt(0, 12))
            add("deep", ((if (early) 38 else 12) * (1 - ill * .4)).roundToInt() + r.nextInt(0, 10))
            add("light", 12 + r.nextInt(0, 10))
            add("rem", (if (early) 12 else 26) + r.nextInt(0, 12))
            if (r.nextDouble() < 0.35 + ill * .4) { add("awake", 2 + r.nextInt(0, 7)); wakes++ }
            cycle++
        }
        return Sleep(
            start = bed, end = t, durationMin = asleep, deepMin = deep, lightMin = light, remMin = rem,
            awakeMin = awake, wakeCount = wakes, score = (60 + (asleep - 380) / 5 - awake / 3).coerceIn(30, 98),
            stages = if (keepStages) stages else null,
        )
    }

    private fun buildHourly(r: Random, today: LocalDate, zone: ZoneId, days: List<Day>, workouts: List<Workout>): Hourly {
        val hr = mutableListOf<List<Double>>(); val stress = mutableListOf<List<Double>>(); val spo2 = mutableListOf<List<Double>>()
        val now = ZonedDateTime.now(zone)
        for (d in days) {
            val date = LocalDate.parse(d.date)
            for (h in 0..23) {
                val t = ZonedDateTime.of(date, LocalTime.of(h, 0), zone)
                if (t.isAfter(now)) break
                val sleeping = h < 7 || h >= 24
                val rhr = d.restingHr ?: 56.0
                val w = workouts.firstOrNull { it.start in t.toEpochSecond() until t.toEpochSecond() + 3600 }
                val avg = when {
                    w != null -> (w.avgHr ?: 140.0) - 8
                    sleeping -> rhr + 2 + r.gauss(0.0, 1.5)
                    else -> rhr + 18 + 8 * sin((h - 7) / 16.0 * PI) + r.gauss(0.0, 4.0)
                }
                val s = t.toEpochSecond().toDouble()
                hr += listOf(s, (avg - 9 - r.nextDouble() * 4).roundToInt().toDouble(), avg.round1(), (avg + 14 + (w?.let { 25 } ?: 0) + r.nextDouble() * 6).roundToInt().toDouble())
                if (!sleeping) {
                    val sv = ((d.stress ?: 30.0) + 14 * sin((h - 8) / 12.0 * PI) + r.gauss(0.0, 7.0)).coerceIn(3.0, 95.0)
                    stress += listOf(s, (sv - 14).coerceAtLeast(1.0).roundToInt().toDouble(), sv.round1(), min(99.0, sv + 18).roundToInt().toDouble())
                } else {
                    spo2 += listOf(s, 94.0, (97.2 + r.gauss(0.0, .6)).coerceAtMost(99.0).round1(), 99.0)
                }
            }
        }
        return Hourly(heartRate = hr, stress = stress, spo2 = spo2)
    }

    private fun Random.gauss(mean: Double, sd: Double): Double {
        // Box–Muller
        val u = nextDouble().coerceAtLeast(1e-9); val v = nextDouble()
        return mean + sd * kotlin.math.sqrt(-2 * ln(u)) * kotlin.math.cos(2 * PI * v)
    }

    private fun Double.isPositive() = this > 0.0
    private fun Double.round1() = (this * 10).roundToInt() / 10.0
    private fun Double.round2() = (this * 100).roundToInt() / 100.0
}
