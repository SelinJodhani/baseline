package app.baseline.notify

import app.baseline.data.AppSettings
import app.baseline.data.Journal
import app.baseline.data.showNumbers
import app.baseline.insight.Focus
import app.baseline.insight.Insights
import app.baseline.insight.Verb
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** The five opt-in notification kinds. [id] is stored; [channel] is the Android channel id. */
enum class NotifyType(val id: String, val channelName: String, val channelText: String) {
    Morning("morning", "Morning brief", "How today looks, after your watch syncs"),
    Signals("signals", "Signals off", "When several overnight signals stay off for two nights"),
    WindDown("winddown", "Wind-down", "A reminder before your suggested bedtime"),
    Evening("evening", "Evening tags", "A nudge to tag the day"),
    Recap("recap", "Weekly recap", "Your week, on Sunday evening");

    val channel: String get() = "baseline.$id"

    fun enabled(s: AppSettings): Boolean = when (this) {
        Morning -> s.notifyMorning
        Signals -> s.notifySignals
        WindDown -> s.notifyWindDown
        Evening -> s.notifyEvening
        Recap -> s.notifyRecap
    }

    companion object {
        fun of(id: String?): NotifyType? = entries.firstOrNull { it.id == id }
    }
}

/** What was posted and whether it was opened. Stored as plain JSON (no health data in it). */
@Serializable
data class NotifyState(
    val sent: List<Sent> = emptyList(),
    /** Types posted but not opened yet: type id → epoch seconds. */
    val unopened: Map<String, Long> = emptyMap(),
    /** Times in a row a type went unopened before it fired again. */
    val ignored: Map<String, Int> = emptyMap(),
    /** Opportunities a halved type has had; every other one is skipped. */
    val chances: Map<String, Int> = emptyMap(),
) {
    @Serializable
    data class Sent(val type: String, val at: Long)
}

/** A notification ready to post. */
data class Note(val type: NotifyType, val title: String, val text: String)

/**
 * The rules every notification goes through: at most 2 a day and 10 a week, nothing in quiet hours (except the
 * wind-down, which is about bedtime by definition), and a type ignored 3 times running only gets every other
 * chance. Pure, so it's tested without Android.
 */
object NotifyPlanner {
    const val MAX_PER_DAY = 2
    const val MAX_PER_WEEK = 10
    const val IGNORED_BEFORE_HALVING = 3
    const val WIND_DOWN_PER_WEEK = 3
    const val SIGNALS_EVERY_DAYS = 7L

    fun inQuietHours(t: LocalTime, startMin: Int, endMin: Int): Boolean {
        if (startMin == endMin) return false
        val m = t.hour * 60 + t.minute
        return if (startMin < endMin) m in startMin until endMin else m >= startMin || m < endMin
    }

    private fun sentSince(st: NotifyState, now: ZonedDateTime, d: Duration, type: NotifyType? = null): Int {
        val from = now.toEpochSecond() - d.seconds
        return st.sent.count { it.at >= from && (type == null || it.type == type.id) }
    }

    /** Sent on the same local date as [now]. */
    private fun sentToday(st: NotifyState, now: ZonedDateTime, type: NotifyType? = null): Int {
        val start = now.toLocalDate().atStartOfDay(now.zone).toEpochSecond()
        return st.sent.count { it.at >= start && (type == null || it.type == type.id) }
    }

    /**
     * Whether [type] may go out now, and the state after asking (a halved type uses up a chance either way).
     * Per-type limits: one of each a day; wind-down 3 a week; signals once a week; recap once a week.
     */
    fun decide(type: NotifyType, now: ZonedDateTime, st: NotifyState, s: AppSettings): Pair<Boolean, NotifyState> {
        if (!type.enabled(s)) return false to st
        if (type != NotifyType.WindDown && inQuietHours(now.toLocalTime(), s.quietStartMin, s.quietEndMin)) return false to st
        if (sentToday(st, now) >= MAX_PER_DAY) return false to st
        if (sentSince(st, now, Duration.ofDays(7)) >= MAX_PER_WEEK) return false to st
        if (sentToday(st, now, type) >= 1) return false to st
        when (type) {
            NotifyType.WindDown -> if (sentSince(st, now, Duration.ofDays(7), type) >= WIND_DOWN_PER_WEEK) return false to st
            NotifyType.Signals -> if (sentSince(st, now, Duration.ofDays(SIGNALS_EVERY_DAYS), type) >= 1) return false to st
            NotifyType.Recap -> if (sentSince(st, now, Duration.ofDays(6), type) >= 1) return false to st
            else -> Unit
        }
        if ((st.ignored[type.id] ?: 0) >= IGNORED_BEFORE_HALVING) {
            val n = (st.chances[type.id] ?: 0) + 1
            val next = st.copy(chances = st.chances + (type.id to n))
            return (n % 2 == 0) to next
        }
        return true to st
    }

