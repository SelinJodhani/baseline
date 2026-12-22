package app.baseline.insight

import app.baseline.data.LifeMode

/** A one-sentence headline; [accent] is the word or two that carries the verdict's colour. */
data class Headline(val before: String, val accent: String, val after: String = "") {
    val text: String get() = before + accent + after
}

/**
 * The sentence at the top of Today, from verdicts the engine already made: how long you slept against your need, and
 * the readiness verb. [holdSleep] leaves last night out (the "wait until noon" option); [past] looks back at a day.
 */
fun todayHeadline(
    verb: Verb?, calibrating: Boolean, sleep: Level, mode: LifeMode? = null, signalsOff: Boolean = false,
    holdSleep: Boolean = false, past: Boolean = false,
): Headline {
    if (!past) {
        when (mode) {
            LifeMode.Sick -> return Headline("Rest and ", "recover")
            LifeMode.Rest -> return Headline("Take it ", "easy", " for now")
            LifeMode.Travel -> return Headline("Take it ", "easy", " while you travel")
            null -> {}
        }
        if (signalsOff) return Headline("Your signals are ", "off")
    }
    if (verb == null) return when {
        calibrating -> Headline("Learning your ", "normal")
        past -> Headline("", "No readiness", " for this day")
        else -> Headline("Waiting for ", "last night's", " readings")
    }
    val night = when (if (holdSleep) Level.Unknown else sleep) {
        Level.Great -> "You slept well"
        Level.Good -> "You slept nearly enough"
        Level.Fair -> "A short night"
        Level.Low -> "A very short night"
        Level.Unknown -> null
    }
    val rested = sleep == Level.Great || sleep == Level.Good
    val were = if (past) "were" else "are"
    val you = if (past) "you were " else "you're "
    return when (verb) {
        Verb.Push, Verb.Ready -> {
            val word = if (verb == Verb.Push) "ready for more" else "ready"
            if (night == null) Headline("You $were ", word) else Headline("$night${if (rested) " and" else ", but"} $you", word)
        }
        Verb.Easy -> when {
            night == null -> if (past) Headline("A day to take it ", "easy") else Headline("Take it ", "easy", " today")
            past -> Headline("$night${if (rested) ", but" else ", so"} it was a day to take it ", "easy")
            else -> Headline("$night${if (rested) ", but" else ", so"} take it ", "easy", " today")
        }
        Verb.Recover -> when {
            night == null -> if (past) Headline("A day for ", "recovery") else Headline("Today is for ", "recovery")
            past -> Headline("$night${if (rested) ", but" else ", so"} it was a day for ", "recovery")
            else -> Headline("$night${if (rested) ", but" else ", so"} today is for ", "recovery")
        }
    }
}
