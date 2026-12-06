package systems.victis.restlife

import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The rests as a spreadsheet file: one row each, times in the phone's own time zone. */
object Csv {
    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun text(rests: List<Store.SavedRest>, zone: ZoneId): String {
        val sb = StringBuilder("start,end,hours,set_by\n")
        for (r in rests) {
            sb.append(TIME.format(Instant.ofEpochMilli(r.startMs).atZone(zone))).append(',')
                .append(TIME.format(Instant.ofEpochMilli(r.endMs).atZone(zone))).append(',')
                .append(String.format(java.util.Locale.ROOT, "%.2f", r.minutes / 60.0)).append(',')
                .append(if (r.edited) "you" else "screen").append('\n')
        }
        return sb.toString()
    }

    fun write(store: Store, out: OutputStream, zone: ZoneId) {
        out.write(text(store.rests(), zone).toByteArray(Charsets.UTF_8))
    }
}