    /** Record a post. If the previous one of this type was never opened, it counts as ignored. Keeps 30 days. */
    fun sent(st: NotifyState, type: NotifyType, now: ZonedDateTime): NotifyState {
        val wasIgnored = st.unopened.containsKey(type.id)
        val keepFrom = now.toEpochSecond() - Duration.ofDays(30).seconds
        return st.copy(
            sent = st.sent.filter { it.at >= keepFrom } + NotifyState.Sent(type.id, now.toEpochSecond()),
            unopened = st.unopened + (type.id to now.toEpochSecond()),
            ignored = if (wasIgnored) st.ignored + (type.id to (st.ignored[type.id] ?: 0) + 1) else st.ignored,
        )
    }

    /** The user opened a notification of [type]: the ignore streak resets and full frequency returns. */
    fun opened(st: NotifyState, type: NotifyType): NotifyState =
        st.copy(unopened = st.unopened - type.id, ignored = st.ignored - type.id, chances = st.chances - type.id)

    // ---- What each notification says (null = nothing worth saying) ----------------------------------------

    private val clock = DateTimeFormatter.ofPattern("HH:mm")

    /** Morning brief: after last night's sleep is in. "Unusual only" keeps ordinary days quiet. */
    fun morning(i: Insights, s: AppSettings, sleepIn: Boolean): Note? {
        if (!sleepIn) return null
        val verb = i.readiness.verb ?: return null
        val unusual = verb == Verb.Recover || verb == Verb.Push || i.focus.kind == Focus.Kind.Sleep || i.illnessFlag
        if (s.notifyMorningUnusualOnly && !unusual) return null
        return Note(NotifyType.Morning, "${verb.label} today · ${i.focus.title}", i.focus.body)
    }

    /** Signals off: the same non-diagnostic words Today uses. */
    fun signals(i: Insights): Note? {
        if (!i.illnessFlag) return null
        return Note(NotifyType.Signals, i.focus.title, i.focus.body)
    }

    fun windDown(i: Insights, s: AppSettings): Note? {
        val bed = i.sleep.suggestedBedtime ?: return null
        val wake = i.sleep.typicalWake
        val text = if (s.showNumbers() && wake != null) "Bed by ${bed.format(clock)} gets you your sleep before your usual ${wake.format(clock)} wake-up."
        else "A calm last hour helps you fall asleep sooner."
        return Note(NotifyType.WindDown, "Time to start winding down", text)
    }

    /** Evening tags: only when today has nothing tagged yet. */
    fun evening(journal: Journal, today: LocalDate): Note? {
        val e = journal.entry(today)
        if (e?.tags?.isNotEmpty() == true || e?.reviewed == true) return null
        return Note(NotifyType.Evening, "Anything worth tagging today?", "A late meal, a drink, a hard workout: tag it, and Baseline learns what moves your sleep.")
    }

    fun recap(): Note = Note(NotifyType.Recap, "Your week is ready", "Sleep, recovery and movement in three lines, and one thing to try.")

    /** When the next wind-down should fire: 45 min before the suggested bedtime, today or tomorrow. */
    fun windDownAt(now: ZonedDateTime, bed: LocalTime): ZonedDateTime {
        val t = now.toLocalDate().atTime(bed.minusMinutes(45)).atZone(now.zone)
        return if (t.isAfter(now)) t else t.plusDays(1)
    }

    /** Next occurrence of [minuteOfDay] after [now]. */
    fun nextAt(now: ZonedDateTime, minuteOfDay: Int): ZonedDateTime {
        val t = now.toLocalDate().atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(now.zone)
        return if (t.isAfter(now)) t else t.plusDays(1)
    }

    /** Next Sunday 19:00 after [now]. */
    fun nextRecapAt(now: ZonedDateTime): ZonedDateTime {
        var t = now.toLocalDate().atTime(19, 0).atZone(now.zone)
        while (t.dayOfWeek != java.time.DayOfWeek.SUNDAY || !t.isAfter(now)) t = t.plusDays(1)
        return t
    }
}
