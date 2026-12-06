package systems.victis.restlife

import android.content.Context
import android.content.SharedPreferences
import systems.victis.restlife.core.RestEstimator
import systems.victis.restlife.core.RestEstimator.ScreenEvent
import systems.victis.restlife.core.SmartAlarm
import systems.victis.restlife.core.StepSamples

/**
 * Everything Rest Life keeps, in one private file on the phone.
 * Nothing here ever leaves the phone unless the person saves a backup file.
 */
class Store(val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    companion object {
        const val FILE = "restlife"
        const val SCREEN_LOG = "screen.log"
        const val STEPS = "steps"
        const val RESTS = "rests"
        const val NIGHTS = "nights"
        const val NOT_RESTS = "not_rests"
        /** Android keeps its own screen record for only a few days, so Rest Life keeps a copy for a week. */
        const val KEEP_SCREEN_MS = 7L * 24 * 3_600_000
        const val KEEP_STEPS_MS = 3L * 24 * 3_600_000
        const val KEEP_NIGHTS = 60
        const val KEEP_RESTS = 120

        /**
         * The type of every value the app keeps: 'i' Int, 'l' Long, 'b' Boolean, 's' String.
         * A backup is checked against this, so a damaged or hand-edited file can't put a word where
         * a number belongs. The computer version keeps the same list.
         */
        val TYPES: Map<String, Char> = mapOf(
            "goal_minutes" to 'i', "min_rest_hours" to 'i', "bed_start" to 'l', "asked_steps" to 'b', "welcomed" to 'b',
            "smart_alarm" to 'b', "wake_hour" to 'i', "wake_minute" to 'i', "alarm_window" to 'i', "alarm_at" to 'l',
            "alarm_sound" to 'b', "snooze_until" to 'l', "woke_at" to 'l', "woke_early" to 'i',
            "auto_bed" to 'b', "auto_from" to 'i', "auto_to" to 'i', "bed_auto" to 'b', "auto_armed" to 'l',
            "debug_auto_delay" to 'i',
            SCREEN_LOG to 's', STEPS to 's', RESTS to 's', NIGHTS to 's', NOT_RESTS to 's',
        )
    }

    // A value of the wrong type (a damaged file, or one put there by an older backup) makes
    // SharedPreferences throw ClassCastException. Read through these and fall back to the default instead.
    private fun int(key: String, def: Int): Int = try { prefs.getInt(key, def) } catch (_: ClassCastException) { def }
    private fun long(key: String, def: Long): Long = try { prefs.getLong(key, def) } catch (_: ClassCastException) { def }
    fun bool(key: String, def: Boolean = false): Boolean = try { prefs.getBoolean(key, def) } catch (_: ClassCastException) { def }
    private fun str(key: String): String = try { prefs.getString(key, null) ?: "" } catch (_: ClassCastException) { "" }

    // ---- Settings ----
    /** How much rest a day the person aims for. */
    var goalMinutes: Int
        get() = int("goal_minutes", 8 * 60).coerceIn(4 * 60, 12 * 60)
        set(v) = prefs.edit().putInt("goal_minutes", v.coerceIn(4 * 60, 12 * 60)).apply()
    /** The shortest screen-off stretch that counts as a rest. */
    var minRestHours: Int
        get() = int("min_rest_hours", 3).coerceIn(2, 6)
        set(v) = prefs.edit().putInt("min_rest_hours", v.coerceIn(2, 6)).apply()
    var bedStartMs: Long
        get() = long("bed_start", 0)
        set(v) = prefs.edit().putLong("bed_start", v).apply()
    var askedSteps: Boolean
        get() = bool("asked_steps")
        set(v) = prefs.edit().putBoolean("asked_steps", v).apply()
    /** The first screen (what Rest Life does and doesn't do) has been seen. */
    var welcomed: Boolean
        get() = bool("welcomed")
        set(v) = prefs.edit().putBoolean("welcomed", v).apply()

    // ---- Smart alarm ----
    var smartAlarm: Boolean
        get() = bool("smart_alarm")
        set(v) = prefs.edit().putBoolean("smart_alarm", v).apply()
    var wakeHour: Int
        get() = int("wake_hour", 7).coerceIn(0, 23)
        set(v) = prefs.edit().putInt("wake_hour", v.coerceIn(0, 23)).apply()
    var wakeMinute: Int
        get() = int("wake_minute", 0).coerceIn(0, 59)
        set(v) = prefs.edit().putInt("wake_minute", v.coerceIn(0, 59)).apply()
    /** How many minutes before the wake time the alarm may wake you if you're moving. */
    var alarmWindowMin: Int
        get() = int("alarm_window", 30).coerceIn(0, SmartAlarm.MAX_WINDOW_MIN)
        set(v) = prefs.edit().putInt("alarm_window", v.coerceIn(0, SmartAlarm.MAX_WINDOW_MIN)).apply()
    /** The alarm plays a soft rising chime as well as buzzing. */
    var alarmSound: Boolean
        get() = bool("alarm_sound", true)
        set(v) = prefs.edit().putBoolean("alarm_sound", v).apply()
    /** Tonight's wake time, set when bed mode starts with the smart alarm on. 0 when none. */
    var alarmAtMs: Long
        get() = long("alarm_at", 0)
        set(v) = prefs.edit().putLong("alarm_at", v).apply()
    var snoozeUntilMs: Long
        get() = long("snooze_until", 0)
        set(v) = prefs.edit().putLong("snooze_until", v).apply()
    /** When the smart alarm last woke you, and how many minutes before the wake time. */
    var wokeAtMs: Long
        get() = long("woke_at", 0)
        set(v) = prefs.edit().putLong("woke_at", v).apply()
    var wokeEarlyMin: Int
        get() = int("woke_early", 0).coerceAtLeast(0)
        set(v) = prefs.edit().putInt("woke_early", v).apply()

    // ---- Bed mode on its own ----
    var autoBed: Boolean
        get() = bool("auto_bed")
        set(v) = prefs.edit().putBoolean("auto_bed", v).apply()
    var autoFromHour: Int
        get() = int("auto_from", 21).coerceIn(0, 23)
        set(v) = prefs.edit().putInt("auto_from", v.coerceIn(0, 23)).apply()
    var autoToHour: Int
        get() = int("auto_to", 5).coerceIn(0, 23)
        set(v) = prefs.edit().putInt("auto_to", v.coerceIn(0, 23)).apply()
    /** True while tonight's bed mode was started on its own. */
    var bedAuto: Boolean
        get() = bool("bed_auto")
        set(v) = prefs.edit().putBoolean("bed_auto", v).apply()
    /** When the signs were first seen tonight (bed mode starts from here). 0 when not waiting. */
    var autoArmedMs: Long
        get() = long("auto_armed", 0)
        set(v) = prefs.edit().putLong("auto_armed", v).apply()

    // ---- Screen on/off log: "time on steps" per line, a copy of Android's own record ----
    fun screenLog(): List<ScreenEvent> =
        str(SCREEN_LOG).lineSequence().mapNotNull { line ->
            val p = line.split(' ')
            if (p.size < 3) null else try {
                ScreenEvent(p[0].toLong(), p[1] == "1", p[2].toLong())
            } catch (_: NumberFormatException) { null }
        }.toList()

    /**
     * Adds screen events, keeping the newest week. An event of the same kind within 10 seconds of
     * one already kept is the same event seen twice.
     */
    fun addScreenEvents(events: List<ScreenEvent>, nowMs: Long) {
        if (events.isEmpty()) return
        val keep = screenLog().toMutableList()
        for (e in events) {
            if (keep.none { it.on == e.on && kotlin.math.abs(it.timeMs - e.timeMs) < 10_000 }) keep += e
        }
        val list = keep.filter { it.timeMs >= nowMs - KEEP_SCREEN_MS && it.timeMs <= nowMs + 60_000 }.sortedBy { it.timeMs }
        prefs.edit().putString(SCREEN_LOG, list.joinToString("\n") { "${it.timeMs} ${if (it.on) 1 else 0} ${it.steps}" }).apply()
    }

    // ---- Step counter readings ----
    fun steps(): List<StepSamples.Sample> = StepSamples.parse(str(STEPS))

    fun addStepSample(s: StepSamples.Sample) {
        prefs.edit().putString(STEPS, StepSamples.format(StepSamples.add(steps(), s, KEEP_STEPS_MS))).apply()
    }

    // ---- Rests: "start end edited" per line, oldest first. edited=1 when the person set the times. ----
    data class SavedRest(val startMs: Long, val endMs: Long, val edited: Boolean) {
        val minutes: Long get() = (endMs - startMs) / 60_000
    }

    fun rests(): List<SavedRest> =
        str(RESTS).lineSequence().mapNotNull { line ->
            val p = line.split(' ')
            if (p.size < 2) null else try {
                SavedRest(p[0].toLong(), p[1].toLong(), p.getOrNull(2) == "1")
            } catch (_: NumberFormatException) { null }
        }.filter { it.endMs > it.startMs }.toList()

    /**
     * The rest to show: the newest that ended in the last day. One that ends after [nowMs] was saved
     * while the clock was set ahead; it would otherwise stay on show, hiding every newer rest.
     */
    fun newestRest(nowMs: Long): SavedRest? =
        rests().filter { it.endMs >= nowMs - RestEstimator.LOOK_BACK_MS && it.endMs <= nowMs }.maxByOrNull { it.endMs }

    /**
     * Saves a rest. One the person set replaces anything it overlaps. One the
     * app worked out never replaces one the person set.
     */
    fun saveRest(startMs: Long, endMs: Long, edited: Boolean) {
        if (endMs <= startMs) return
        val all = rests()
        val overlapping = all.filter { it.startMs < endMs && it.endMs > startMs }
        if (!edited && overlapping.any { it.edited }) return
        if (!edited && notRests().any { it.first < endMs && it.second > startMs }) return
        val list = (all - overlapping.toSet()).toMutableList()
        list += SavedRest(startMs, endMs, edited)
        list.sortBy { it.startMs }
        prefs.edit().putString(RESTS, list.takeLast(KEEP_RESTS).joinToString("\n") {
            "${it.startMs} ${it.endMs} ${if (it.edited) 1 else 0}"
        }).apply()
    }

    /** Stretches the person said weren't rests: "start end" per line. The app won't add them back. */
    fun notRests(): List<Pair<Long, Long>> =
        str(NOT_RESTS).lineSequence().mapNotNull { line ->
            val p = line.split(' ')
            if (p.size < 2) null else { val a = p[0].toLongOrNull(); val b = p[1].toLongOrNull(); if (a == null || b == null || b <= a) null else a to b }
        }.toList()

    /** Removes one rest (the person said it wasn't one), and remembers not to work it out again. */
    fun deleteRest(startMs: Long) {
        val gone = rests().filter { it.startMs == startMs }
        val list = rests().filter { it.startMs != startMs }
        val e = prefs.edit().putString(RESTS, list.joinToString("\n") { "${it.startMs} ${it.endMs} ${if (it.edited) 1 else 0}" })
        if (gone.isNotEmpty()) {
            val not = (notRests() + gone.map { it.startMs to it.endMs }).takeLast(KEEP_RESTS)
            e.putString(NOT_RESTS, not.joinToString("\n") { "${it.first} ${it.second}" })
        }
        e.apply()
    }

    // ---- Bed mode nights: "start minutes" per line, newest last ----
    fun nights(): List<Pair<Long, String>> =
        str(NIGHTS).lineSequence().mapNotNull { line ->
            val p = line.split(' ')
            if (p.size < 2) null else try { p[0].toLong() to p[1] } catch (_: NumberFormatException) { null }
        }.toList()

    fun saveNight(startMs: Long, minutes: String) {
        if (minutes.isEmpty()) return
        val list = nights().filter { it.first != startMs } + (startMs to minutes)
        prefs.edit().putString(NIGHTS, list.sortedBy { it.first }.takeLast(KEEP_NIGHTS).joinToString("\n") { "${it.first} ${it.second}" }).apply()
    }
}
