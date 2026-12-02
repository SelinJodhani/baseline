package app.baseline.health

import app.baseline.data.Summary
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Decides what goes into Health Connect, from Zepp's data alone. Plain values only (no Health Connect types), so
 * the rules are unit-testable. All times are epoch seconds.
 *
 * The rules, and why:
 *  - Readings (heart rate, HRV, SpO2) are copied as recorded, one record per reading (heart rate: one record per
 *    hour), each written once under a fixed client id; a rewrite uses new ids (see [recordId]).
 *  - A night is written only once it is settled: Zepp has readings from at least [SLEEP_SETTLE_SEC] after it
 *    ended. The Zepp app writes a half-finished night around 5 am and extends it later; Google Health keeps the
 *    first copy it sees, so writing early would lock in a 3-hour "nap".
 *  - Daily values (steps, distance, active calories) are one record per local day, rewritten as the day grows.
 *  - Resting heart rate and breathing rate are night values in Zepp, so they wait for that night to settle.
 */
object HcPlanner {
    /**
     * How long after a night's end Zepp must have readings before the night counts as finished. The Zepp app uploads
     * mostly when it's opened, so the first upload after waking often carries only ~20–30 minutes past the end (25 Nov
     * 2026: night ended 9:06, readings to 9:29, then nothing for hours). Zepp's 5 am in-progress copies end within a
     * few minutes of their last reading, so 20 minutes still tells them apart.
     */
    const val SLEEP_SETTLE_SEC = 20 * 60L

    data class Point(val t: Long, val v: Double)
    data class HrHour(val start: Long, val end: Long, val samples: List<Point>)
    data class Stage(val start: Long, val end: Long, val kind: String)
    data class Night(val start: Long, val end: Long, val stages: List<Stage>, val score: Int?)
    data class DayTotals(val date: LocalDate, val start: Long, val end: Long, val steps: Long?, val distanceM: Double?, val activeKcal: Double?)
    data class Vital(val date: LocalDate, val at: Long, val value: Double)
    data class Session(val id: String, val type: String, val start: Long, val end: Long)

    /** `[epoch, value]` rows as points, keeping only values in [lo, hi] (Health Connect rejects the rest). */
    fun points(rows: List<List<Double>>, lo: Double, hi: Double): List<Point> = rows.mapNotNull { r ->
        val t = r.getOrNull(0)?.toLong() ?: return@mapNotNull null
        val v = r.getOrNull(1) ?: return@mapNotNull null
        if (v in lo..hi) Point(t, v) else null
    }

    /** Heart-rate readings grouped into clock hours. An hour still in progress ends just after its last reading. */
    fun hrHours(rows: List<List<Double>>, now: Long): List<HrHour> =
        points(rows, 1.0, 300.0).filter { it.t <= now }.groupBy { it.t - Math.floorMod(it.t, 3600L) }.toSortedMap().map { (start, ps) ->
            val full = start + 3600
            HrHour(start, if (full <= now) full else ps.maxOf { it.t } + 1, ps.sortedBy { it.t })
        }

    /**
     * Nights that ended at or after [since] and have settled, with clean stages (clipped, sorted, no overlaps).
     * Where Zepp has two sessions that overlap (it happens when two accounts' libraries are merged), only the
     * longer one is kept: Health Connect would otherwise count that time twice.
     */
    fun settledNights(summary: Summary, since: Long, lastReadingAt: Long?, now: Long): List<Night> {
        val settledBy = lastReadingAt ?: return emptyList()
        val kept = mutableListOf<app.baseline.data.Sleep>()
        summary.sleeps.filter { it.end > it.start && it.end >= since && it.end <= now && settledBy >= it.end + SLEEP_SETTLE_SEC }
            .sortedWith(compareByDescending<app.baseline.data.Sleep> { it.end - it.start }.thenBy { it.start })
            .forEach { s -> if (kept.none { it.start < s.end && s.start < it.end }) kept += s }
        return kept.sortedBy { it.start }
            .map { s ->
                val stages = mutableListOf<Stage>()
                for ((a, b, kind) in s.stageSpans.sortedBy { it.first }) {
                    val start = maxOf(a, s.start, stages.lastOrNull()?.end ?: Long.MIN_VALUE)
                    val end = minOf(b, s.end)
                    if (end > start) stages += Stage(start, end, kind)
                }
                Night(s.start, s.end, stages, s.score)
            }
    }

