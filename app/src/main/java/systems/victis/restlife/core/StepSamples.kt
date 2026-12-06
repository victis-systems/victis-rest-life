package systems.victis.restlife.core

/**
 * Step counter readings taken now and then (when the app opens, and by the background check about
 * every 15 minutes). Rest Life isn't a home screen, so it can't read the counter at the exact moment
 * the screen goes off. Instead the steps during a rest come from the readings just before it began
 * and just after it ended.
 *
 * The counter starts again from 0 when the phone restarts, so each reading keeps the time the phone
 * started, and two readings from different starts are never compared.
 */
object StepSamples {
    /** One reading: wall time, the time the phone last started, and the raw counter. */
    data class Sample(val timeMs: Long, val bootMs: Long, val count: Long)

    /** A reading this far outside the rest is too far away to say anything about it. */
    const val MAX_GAP_MS = 90 * 60_000L
    /** Two boot times this close are the same start (the clock drifts a little). */
    private const val SAME_BOOT_MS = 60_000L

    fun parse(text: String): List<Sample> = text.lineSequence().mapNotNull { line ->
        val p = line.trim().split(' ')
        if (p.size < 3) null else {
            val t = p[0].toLongOrNull(); val b = p[1].toLongOrNull(); val c = p[2].toLongOrNull()
            if (t == null || b == null || c == null || c < 0) null else Sample(t, b, c)
        }
    }.sortedBy { it.timeMs }.toList()

    fun format(list: List<Sample>): String = list.joinToString("\n") { "${it.timeMs} ${it.bootMs} ${it.count}" }

    /** Adds a reading and keeps only the newest [keepMs]. */
    fun add(list: List<Sample>, s: Sample, keepMs: Long): List<Sample> =
        (list.filter { it.timeMs >= s.timeMs - keepMs && it.timeMs != s.timeMs } + s).sortedBy { it.timeMs }

    /**
     * Steps walked between [startMs] and [endMs], or -1 when there's no reading close enough on both
     * sides from the same phone start. The answer can include a few steps just outside the rest
     * (walking to bed), which is why the carried test allows 150 steps an hour.
     */
    fun stepsBetween(list: List<Sample>, startMs: Long, endMs: Long): Long {
        val before = list.lastOrNull { it.timeMs <= startMs && startMs - it.timeMs <= MAX_GAP_MS } ?: return -1
        val after = list.firstOrNull { it.timeMs >= endMs && it.timeMs - endMs <= MAX_GAP_MS } ?: return -1
        if (kotlin.math.abs(before.bootMs - after.bootMs) > SAME_BOOT_MS) return -1
        if (after.count < before.count) return -1
        return after.count - before.count
    }
}
