package systems.victis.restlife

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import systems.victis.restlife.core.RestEstimator
import systems.victis.restlife.core.RestEstimator.ScreenEvent
import systems.victis.restlife.core.StepSamples

/**
 * Where rests come from. Rest Life isn't the home screen, so it isn't running when the screen goes
 * off. Instead Android's own usage record (Usage access, which the person turns on once) says when
 * the screen went off and on. Android keeps that record for only a few days, so each look copies
 * the screen events into Rest Life's own log, and the rests found are saved.
 */
object Rest {

    data class Shown(val startMs: Long, val endMs: Long, val edited: Boolean, val briefWakes: Int) {
        val minutes: Long get() = (endMs - startMs) / 60_000
    }

    /** How far back each look reads Android's record. */
    private const val READ_BACK_MS = 3L * 24 * 3_600_000

    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = try {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } catch (_: RuntimeException) { return false }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Screen events from the phone's own usage record, if allowed. No step counts in these. */
    fun systemEvents(context: Context, fromMs: Long, toMs: Long): List<ScreenEvent> {
        if (!hasUsageAccess(context)) return emptyList()
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val out = mutableListOf<ScreenEvent>()
        val events = try { usm.queryEvents(fromMs, toMs) } catch (_: RuntimeException) { return emptyList() } ?: return emptyList()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> out += ScreenEvent(e.timeStamp, true)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN -> out += ScreenEvent(e.timeStamp, false)
                // After a restart the screen comes on; a shutdown with no "off" before it still ends the stretch.
                UsageEvents.Event.DEVICE_STARTUP -> out += ScreenEvent(e.timeStamp, true)
            }
        }
        return out
    }

    /**
     * Copies new screen events into the log, works out the rests of the last week and saves the new
     * ones. Safe to call often. Returns the rests found this time.
     */
    fun refresh(context: Context, nowMs: Long = System.currentTimeMillis()): List<RestEstimator.Rest> {
        val store = Store(context)
        store.addScreenEvents(systemEvents(context, nowMs - READ_BACK_MS, nowMs), nowMs)
        val samples = store.steps()
        val found = RestEstimator.rests(
            store.screenLog(), nowMs,
            lookBackMs = Store.KEEP_SCREEN_MS,
            minRestMs = store.minRestHours * 3_600_000L,
            stepsBetween = { a, b -> StepSamples.stepsBetween(samples, a, b) },
        )
        for (r in found) store.saveRest(r.startMs, r.endMs, edited = false)
        return found
    }

    /** What to show at the top: the newest rest that ended in the last day. */
    fun latest(context: Context, nowMs: Long = System.currentTimeMillis()): Shown? {
        val found = refresh(context, nowMs)
        val newest = Store(context).newestRest(nowMs) ?: return null
        val wakes = if (newest.edited) 0 else found.firstOrNull { it.startMs == newest.startMs }?.briefWakes ?: 0
        return Shown(newest.startMs, newest.endMs, newest.edited, wakes)
    }
}
