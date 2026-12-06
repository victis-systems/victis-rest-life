package systems.victis.restlife

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.io.File
import java.time.LocalTime
import systems.victis.restlife.core.RestEstimator.ScreenEvent

/**
 * Emulator test hook (debug builds only). Results come back as the broadcast's data.
 *
 *   adb shell am broadcast -a systems.victis.restlife.debug.SCREEN -n systems.victis.restlife/.DebugReceiver --ez on false --el time <ms>
 *       (one screen on/off event in Rest Life's own log, as if Android's usage record had it)
 *   ... debug.STEPS --el count 1200 [--el time <ms>] [--el boot <ms>]   one step counter reading
 *   ... debug.REFRESH                                   works out rests now; answers "rests <n> saved <m>"
 *   ... debug.CLEAR                                     wipes everything
 *   ... debug.BACKUP                                    saves a backup, wipes, loads it back; answers "ok" if nothing changed
 *   ... debug.ALARM --el at <ms> --ei window <min>      tonight's gentle alarm (--ez on false turns it off)
 *   ... debug.AUTOBED --ei delay <s>                    auto bed on, hours around now, checks <s> seconds apart
 *   ... debug.AUTOBED_HOURS_OUT                         auto bed hours moved away from now
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val now = System.currentTimeMillis()
        val time = intent.getLongExtra("time", now)
        when (intent.action) {
            "systems.victis.restlife.debug.SCREEN" ->
                Store(context).addScreenEvents(listOf(ScreenEvent(time, intent.getBooleanExtra("on", true))), now)
            "systems.victis.restlife.debug.STEPS" ->
                StepReader.record(context, intent.getLongExtra("count", 0), time, intent.getLongExtra("boot", StepReader.bootTimeMs()))
            "systems.victis.restlife.debug.REFRESH" -> {
                val found = Rest.refresh(context, now)
                Live.refresh()
                resultData = "rests ${found.size} saved ${Store(context).rests().size}"
                return
            }
            "systems.victis.restlife.debug.CLEAR" ->
                context.getSharedPreferences(Store.FILE, Context.MODE_PRIVATE).edit().clear().commit()
            "systems.victis.restlife.debug.BACKUP" -> { resultData = backupRoundTrip(context); return }
            "systems.victis.restlife.debug.ALARM" -> {
                val store = Store(context)
                store.smartAlarm = intent.getBooleanExtra("on", true)
                store.alarmWindowMin = intent.getIntExtra("window", 30)
                store.alarmAtMs = intent.getLongExtra("at", now + 30 * 60_000L)
                store.snoozeUntilMs = 0
                store.wokeAtMs = 0
                store.wokeEarlyMin = 0
                if (BedService.running) context.startService(Intent(context, BedService::class.java).setAction(BedService.ACTION_RESCHEDULE))
            }
            "systems.victis.restlife.debug.AUTOBED" -> {
                val store = Store(context)
                val hour = LocalTime.now().hour
                store.autoFromHour = (hour + 23) % 24
                store.autoToHour = (hour + 2) % 24
                store.prefs.edit().putInt("debug_auto_delay", intent.getIntExtra("delay", 8)).commit()
                store.autoBed = true
                AutoBedCheck.arm(context)
            }
            "systems.victis.restlife.debug.AUTOBED_HOURS_OUT" -> {
                val store = Store(context)
                val hour = LocalTime.now().hour
                store.autoFromHour = (hour + 3) % 24
                store.autoToHour = (hour + 5) % 24
            }
        }
        Live.refresh()
        resultData = "ok"
    }

    private fun backupRoundTrip(context: Context): String {
        val store = Store(context)
        // Step readings and debug settings are left out of a backup on purpose.
        val before = HashMap<String, Any?>(store.prefs.all).apply {
            remove(Store.STEPS); keys.removeAll { it.startsWith("debug_") }
        }
        if (before.isEmpty()) return "nothing to back up"
        val file = File(context.cacheDir, "backup-test.txt")
        file.outputStream().use { Backup.write(store, it) }
        val all = HashMap<String, Any?>(store.prefs.all)
        // A file that isn't a backup must be refused and change nothing.
        if (Backup.read(store, "not a backup\n".byteInputStream())) return "accepted a file that is not a backup"
        if (HashMap(store.prefs.all) != all) return "a refused file changed the data"
        store.prefs.edit().clear().commit()
        if (store.prefs.all.isNotEmpty()) return "wipe failed"
        if (!file.inputStream().use { Backup.read(store, it) }) return "refused its own backup"
        val after = HashMap(store.prefs.all)
        file.delete()
        if (after != before) {
            val diff = (before.keys + after.keys).filter { before[it] != after[it] }
            return "changed after loading: " + diff.joinToString(",")
        }
        Live.refresh()
        return "ok ${before.size} settings"
    }
}
