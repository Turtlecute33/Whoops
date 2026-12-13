package app.whoops.rest

import app.whoops.strap.EventTime

/**
 * Lets each real double tap through once (DESIGN §5). The strap can send a stored event again later (for example
 * during a sync of the WHOOP app). So a tap with a strap time counts once, and only when it is new: not before
 * Whoops started to listen, and not older than a few minutes. One trigger gives one rest start: no tap counts
 * during a pause after a counted tap and after each vibration that Whoops asks for. A double tap also stops an
 * alarm of the strap, so no tap counts while an alarm can ring. With the "double double tap" setting, a tap that
 * passes these checks only arms the gate: the next one in a short time counts (DESIGN §5).
 */
class TapGate(private val sinceSeconds: Long) {
    private val seen = ArrayDeque<EventTime>()
    private var lastMs = Long.MIN_VALUE / 2
    private var alarmSeconds = Long.MIN_VALUE / 2
    private var armedMs = Long.MIN_VALUE / 2

    /**
     * [nowSeconds]: the phone clock (Unix seconds). [nowMs]: elapsed time since boot. [twice]: a tap counts only
     * when a first tap came less than [WINDOW_MS] before it.
     */
    fun accept(time: EventTime?, nowSeconds: Long, nowMs: Long, twice: Boolean = false): Boolean {
        if (time != null && time.seconds >= CLOCK_SET) {
            if (time in seen) return false
            // Kept also when the pause below refuses the tap: its copy in a later sync must not count either.
            seen.addLast(time)
            if (seen.size > SEEN) seen.removeFirst()
            if (time.seconds < sinceSeconds - SLACK_SECONDS || time.seconds < nowSeconds - MAX_AGE_SECONDS) return false
        }
        val at = time?.seconds?.takeIf { it >= CLOCK_SET } ?: nowSeconds
        if (at >= alarmSeconds - SLACK_SECONDS && at <= alarmSeconds + ALARM_SECONDS) return false
        if (nowMs - lastMs < PAUSE_MS) return false
        if (twice && nowMs - armedMs > WINDOW_MS) {
            // No vibration for the first tap: it would start the pause and stop the second tap.
            armedMs = nowMs
            return false
        }
        armedMs = Long.MIN_VALUE / 2
        lastMs = nowMs
        return true
    }

    /**
     * An alarm of the strap started to ring at [time]. A stored alarm that the strap sends again later has its old
     * time, so it stops no tap of this moment. An event with no time, or from a strap with no set clock, is of
     * this moment.
     */
    fun alarm(time: EventTime?, nowSeconds: Long) {
        alarmSeconds = time?.seconds?.takeIf { it >= CLOCK_SET } ?: nowSeconds
    }

    /**
     * Whoops asked for a vibration at [nowMs], so the pause starts again. A second event of the same tap, or a tap
     * that the strap reads in its own vibration, must not start the rest again.
     */
    fun hold(nowMs: Long) {
        lastMs = nowMs
        armedMs = Long.MIN_VALUE / 2
    }

    private companion object {
        /** A strap time before November 2023 means that the strap clock was never set. */
        const val CLOCK_SET = 1_700_000_000L

        /** Longer than the wait for a busy strap, the longest pattern and the delay of an event together. */
        const val PAUSE_MS = 5_000L

        /** Time from the first to the second double tap: enough for a slow second tap, short for a random bump. */
        const val WINDOW_MS = 3_000L
        const val SLACK_SECONDS = 120L

        /** An alarm rings for 255 s at most (research P-06). The rest of the time is for the clocks. */
        const val ALARM_SECONDS = 300L
        const val MAX_AGE_SECONDS = 300L
        const val SEEN = 32
    }
}