    /** One totals record per local day from [sinceDate]; today's ends now (Health Connect takes no future times). */
    fun dayTotals(summary: Summary, sinceDate: LocalDate, now: Long, zone: ZoneId): List<DayTotals> = summary.days.mapNotNull { d ->
        val date = runCatching { d.localDate }.getOrNull() ?: return@mapNotNull null
        if (date < sinceDate) return@mapNotNull null
        val start = date.atStartOfDay(zone).toEpochSecond()
        val end = minOf(date.plusDays(1).atStartOfDay(zone).toEpochSecond(), now)
        val steps = d.steps?.toLong()?.takeIf { it > 0 }
        val dist = d.distanceM?.takeIf { it > 0 }
        val kcal = d.activeCalories?.takeIf { it > 0 }
        if (end - start < 60 || (steps == null && dist == null && kcal == null)) null else DayTotals(date, start, end, steps, dist, kcal)
    }

    /** The longest settled night ending on each local date. */
    fun mainNights(nights: List<Night>, zone: ZoneId): Map<LocalDate, Night> =
        nights.groupBy { Instant.ofEpochSecond(it.end).atZone(zone).toLocalDate() }.mapValues { (_, ns) -> ns.maxBy { it.end - it.start } }

    /**
     * Zepp's resting heart rate per day, stamped at wake-up of that day's night. A day without a night gets noon,
     * but only once the day is over; today waits for its night to settle.
     */
    fun restingHr(summary: Summary, sinceDate: LocalDate, main: Map<LocalDate, Night>, today: LocalDate, zone: ZoneId): List<Vital> =
        summary.days.mapNotNull { d ->
            val date = runCatching { d.localDate }.getOrNull() ?: return@mapNotNull null
            val bpm = d.restingHr?.takeIf { it in 20.0..250.0 } ?: return@mapNotNull null
            if (date < sinceDate) return@mapNotNull null
            val at = main[date]?.end ?: if (date < today) date.atTime(LocalTime.NOON).atZone(zone).toEpochSecond() else return@mapNotNull null
            Vital(date, at, bpm)
        }

    /**
     * Zepp's breathing rate is a sleep average, so it is stamped inside the night and only for settled nights: at
     * mid-night, but no earlier than just past midnight UTC on the wake-up date (Google Health files it by its UTC
     * date; 25 Nov 2026's mid-night was 5:05 am IST, still the 24th in UTC, so it showed up a day early).
     */
    fun breathing(summary: Summary, sinceDate: LocalDate, main: Map<LocalDate, Night>, zone: ZoneId): List<Vital> =
        summary.days.mapNotNull { d ->
            val date = runCatching { d.localDate }.getOrNull() ?: return@mapNotNull null
            val rate = d.respRate?.takeIf { it in 4.0..60.0 } ?: return@mapNotNull null
            val night = main[date] ?: return@mapNotNull null
            if (date < sinceDate) null else Vital(date, nightStamp(night, zone), rate)
        }

    /** Where a one-value-per-night reading goes: mid-night, moved up to just past midnight UTC on the wake-up date if that's still inside the night. */
    fun nightStamp(night: Night, zone: ZoneId): Long {
        val mid = (night.start + night.end) / 2
        val utc = googleDayStart(night, zone)
        return if (utc > mid && utc < night.end) utc else mid
    }

    fun workouts(summary: Summary, since: Long, now: Long): List<Session> = summary.workouts.mapNotNull { w ->
        val end = w.end ?: return@mapNotNull null
        if (end <= w.start || end < since || end > now) null else Session(w.id, w.type, w.start, end)
    }

    fun weights(summary: Summary, since: Long, now: Long): List<Point> =
        summary.weights.filter { it.t in since..now && it.kg in 1.0..999.0 }.map { Point(it.t, it.kg) }

    /** Round an epoch down to its clock hour. */
    fun floorHour(t: Long): Long = t - Math.floorMod(t, 3600L)

    // ------------------------------------------------------------------ add-only writing
    //
    // Google Health loses a record once it has been updated: today's steps record, rewritten each sync as the day
    // grew, read as 0 steps (24 Nov 2026), while past days written once were fine. So nothing Google reads is ever
    // updated: readings are written once each, and daily totals grow by adding a record for what's new.

