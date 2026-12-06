package systems.victis.restlife

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvTest {
    @Test fun oneRowPerRestInLocalTime() {
        val zone = ZoneId.of("America/Chicago")
        fun at(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant().toEpochMilli()
        val text = Csv.text(listOf(Store.SavedRest(at(5, 23, 15), at(6, 6, 45), false), Store.SavedRest(at(6, 14), at(6, 15, 30), true)), zone)
        assertEquals(
            "start,end,hours,set_by\n2026-12-05 23:15,2026-12-06 06:45,7.50,screen\n2026-12-06 14:00,2026-12-06 15:30,1.50,you\n",
            text,
        )
    }
}
