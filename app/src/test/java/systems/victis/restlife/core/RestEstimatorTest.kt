package systems.victis.restlife.core

import systems.victis.restlife.core.RestEstimator.ScreenEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RestEstimatorTest {
    private val h = 3_600_000L
    private val min = 60_000L
    private val base = 1_800_000_000_000L

    @Test fun findsNightRest() {
        val ev = listOf(ScreenEvent(base, false), ScreenEvent(base + 7 * h, true))
        val r = RestEstimator.lastRest(ev, base + 8 * h)!!
        assertEquals(7 * 60L, r.minutes)
        assertEquals(0, r.briefWakes)
    }

    @Test fun briefWakeDoesNotSplitRest() {
        val ev = listOf(
            ScreenEvent(base, false),
            ScreenEvent(base + 3 * h, true), ScreenEvent(base + 3 * h + 1 * min, false),
            ScreenEvent(base + 7 * h, true),
        )
        val r = RestEstimator.lastRest(ev, base + 8 * h)!!
        assertEquals(7 * 60L, r.minutes)
        assertEquals(1, r.briefWakes)
    }

    @Test fun longWakeSplitsAndLongestWins() {
        val ev = listOf(
            ScreenEvent(base, false), ScreenEvent(base + 4 * h, true),
            ScreenEvent(base + 4 * h + 30 * min, false), ScreenEvent(base + 7 * h + 30 * min, true),
        )
        val r = RestEstimator.lastRest(ev, base + 8 * h)!!
        assertEquals(base, r.startMs)
        assertEquals(4 * 60L, r.minutes)
    }

    @Test fun shortStretchIsNotRest() {
        val ev = listOf(ScreenEvent(base, false), ScreenEvent(base + 2 * h, true))
        assertNull(RestEstimator.lastRest(ev, base + 3 * h))
    }

    @Test fun carriedPhoneIsNotRest() {
        val ev = listOf(ScreenEvent(base, false, 1000), ScreenEvent(base + 5 * h, true, 6000))
        assertNull(RestEstimator.lastRest(ev, base + 6 * h))
    }

    @Test fun fewStepsStillRest() {
        val ev = listOf(ScreenEvent(base, false, 1000), ScreenEvent(base + 8 * h, true, 1040))
        val r = RestEstimator.lastRest(ev, base + 9 * h)
        assertNotNull(r)
        assertEquals(40, r!!.stepsDuring)
    }

    @Test fun daytimeRestForNightShift() {
        val noon = base + 12 * h
        val ev = listOf(ScreenEvent(noon, false), ScreenEvent(noon + 6 * h, true))
        assertEquals(360L, RestEstimator.lastRest(ev, noon + 7 * h)!!.minutes)
    }

    @Test fun oldRestIgnored() {
        val ev = listOf(ScreenEvent(base, false), ScreenEvent(base + 7 * h, true))
        assertNull(RestEstimator.lastRest(ev, base + 40 * h))
    }

    @Test fun repeatsAndOrderDoNotMatter() {
        val ev = listOf(
            ScreenEvent(base + 7 * h, true), ScreenEvent(base, false), ScreenEvent(base + 10 * min, false),
        )
        assertEquals(7 * 60L, RestEstimator.lastRest(ev, base + 8 * h)!!.minutes)
    }

    @Test fun stillOffNowIsNotCountedYet() {
        val ev = listOf(ScreenEvent(base, false))
        assertNull(RestEstimator.lastRest(ev, base + 8 * h))
    }

    @Test fun everyRestOfTheWeekIsFoundOldestFirst() {
        val day = 24 * h
        val ev = (0 until 7).flatMap { d -> listOf(ScreenEvent(base + d * day, false), ScreenEvent(base + d * day + 7 * h, true)) } +
            listOf(ScreenEvent(base + 3 * day + 13 * h, false), ScreenEvent(base + 3 * day + 14 * h + 30 * min, true)) // a nap
        val all = RestEstimator.rests(ev, base + 6 * day + 8 * h, lookBackMs = 7 * day)
        assertEquals(7, all.size)
        assertEquals(base, all.first().startMs)
        val withNaps = RestEstimator.rests(ev, base + 6 * day + 8 * h, lookBackMs = 7 * day, minRestMs = 90 * min)
        assertEquals(8, withNaps.size)
    }

    @Test fun stepsFromReadingsAroundTheRestCatchACarriedPhone() {
        val ev = listOf(ScreenEvent(base, false), ScreenEvent(base + 5 * h, true))
        assertNull(RestEstimator.lastRest(ev, base + 6 * h) { _, _ -> 4000 })
        assertEquals(30L, RestEstimator.lastRest(ev, base + 6 * h) { _, _ -> 30 }!!.stepsDuring)
        // Unknown steps: still a rest.
        assertEquals(-1L, RestEstimator.lastRest(ev, base + 6 * h) { _, _ -> -1 }!!.stepsDuring)
    }
}
