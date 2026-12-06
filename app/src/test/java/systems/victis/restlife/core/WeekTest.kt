package systems.victis.restlife.core

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test
import systems.victis.restlife.core.Week.Span

class WeekTest {
    private val zone = ZoneId.of("America/Chicago")
    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test fun averageAndShortOverTheWeek() {
        // Nights from the 1st to the 6th, ending each morning: 7, 8, 6, 7, 8, 6 hours.
        val hours = listOf(7, 8, 6, 7, 8, 6)
        val rests = hours.mapIndexed { i, hrs -> Span(at(i + 1, 23) , at(i + 1, 23) + hrs * 3_600_000L) }
        val s = Week.summary(rests, at(7, 12), zone, 8 * 60)
        assertEquals(6, s.daysWithRest)
        assertEquals(7 * 60, s.averageMinutes)
        assertEquals((1 + 0 + 2 + 1 + 0 + 2) * 60, s.shortMinutes)
        assertEquals(0, s.bedtimeSpreadMinutes)
    }

    @Test fun aNapAddsToTheDayButDoesNotMoveBedtime() {
        val rests = listOf(
            Span(at(1, 23), at(2, 6)), Span(at(2, 14), at(2, 15)),
            Span(at(2, 23), at(3, 6)), Span(at(3, 23), at(4, 6)),
        )
        val s = Week.summary(rests, at(4, 12), zone, 8 * 60)
        assertEquals(3, s.daysWithRest)
        assertEquals((8 * 60 + 7 * 60 + 7 * 60) / 3, s.averageMinutes)
        assertEquals(0, s.bedtimeSpreadMinutes)
    }

    @Test fun bedtimesEitherSideOfMidnightAreClose() {
        val rests = listOf(Span(at(1, 23), at(2, 7)), Span(at(3, 1), at(3, 8)), Span(at(4, 0), at(4, 7)))
        val s = Week.summary(rests, at(4, 12), zone, 8 * 60)
        // 11 PM, 1 AM and midnight: about 49 minutes either way, not 11 hours.
        assertEquals(49, s.bedtimeSpreadMinutes)
    }

    @Test fun nightShiftBedtimesWork() {
        val rests = listOf(Span(at(1, 8), at(1, 15)), Span(at(2, 9), at(2, 16)), Span(at(3, 7), at(3, 14)))
        assertEquals(49, Week.summary(rests, at(3, 20), zone, 7 * 60).bedtimeSpreadMinutes)
    }

    @Test fun fewerThanThreeRestsGiveNoSpreadAndOldOnesDropOut() {
        val s = Week.summary(listOf(Span(at(1, 23), at(2, 7)), Span(at(10, 23), at(11, 6))), at(14, 12), zone, 8 * 60)
        assertEquals(1, s.daysWithRest)
        assertEquals(-1, s.bedtimeSpreadMinutes)
    }

    @Test fun anEmptyWeek() {
        assertEquals(Week.Summary(0, 0, -1, 0), Week.summary(emptyList(), at(7, 12), zone, 480))
    }
}
