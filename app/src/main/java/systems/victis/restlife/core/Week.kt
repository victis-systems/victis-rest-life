package systems.victis.restlife.core

import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The week in a few plain numbers, worked out on the phone: the average rest, how steady the time
 * you lay down was, and how far short of your goal the week fell. No scores and no grades.
 */
object Week {
    data class Span(val startMs: Long, val endMs: Long) {
        val minutes: Long get() = (endMs - startMs) / 60_000
    }

    data class Summary(
        /** Days in the week that had a rest. */
        val daysWithRest: Int,
        /** Average rest on those days, in minutes. 0 when none. */
        val averageMinutes: Int,
        /** How far the time you lay down moved around, give or take, in minutes. -1 with fewer than 3 rests. */
        val bedtimeSpreadMinutes: Int,
        /** Minutes short of the goal over the days that had a rest. Never below 0. */
        val shortMinutes: Int,
    )

    /** Minutes of rest that ended on each day, keyed by day. */
    fun minutesByDay(rests: List<Span>, zone: ZoneId): Map<String, Long> {
        val out = HashMap<String, Long>()
        for (r in rests) {
            val k = Days.key(r.endMs, zone)
            out[k] = (out[k] ?: 0L) + r.minutes
        }
        return out
    }

    /**
     * The minute of the day a rest began, counted from noon, so 11 PM and 1 AM are two hours apart
     * rather than 22. Day sleepers (night shift) still work: their bedtimes cluster around the morning.
     */
    fun minuteFromNoon(ms: Long, zone: ZoneId): Int {
        val t = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()
        return ((t.hour * 60 + t.minute) - 12 * 60 + 24 * 60) % (24 * 60)
    }

    /**
     * The spread of bedtimes as a standard deviation, in minutes. Times are put on a circle so a
     * day sleeper's 7 AM and 9 AM are as close as a night sleeper's 11 PM and 1 AM.
     */
    fun spreadMinutes(startsMs: List<Long>, zone: ZoneId): Int {
        if (startsMs.size < 3) return -1
        val day = 24 * 60.0
        var sx = 0.0; var sy = 0.0
        val angles = startsMs.map { val m = minuteFromNoon(it, zone); m / day * 2 * Math.PI }
        for (a in angles) { sx += Math.cos(a); sy += Math.sin(a) }
        val mean = Math.atan2(sy, sx)
        var sum = 0.0
        for (a in angles) {
            var d = abs(a - mean) % (2 * Math.PI)
            if (d > Math.PI) d = 2 * Math.PI - d
            val minutes = d / (2 * Math.PI) * day
            sum += minutes * minutes
        }
        return sqrt(sum / angles.size).roundToInt()
    }

    /** The last 7 days ending on [nowMs]'s day. Rests the person set and rests worked out count the same. */
    fun summary(rests: List<Span>, nowMs: Long, zone: ZoneId, goalMinutes: Int): Summary {
        val days = Days.lastDays(nowMs, zone, 7).toSet()
        val inWeek = rests.filter { Days.key(it.endMs, zone) in days && it.endMs > it.startMs }
        val byDay = minutesByDay(inWeek, zone)
        val n = byDay.size
        val avg = if (n == 0) 0 else (byDay.values.sum() / n).toInt()
        // The longest rest of each day stands for that day's bedtime (a nap doesn't move it).
        val mains = inWeek.groupBy { Days.key(it.endMs, zone) }.values.map { list -> list.maxByOrNull { it.minutes }!!.startMs }
        val short = byDay.values.sumOf { (goalMinutes - it).coerceAtLeast(0) }.toInt()
        return Summary(n, avg, spreadMinutes(mains, zone), short)
    }
}
