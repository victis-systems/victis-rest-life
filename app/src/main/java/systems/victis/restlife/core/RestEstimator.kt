package systems.victis.restlife.core

/**
 * Works out rests from when the screen was off.
 *
 * This measures "phone put down", not sleep itself, so the app calls it rest
 * and lets the person fix the times. It doesn't assume rest happens at night,
 * because people on night shifts sleep in the day.
 *
 * A screen that comes on for a moment (checking the time) doesn't end a rest;
 * it counts as a brief wake. A long screen-off stretch where the step counter
 * shows walking (phone in a pocket at work) isn't a rest.
 *
 * The same rules as the Victis Launcher, so both give the same answer.
 */
object RestEstimator {

    /** One screen change. [steps] is the step counter at that moment, or -1 if unknown. */
    data class ScreenEvent(val timeMs: Long, val on: Boolean, val steps: Long = -1)

    data class Rest(
        val startMs: Long,
        val endMs: Long,
        val briefWakes: Int,
        /** Steps counted during the rest, or -1 if unknown. */
        val stepsDuring: Long,
    ) {
        val minutes: Long get() = (endMs - startMs) / 60_000
    }

    const val MIN_REST_MS = 3 * 3_600_000L
    const val BRIEF_WAKE_MS = 3 * 60_000L
    /** More steps an hour than this during a "rest" means the phone was being carried. */
    const val CARRIED_STEPS_PER_HOUR = 150
    const val LOOK_BACK_MS = 24 * 3_600_000L

    private data class Off(val start: Long, val end: Long, val stepsStart: Long, val stepsEnd: Long)

    private class Block(val start: Long, var end: Long, var wakes: Int, val stepsStart: Long, var stepsEnd: Long, var stepsKnown: Boolean)

    /** Screen-off stretches joined across brief wakes, oldest first. The screen is taken to be on at [nowMs]. */
    private fun blocks(events: List<ScreenEvent>, nowMs: Long): List<Block> {
        val sorted = events.filter { it.timeMs <= nowMs }.sortedBy { it.timeMs }
        val offs = mutableListOf<Off>()
        var offAt: ScreenEvent? = null
        for (e in sorted) {
            if (!e.on) {
                if (offAt == null) offAt = e
            } else if (offAt != null) {
                offs += Off(offAt.timeMs, e.timeMs, offAt.steps, e.steps)
                offAt = null
            }
        }
        val blocks = mutableListOf<Block>()
        for (o in offs) {
            val last = blocks.lastOrNull()
            if (last != null && o.start - last.end <= BRIEF_WAKE_MS) {
                last.end = o.end
                last.wakes += 1
                last.stepsKnown = last.stepsKnown && o.stepsStart >= 0 && o.stepsEnd >= 0 && o.stepsStart >= last.stepsEnd
                last.stepsEnd = o.stepsEnd
            } else {
                blocks += Block(o.start, o.end, 0, o.stepsStart, o.stepsEnd, o.stepsStart >= 0 && o.stepsEnd >= 0)
            }
        }
        return blocks
    }

    /**
     * Every rest of at least [minRestMs] that ended in the [lookBackMs] before [nowMs], oldest first.
     * [stepsBetween] gives the steps walked between two times (or -1 if unknown), for screen
     * events that carry no step counts themselves.
     */
    fun rests(
        events: List<ScreenEvent>,
        nowMs: Long,
        lookBackMs: Long = LOOK_BACK_MS,
        minRestMs: Long = MIN_REST_MS,
        stepsBetween: ((Long, Long) -> Long)? = null,
    ): List<Rest> = blocks(events, nowMs).filter { b ->
        b.end - b.start >= minRestMs && b.end >= nowMs - lookBackMs
    }.mapNotNull { b ->
        var steps = if (b.stepsKnown && b.stepsEnd >= b.stepsStart) b.stepsEnd - b.stepsStart else -1L
        if (steps < 0 && stepsBetween != null) steps = stepsBetween(b.start, b.end)
        val hours = (b.end - b.start) / 3_600_000.0
        if (steps >= 0 && steps / hours > CARRIED_STEPS_PER_HOUR) null
        else Rest(b.start, b.end, b.wakes, steps)
    }

    /**
     * Finds the longest rest of at least three hours that ended in the 24 hours before [nowMs].
     * [events] may be in any order and may repeat; the screen is taken to be on at [nowMs].
     */
    fun lastRest(events: List<ScreenEvent>, nowMs: Long, stepsBetween: ((Long, Long) -> Long)? = null): Rest? =
        rests(events, nowMs, stepsBetween = stepsBetween).maxByOrNull { it.endMs - it.startMs }
}
