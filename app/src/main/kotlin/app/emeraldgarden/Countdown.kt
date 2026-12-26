package app.emeraldgarden

/** Counts [seconds] down from [start]. Times are in milliseconds, from any one clock. */
class Countdown(seconds: Double, private val start: Long) {
    private val length = (seconds * 1000).toLong()

    /** The share of the time that has passed, from 0 to 1. */
    fun progress(now: Long) = ((now - start).toFloat() / length).coerceIn(0f, 1f)
    /** Whole seconds to show: the full number at first, and 0 only at the end. */
    fun secondsLeft(now: Long) = ((length - (now - start)).coerceAtLeast(0) + 999) / 1000
    fun done(now: Long) = now - start >= length
}