    /** Heart-rate readings newer than [after], as one record per clock hour, spanning just the readings in it. */
    fun hrChunks(points: List<Point>, after: Long): List<HrHour> =
        points.filter { it.t > after }.sortedBy { it.t }.groupBy { floorHour(it.t) }.values.map { ps -> HrHour(ps.first().t, ps.last().t + 1, ps) }

    /** How much of a day's totals Baseline has written so far: everything up to [until]. */
    @kotlinx.serialization.Serializable
    data class DayProgress(val until: Long, val steps: Long = 0, val distanceM: Double = 0.0, val activeKcal: Double = 0.0)

    /**
     * What to add for a day: [add] covers (previous until, end] with what grew since; [full] lists metrics Zepp has
     * since lowered, which must be replaced by one whole-so-far record (delete the day's records, write [start, end]).
     */
    data class DayStep(val add: DayTotals?, val full: DayTotals?, val progress: DayProgress)

    fun dayStep(d: DayTotals, before: DayProgress?): DayStep {
        val p = before ?: DayProgress(d.start)
        if (d.end <= p.until) return DayStep(null, null, p)
        val steps = d.steps ?: 0L
        val dist = d.distanceM ?: 0.0
        val kcal = d.activeKcal ?: 0.0
        val lowered = steps < p.steps || dist < p.distanceM - 0.5 || kcal < p.activeKcal - 0.5
        if (lowered) {
            // Rare: Zepp revised the day down. Replace the day with one record of the current totals.
            return DayStep(null, d.copy(start = d.start), DayProgress(d.end, steps, dist, kcal))
        }
        val add = DayTotals(
            d.date, p.until, d.end,
            (steps - p.steps).takeIf { it > 0 },
            (dist - p.distanceM).takeIf { it >= 1.0 },
            (kcal - p.activeKcal).takeIf { it >= 0.5 },
        )
        val progress = DayProgress(
            d.end,
            if (add.steps != null) steps else p.steps,
            if (add.distanceM != null) dist else p.distanceM,
            if (add.activeKcal != null) kcal else p.activeKcal,
        )
        return DayStep(add.takeIf { it.steps != null || it.distanceM != null || it.activeKcal != null }, null, progress)
    }

    // ------------------------------------------------------------------ fresh ids for every rewrite
    //
    // Health Connect derives a record's identity from its client id, so a record deleted and written again under the
    // same id reaches apps that sync from Health Connect as an edit of the one they already have — and Google Health
    // keeps its first copy (24 Nov 2026: HRV moved to new times under the old ids stayed on the old days). So each
    // delete-and-rewrite starts a new generation, and readings and daily totals carry it in their ids.

    /** Client id for a reading or a daily-total record. Generation 0 keeps the original `baseline-<kind>-<key>` form. */
    fun recordId(kind: String, gen: Int, key: Any): String = if (gen <= 0) "baseline-$kind-$key" else "baseline-$kind-g$gen-$key"

    // ------------------------------------------------------------------ refilling heart rate
    //
    // On 24 Nov 2026 the first week of a heart-rate rewrite never arrived in Health Connect, while every later week
    // did. So after each rewrite Baseline reads back which clock hours hold its readings and adds the missing ones.

    /**
     * Readings in [from, to) from clock hours absent from [covered] (hours Baseline already has readings in), one record
     * per hour. Hours already there are never written again, so a refill only ever adds.
     */
    fun missingHours(points: List<Point>, covered: Set<Long>, from: Long, to: Long): List<HrHour> =
        points.filter { it.t >= from && it.t < to && floorHour(it.t) !in covered }.sortedBy { it.t }
            .groupBy { floorHour(it.t) }.values.map { ps -> HrHour(ps.first().t, ps.last().t + 1, ps) }

    // ------------------------------------------------------------------ Google Health HRV dates (optional)
    //
    // Google Health files a night's HRV under the UTC calendar date of that night's first reading, and averages the
    // readings that follow it, also ones after wake-up (measured 24 Nov 2026 with synthetic nights: a 02:00–09:30 IST
    // night landed on the day before; the same night with its readings moved 5 h 30 m later landed on the wake-up
    // day; readings up to 5½ h after wake-up still counted; readings hours before bedtime did not). For anyone
    // east of UTC who falls asleep after local midnight, every night therefore shows up a day early.
    //
    // With the option on, each settled night's readings (only those inside the night, so the average stays Zepp's
    // sleep HRV) are placed so the first lands just after 00:00 UTC on the wake-up date: since v0.7.5 only the readings
    // before that moment move, lined up one second apart right after it (googleNight), so they can be written with the
    // night itself. v0.7.3–0.7.4 moved the whole night later (googleHrv), which had to wait hours until those times
    // had passed — after Google Health had already filed the night without them. Values are never changed.

