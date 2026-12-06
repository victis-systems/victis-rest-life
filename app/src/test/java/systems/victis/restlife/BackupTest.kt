package systems.victis.restlife

import java.io.ByteArrayOutputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private fun file(vararg lines: String) = (listOf("victis-restlife-backup 1") + lines).joinToString("\n", postfix = "\n").toByteArray()

    private fun storeWith(vararg values: Pair<String, Any>): Store {
        val prefs = FakePrefs()
        values.forEach { (k, v) -> prefs.map[k] = v }
        return Store(prefs)
    }

    private fun backupOf(store: Store): ByteArray = ByteArrayOutputStream().also { Backup.write(store, it) }.toByteArray()

    @Test fun roundTripKeepsEverything() {
        val store = storeWith(
            "goal_minutes" to 450, "smart_alarm" to true, "bed_start" to 0L,
            Store.RESTS to "1800000000000 1800025200000 0\n1800086400000 1800111600000 1",
            Store.NIGHTS to "1800000000000 0012211", Store.SCREEN_LOG to "1800000000000 0 -1\n1800025200000 1 -1",
        )
        val back = Store(FakePrefs())
        assertTrue(Backup.read(back, backupOf(store).inputStream()))
        assertEquals(store.prefs.all, back.prefs.all)
    }

    @Test fun stepReadingsAndDebugSettingsStayOut() {
        val bytes = backupOf(storeWith("goal_minutes" to 450, Store.STEPS to "1 2 3", "debug_auto_delay" to 8))
        val text = bytes.toString(Charsets.UTF_8)
        assertFalse(text.contains("steps"))
        assertFalse(text.contains("debug_"))
        assertEquals(mapOf<String, Any>("goal_minutes" to 450), Backup.parse(bytes))
        // A hand-edited file that has them still doesn't bring the readings in.
        assertFalse(Backup.parse(file("s\tsteps\t1 2 3"))!!.containsKey(Store.STEPS))
    }

    @Test fun aWordWhereANumberBelongsIsLeftOutAndTheAppStillReadsIt() {
        val back = Store(FakePrefs())
        assertTrue(Backup.read(back, file("s\tgoal_minutes\teight hours", "b\tsmart_alarm\t1", "i\trests\t5", "i\tmin_rest_hours\t4").inputStream()))
        assertFalse(back.prefs.contains("goal_minutes"))
        assertFalse(back.prefs.contains("smart_alarm"))
        assertFalse(back.prefs.contains("rests"))
        assertEquals(480, back.goalMinutes)
        assertEquals(4, back.minRestHours)
        assertEquals(0, back.rests().size)
    }

    @Test fun aFileCutShortIsRefusedAndChangesNothing() {
        val store = storeWith("goal_minutes" to 420, Store.RESTS to "1800000000000 1800025200000 0")
        val whole = backupOf(storeWith("goal_minutes" to 540, Store.RESTS to "1700000000000 1700025200000 0\n1800000000000 1800025200000 1"))
        val cut = whole.copyOf(whole.size - 7)
        assertFalse(Backup.read(store, cut.inputStream()))
        assertEquals(420, store.goalMinutes)
        assertEquals(1, store.rests().size)
    }

    @Test fun aHugeFileIsRefusedWithoutReadingItAll() {
        var served = 0L
        val endless = object : InputStream() {
            override fun read(): Int { served++; return 'a'.code }
            override fun read(b: ByteArray, off: Int, len: Int): Int { java.util.Arrays.fill(b, off, off + len, 'a'.code.toByte()); served += len; return len }
        }
        val store = storeWith("goal_minutes" to 420)
        assertFalse(Backup.read(store, endless))
        assertTrue(served <= Backup.MAX_BYTES + 8192)
        assertEquals(420, store.goalMinutes)
    }

    @Test fun notABackupIsRefused() {
        assertNull(Backup.parse("hello\n".toByteArray()))
        assertNull(Backup.parse(ByteArray(0)))
        assertNull(Backup.parse(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0, 0)))
        // Another Victis app's backup is not a Rest Life one.
        assertNull(Backup.parse("victis-launcher-backup 1\ni\tgoal\t8000\n".toByteArray()))
    }

    @Test fun aByteOrderMarkFromAnEditorIsFine() {
        val withBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + file("i\tgoal_minutes\t450")
        assertEquals(450, Backup.parse(withBom)!!["goal_minutes"])
    }

    @Test fun windowsLineEndingsStillLoad() {
        val crlf = "victis-restlife-backup 1\r\ni\tgoal_minutes\t450\r\ns\trests\t1 2 0\r\n".toByteArray()
        val v = Backup.parse(crlf)!!
        assertEquals(450, v["goal_minutes"])
        assertEquals("1 2 0", v["rests"])
    }

    @Test fun badValuesAreSkippedNotCrashing() {
        val v = Backup.parse(file("i\tgoal_minutes\t99999999999", "l\tbed_start\tsoon", "b\tasked_steps\tmaybe", "x\tgoal_minutes\t1", "\t\t", "s\t\tno key", "ii\tgoal_minutes\t5"))!!
        assertTrue(v.isEmpty())
    }

    @Test fun multiLineHistoryIsEscapedOntoOneLine() {
        val bytes = backupOf(storeWith(Store.RESTS to "1 2 0\n3 4 1", "note" to "back\\slash"))
        val lines = bytes.toString(Charsets.UTF_8).trimEnd('\n').lines()
        assertEquals(3, lines.size)
        val v = Backup.parse(bytes)!!
        assertEquals("1 2 0\n3 4 1", v[Store.RESTS])
        assertEquals("back\\slash", v["note"])
    }

    @Test fun unknownSettingsFromANewerVersionComeThrough() {
        val v = Backup.parse(file("i\tsomething_new\t3"))!!
        assertEquals(3, v["something_new"])
    }
}
