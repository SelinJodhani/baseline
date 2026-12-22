package app.baseline.insight

import kotlin.math.ceil

/** What the Move tab says about the last seven days of active minutes. */
object MoveStory {
    /** More than this a week adds little extra benefit (WHO's upper range). */
    private const val EXTRA = 300

    /** The line under the title. */
    fun lead(week: Int, goal: Int, paused: Boolean): String = when {
        paused -> "Targets are paused for now"
        week >= goal -> "You've hit this week's target"
        week <= 0 -> "No active minutes in the last 7 days"
        else -> "${minutes(goal - week)} to this week's target"
    }

    /** The sentence beside the ring. */
    fun detail(week: Int, goal: Int, paused: Boolean): String = when {
        paused -> "From the last 7 days. There's nothing to reach right now."
        goal > 0 && week > goal * 2 -> "More than double your weekly target of $goal."
        week >= goal && week < EXTRA -> "Your weekly target is $goal. Up to $EXTRA brings extra benefit."
        week >= goal -> "Your weekly target is $goal."
        else -> {
            val sessions = ceil((goal - week) / 30.0).toInt()
            "Your weekly target is $goal. ${if (sessions == 1) "One brisk 30 minute walk gets" else "About $sessions brisk 30 minute walks get"} you there."
        }
    }

    private fun minutes(n: Int) = if (n == 1) "1 minute" else "$n minutes"

    /**
     * A workout's time in each heart-rate zone as shares of its longest zone, easiest first; null when the watch
     * recorded no zones.
     */
    fun zoneShares(zoneSeconds: List<Int>?): List<Float>? {
        val top = zoneSeconds?.maxOrNull() ?: return null
        if (top <= 0) return null
        return zoneSeconds.map { it.coerceAtLeast(0) / top.toFloat() }
    }
}
