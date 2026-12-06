package systems.victis.restlife.core

import org.junit.Assert.assertEquals
import org.junit.Test
import systems.victis.restlife.core.StepSamples.Sample

class StepSamplesTest {
    private val h = 3_600_000L
    private val min = 60_000L
    private val base = 1_800_000_000_000L
    private val boot = base - 10 * 24 * h

    @Test fun stepsComeFromTheReadingsJustOutside() {
        val list = listOf(Sample(base - 20 * min, boot, 5000), Sample(base + 3 * h, boot, 5005), Sample(base + 8 * h + 10 * min, boot, 5030))
        assertEquals(30L, StepSamples.stepsBetween(list, base, base + 8 * h))
    }

    @Test fun noReadingCloseEnoughMeansUnknown() {
        val list = listOf(Sample(base - 3 * h, boot, 5000), Sample(base + 8 * h + 10 * min, boot, 5030))
        assertEquals(-1L, StepSamples.stepsBetween(list, base, base + 8 * h))
    }

    @Test fun aRestartInBetweenMeansUnknown() {
        val list = listOf(Sample(base - 10 * min, boot, 5000), Sample(base + 8 * h + 5 * min, base + 2 * h, 40))
        assertEquals(-1L, StepSamples.stepsBetween(list, base, base + 8 * h))
    }

    @Test fun aSmallClockDriftIsTheSameStart() {
        val list = listOf(Sample(base - 10 * min, boot, 5000), Sample(base + 8 * h + 5 * min, boot + 20_000, 5012))
        assertEquals(12L, StepSamples.stepsBetween(list, base, base + 8 * h))
    }

    @Test fun parseSkipsJunkAndSorts() {
        val list = StepSamples.parse("3 0 30\nhello\n1 0 10\n2 0 -5\n\n2 x 4")
        assertEquals(listOf(Sample(1, 0, 10), Sample(3, 0, 30)), list)
        assertEquals("1 0 10\n3 0 30", StepSamples.format(list))
    }

    @Test fun addKeepsOnlyTheNewestAndReplacesTheSameTime() {
        var list = listOf(Sample(base - 4 * 24 * h, boot, 1), Sample(base - h, boot, 2))
        list = StepSamples.add(list, Sample(base, boot, 3), 3 * 24 * h)
        list = StepSamples.add(list, Sample(base, boot, 4), 3 * 24 * h)
        assertEquals(listOf(Sample(base - h, boot, 2), Sample(base, boot, 4)), list)
    }
}