    /** Just past the UTC day change, so the first reading is safely on the wake-up date. */
    const val GOOGLE_DAY_MARGIN_SEC = 15 * 60L

    /** Never move readings further than this (beyond it Google may stop counting them); such nights stay as they are. */
    const val GOOGLE_MAX_SHIFT_SEC = 8 * 3600L

    /** How far a night's HRV readings move for Google Health: 0 when the night already starts on its wake-up date in UTC. */
    fun googleHrvShift(night: Night, zone: ZoneId): Long {
        val shift = googleDayStart(night, zone) - night.start
        return if (shift <= 0 || shift > GOOGLE_MAX_SHIFT_SEC) 0 else shift
    }

    /**
     * The night's readings (inside it only) as (original time, placed point), with only the readings before
     * [googleDayStart] moved: they're lined up one second apart from that moment, in order, and every later reading
     * keeps its time. Values are untouched, so the night's average is Zepp's; and since nothing lands after the night
     * ends, the readings can be written together with the night itself instead of hours later. Empty when the night
     * ends too soon after midnight UTC to fit them (the caller then writes them as they are).
     */
    fun googleNight(night: Night, pts: List<Point>, zone: ZoneId): List<Pair<Long, Point>> {
        val inside = pts.filter { it.t >= night.start && it.t < night.end }.sortedBy { it.t }
        val anchor = googleDayStart(night, zone)
        if (anchor <= night.start) return inside.map { it.t to it }
        val early = inside.count { it.t < anchor }
        if (anchor + early >= night.end) return emptyList()
        var i = 0
        return inside.map { p -> p.t to (if (p.t < anchor) Point(anchor + i++, p.v) else p) }
    }

    /** Just past 00:00 UTC on the night's wake-up date (local): the earliest time Google Health files under that date. */
    fun googleDayStart(night: Night, zone: ZoneId): Long {
        val wake = Instant.ofEpochSecond(night.end).atZone(zone).toLocalDate()
        return wake.atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond() + GOOGLE_DAY_MARGIN_SEC
    }

    /** Readings that fall in none of [nights] (daytime spot checks), which keep their real times. */
    fun outsideNights(points: List<Point>, nights: List<Night>): List<Point> =
        points.filter { p -> nights.none { p.t >= it.start && p.t < it.end } }

    // ------------------------------------------------------------------ re-sending a night that changed
    //
    // Google Health works out a night's vitals (HRV, SpO₂, breathing rate) when it first takes in the night, and an
    // edit of that night under the same id doesn't make it look again. 2 Dec 2026: the night was written at 9:51 with
    // its end at 7:14; at 12:23 Zepp had it ending at 7:15, Baseline rewrote it in place, and that day's SpO₂ stayed
    // "No data", while every night re-sent under a new id in v0.7.6 kept its SpO₂. So a recent night whose span,
    // stages or readings change is deleted and sent again under a new id (the next revision, [sleepId]), after its
    // readings are in. Zepp's sleep and the night's HRV/SpO₂ reach the bridge minutes apart (two Zepp streams), so a
    // brand-new night with none of them yet waits a little ([holdNight]) rather than going out bare.

    /** Recent nights are checked for late changes every run; older ones are left as they are. */
    const val NIGHT_RECHECK_SEC = 48 * 3600L

    /** How long a new night with no HRV, SpO₂ or skin temperature yet waits for them before it goes out anyway. */
    const val NIGHT_HOLD_SEC = 3 * 3600L

    /** What was sent for a night: its revision, what its readings looked like ([nightVitals]) and its span ([nightBase]). */
    data class NightMark(val rev: Int, val vitals: String, val base: String) {
        fun encode(): String = "$rev;$vitals;$base"

        companion object {
            fun decode(s: String?): NightMark? {
                val parts = s?.split(';', limit = 3) ?: return null
                if (parts.size != 3) return null
                return NightMark(parts[0].toIntOrNull() ?: return null, parts[1], parts[2])
            }
        }
    }

    fun nightBase(n: Night): String = "${n.start}|${n.end}|${n.stages.hashCode()}"

