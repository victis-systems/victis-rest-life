package systems.victis.restlife

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import systems.victis.restlife.core.RestEstimator.ScreenEvent
import systems.victis.restlife.core.StepSamples

class StoreTest {
    private val now = 1_800_000_000_000L
    private val h = 3_600_000L

    private fun store(vararg values: Pair<String, Any>): Store {
        val prefs = FakePrefs()
        values.forEach { (k, v) -> prefs.map[k] = v }
        return Store(prefs)
    }

    @Test fun valuesOfTheWrongTypeFallBackInsteadOfCrashing() {
        val s = store(
            "goal_minutes" to "lots", "min_rest_hours" to 1.5f, "bed_start" to 5, "asked_steps" to "no",
            "screen.log" to true, "rests" to 7, "nights" to 7L, "steps" to 3, "not_rests" to false,
            "wake_hour" to "seven", "alarm_sound" to "yes", "auto_from" to 2L,
        )
        assertEquals(480, s.goalMinutes)
        assertEquals(3, s.minRestHours)
        assertEquals(0L, s.bedStartMs)
        assertFalse(s.askedSteps)
        assertEquals(0, s.screenLog().size)
        assertEquals(0, s.rests().size)
        assertEquals(0, s.nights().size)
        assertEquals(0, s.steps().size)
        assertEquals(0, s.notRests().size)
        assertEquals(7, s.wakeHour)
        assertTrue(s.alarmSound)
        assertEquals(21, s.autoFromHour)
    }

    @Test fun numbersOutOfRangeAreKeptInRange() {
        val s = store("goal_minutes" to 0, "min_rest_hours" to 40, "wake_hour" to 99, "alarm_window" to 500, "auto_to" to -3)
        assertEquals(240, s.goalMinutes)
        assertEquals(6, s.minRestHours)
        assertEquals(23, s.wakeHour)
        assertEquals(60, s.alarmWindowMin)
        assertEquals(0, s.autoToHour)
    }

    @Test fun aRestThatEndsBeforeItStartsIsIgnored() {
        val s = store("rests" to "${now - 2 * h} ${now - 8 * h} 0\n${now - 9 * h} ${now - h} 0")
        assertEquals(1, s.rests().size)
        assertEquals(now - h, s.newestRest(now)!!.endMs)
    }

    @Test fun aRestSavedWhileTheClockWasAheadDoesNotHideNewerOnes() {
        val s = store("rests" to "${now + 30 * 24 * h} ${now + 30 * 24 * h + 7 * h} 0\n${now - 9 * h} ${now - h} 0")
        assertEquals(now - h, s.newestRest(now)!!.endMs)
    }

    @Test fun noRestInTheLastDay() {
        val s = store("rests" to "${now - 40 * h} ${now - 33 * h} 1")
        assertNull(s.newestRest(now))
    }

    @Test fun aRestYouSetIsNeverReplacedByOneWorkedOut() {
        val s = store()
        s.saveRest(now - 8 * h, now - h, edited = true)
        s.saveRest(now - 9 * h, now - 30 * 60_000, edited = false)
        assertEquals(listOf(Store.SavedRest(now - 8 * h, now - h, true)), s.rests())
    }

    @Test fun aRestYouSetReplacesWhatItOverlaps() {
        val s = store()
        s.saveRest(now - 9 * h, now - 2 * h, edited = false)
        s.saveRest(now - 30 * h, now - 24 * h, edited = false)
        s.saveRest(now - 8 * h, now - h, edited = true)
        assertEquals(2, s.rests().size)
        assertEquals(Store.SavedRest(now - 8 * h, now - h, true), s.rests().last())
    }

    @Test fun aLongerWorkedOutRestReplacesTheShorterOne() {
        // At 3 AM the first part of the night is found; by morning the whole night is.
        val s = store()
        s.saveRest(now - 8 * h, now - 4 * h, edited = false)
        s.saveRest(now - 8 * h, now - h, edited = false)
        assertEquals(listOf(Store.SavedRest(now - 8 * h, now - h, false)), s.rests())
    }

    @Test fun aDeletedRestIsNotFoundAgain() {
        val s = store()
        s.saveRest(now - 8 * h, now - h, edited = false)
        s.deleteRest(now - 8 * h)
        assertEquals(0, s.rests().size)
        s.saveRest(now - 8 * h, now - h, edited = false)
        assertEquals(0, s.rests().size)
        // But the person can still add it back themselves.
        s.saveRest(now - 8 * h, now - h, edited = true)
        assertEquals(1, s.rests().size)
    }

    @Test fun onlyTheNewestRestsAreKept() {
        val s = store()
        for (i in 1..(Store.KEEP_RESTS + 10)) s.saveRest(now + i * 24 * h, now + i * 24 * h + 7 * h, edited = false)
        assertEquals(Store.KEEP_RESTS, s.rests().size)
        assertEquals(now + (Store.KEEP_RESTS + 10) * 24 * h, s.rests().last().startMs)
    }

    @Test fun screenEventsSeenTwiceAreKeptOnceAndOldOnesDrop() {
        val s = store()
        s.addScreenEvents(listOf(ScreenEvent(now - 8 * h, false), ScreenEvent(now - h, true)), now)
        s.addScreenEvents(listOf(ScreenEvent(now - 8 * h + 2_000, false), ScreenEvent(now - 9 * 24 * h, false)), now)
        val log = s.screenLog()
        assertEquals(2, log.size)
        assertFalse(log[0].on)
        assertTrue(log[1].on)
    }

    @Test fun stepReadingsKeepThreeDays() {
        val s = store()
        s.addStepSample(StepSamples.Sample(now - 4 * 24 * h, 0, 10))
        s.addStepSample(StepSamples.Sample(now, 0, 500))
        assertEquals(listOf(StepSamples.Sample(now, 0, 500)), s.steps())
    }

    @Test fun nightsKeepTheNewest() {
        val s = store()
        for (i in 1..(Store.KEEP_NIGHTS + 5)) s.saveNight(now + i, "0120")
        s.saveNight(now + 1_000, "")
        assertEquals(Store.KEEP_NIGHTS, s.nights().size)
        assertEquals(now + Store.KEEP_NIGHTS + 5, s.nights().last().first)
    }
}