    /** The night's readings as a short fingerprint: HRV and SpO₂ counts inside it, and whether skin temperature is there. */
    fun nightVitals(n: Night, hrv: List<Point>, spo2: List<Point>, skin: Boolean): String {
        fun inside(ps: List<Point>) = ps.count { it.t >= n.start && it.t < n.end }
        return "h${inside(hrv)}o${inside(spo2)}s${if (skin) 1 else 0}"
    }

    /**
     * The night's mark for this run. A new night starts at revision 0. A night written before marks were kept
     * (v0.7.6 and earlier, [writtenBefore]) keeps 0, except a [recent] one, which goes out once more (that's what
     * puts back the SpO₂ of 2 Dec 2026). After that, a change of span or stages, or of the readings ([vitals], null
     * when they weren't looked at this run), moves it to the next revision.
     */
    fun nightMark(prev: NightMark?, base: String, vitals: String?, writtenBefore: Boolean, recent: Boolean): NightMark = when {
        prev == null -> NightMark(if (writtenBefore && recent) 1 else 0, vitals.orEmpty(), base)
        prev.base != base || (vitals != null && prev.vitals.isNotEmpty() && vitals != prev.vitals) ->
            NightMark(prev.rev + 1, vitals ?: prev.vitals, base)
        else -> prev.copy(vitals = vitals ?: prev.vitals)
    }

    /** A night not yet sent, with none of its readings in yet ([vitals] all zero), waits up to [NIGHT_HOLD_SEC] past its end. */
    fun holdNight(n: Night, vitals: String?, prev: NightMark?, writtenBefore: Boolean, now: Long): Boolean =
        prev == null && !writtenBefore && vitals == "h0o0s0" && now < n.end + NIGHT_HOLD_SEC

    /**
     * Key for a night's HRV or SpO₂ reading taken at [t]: revision 0 keeps the plain form; a night whose readings went
     * in again carries its revision, so the new copies never share an id with the deleted ones (an edit, to Google Health).
     */
    fun nightReadingKey(t: Long, rev: Int): String = if (rev <= 0) "$t" else "$t-r$rev"

    /** Client id of a night's sleep record: revision 0 keeps the form every earlier version used. */
    fun sleepId(gen: Int, start: Long, rev: Int): String = recordId("sleep", gen, if (rev <= 0) "$start" else "$start-r$rev")

    // ------------------------------------------------------------------ skin temperature
    //
    // Zepp measures skin temperature overnight and reports one value per wake-up day: how far it was from the
    // wearer's own baseline (°C). That's Health Connect's SkinTemperatureRecord, as a single delta. It's stamped like
    // the breathing rate ([nightStamp]), so Google Health files it under the wake-up day, and spans to the night's end.
    //
    // Google Health reads such a record as an absolute temperature (baseline + delta) and works out its own
    // variation against a baseline it builds from the nights it has (tested 2 Dec 2026 with throwaway records:
    // deltas alone, 0 °C to it, never showed; with a 33 °C baseline the variations came out as Zepp's values minus
    // their average, e.g. +0.2 / -0.3 °C; the first two nights it ever saw showed the raw +33 °C). Whole-night records
    // were filed under the day the night started, so the single stamped reading stays.

    /** Stand-in for the wearer's absolute skin temperature: Zepp shares only the deviation from it. */
    const val SKIN_BASELINE_C = 33.0

    /** Zepp's nightly skin-temperature deviation per wake-up day, with the night it belongs to. */
    fun skinTemps(summary: Summary, sinceDate: LocalDate, main: Map<LocalDate, Night>, zone: ZoneId): List<Pair<Vital, Night>> =
        summary.days.mapNotNull { d ->
            val date = runCatching { d.localDate }.getOrNull() ?: return@mapNotNull null
            val delta = d.skinTempDelta?.takeIf { it in -5.0..5.0 } ?: return@mapNotNull null
            val night = main[date] ?: return@mapNotNull null
            if (date < sinceDate) null else Vital(date, nightStamp(night, zone), delta) to night
        }

    /** The night's readings (inside it only) as (original time, moved point). Used for HRV and SpO₂ alike. */
    fun googleHrv(night: Night, hrv: List<Point>, zone: ZoneId): List<Pair<Long, Point>> {
        val shift = googleHrvShift(night, zone)
        return hrv.filter { it.t >= night.start && it.t < night.end }.sortedBy { it.t }.map { it.t to Point(it.t + shift, it.v) }
    }
}
