package systems.victis.restlife

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import systems.victis.restlife.core.Days
import systems.victis.restlife.core.MotionNight
import systems.victis.restlife.core.Week
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Rest Life's one screen: the last rest, bed mode, the week, the rests list, the settings and your
 * data, top to bottom. Big buttons and plain words.
 */
class MainActivity : Activity() {

    companion object {
        private const val REQ_SAVE = 10
        private const val REQ_LOAD = 11
        private const val REQ_CSV = 12
        private const val REQ_NOTES = 13
        private const val REQ_STEPS = 14
        private const val RESTS_SHOWN = 14
        /** A bed-mode night that started within this long goes at the top. */
        private const val FRESH_NIGHT_MS = 20 * 60 * 60 * 1000L

        /** Plain YouTube searches, opened in the person's own browser. Rest Life itself never contacts YouTube. */
        val LEARN_MORE = listOf(
            R.string.learn_sleep_basics to "https://www.youtube.com/results?search_query=sleep+hygiene+basics",
            R.string.learn_shift_work to "https://www.youtube.com/results?search_query=shift+work+sleep+tips",
            R.string.learn_how_much to "https://www.youtube.com/results?search_query=how+much+sleep+do+adults+need",
        )
    }

    private lateinit var store: Store
    private lateinit var column: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        systems.victis.reportbug.BugReport.configure(this, "victis-rest-life", "Rest Life")
        store = Store(this)
        val pad = Ui.dp(this, 20f)
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(0x06, 0x08, 0x0A))
            addView(column)
            setOnApplyWindowInsetsListener { _, insets ->
                val bars = Ui.bars(insets)
                column.setPadding(pad, pad + bars[0], pad, pad + bars[1])
                insets
            }
        }
        setContentView(scroll)
        RestJob.schedule(this)
        if (!store.welcomed) welcome()
    }

    override fun onResume() {
        super.onResume()
        Live.listener = { runOnUiThread { if (!isFinishing) build() } }
        build()
        // A fresh step reading and screen record, then draw again with anything new.
        RestJob.runOnce(this) { runOnUiThread { if (!isFinishing && !isDestroyed) build() } }
    }

    override fun onPause() {
        Live.listener = null
        super.onPause()
    }

    // ---------------------------------------------------------------- small helpers

    private fun gap() = Ui.dp(this, 16f)

    private fun heading(text: String) =
        column.addView(Ui.text(this, 13f, Ui.ACCENT, bold = true).apply { this.text = text }, Ui.lp(top = gap() * 2))

    private fun line(text: String, size: Float = 16f, color: Int = Ui.TEXT): TextView {
        val t = Ui.text(this, size, color).apply { this.text = text }
        column.addView(t, Ui.lp(top = Ui.dp(this, 6f)))
        return t
    }

    private fun button(label: String, filled: Boolean = false, onClick: () -> Unit) =
        column.addView(Ui.button(this, label, filled, onClick), Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 10f)))

    private fun twoButtons(a: String, aFilled: Boolean, onA: () -> Unit, b: String, onB: () -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Ui.button(this, a, aFilled, onA))
        row.addView(Ui.button(this, b, false, onB),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = gap() })
        column.addView(row, Ui.lp(top = Ui.dp(this, 10f)))
    }

    private fun hm(minutes: Long) = Ui.hoursMinutes(this, minutes)

    private fun clock(h: Int, m: Int): String =
        Fmt.time(this, LocalDate.now().atTime(h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())

    private fun hourText(h: Int): String = clock(h, 0)

    private fun is24() = DateFormat.is24HourFormat(this)

    // ---------------------------------------------------------------- the screen

    private fun build() {
        column.removeAllViews()
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val usage = Rest.hasUsageAccess(this)

        column.addView(Ui.text(this, 28f, bold = true).apply { text = getString(R.string.app_name) })
        line(getString(R.string.tagline), 14f, Ui.MUTED)

        // ---- Set up: Usage access is what lets Rest Life see the screen go off.
        if (!usage) {
            heading(getString(R.string.setup))
            line(getString(R.string.usage_explain), 16f)
            button(getString(R.string.usage_button), filled = true) { openUsageAccess() }
            line(getString(R.string.usage_without), 14f, Ui.MUTED)
        }

        // ---- Bed mode night that just ended goes first: it's what someone wants to see on waking.
        val night = store.nights().lastOrNull()
        val bedOn = BedService.running || store.bedStartMs > 0
        val freshNight = night != null && now - night.first < FRESH_NIGHT_MS && !bedOn

        // ---- Last rest
        heading(getString(R.string.last_rest))
        val rest = try { Store(this).newestRest(now)?.let { r -> Rest.Shown(r.startMs, r.endMs, r.edited, 0) } } catch (_: RuntimeException) { null }
        if (rest == null) {
            line(getString(if (usage) R.string.rest_none else R.string.rest_none_no_access), color = Ui.MUTED)
            button(getString(R.string.rest_add)) { pickRest(null) }
        } else {
            line(hm(rest.minutes), 34f)
            line(getString(R.string.rest_from_to, Fmt.time(this, rest.startMs), Fmt.time(this, rest.endMs)), 18f)
            line(getString(if (rest.edited) R.string.rest_you_set else R.string.rest_estimated), 14f, Ui.MUTED)
            twoButtons(getString(R.string.rest_fix), false, { pickRest(store.rests().firstOrNull { it.startMs == rest.startMs }) },
                getString(R.string.rest_add), { pickRest(null) })
        }

        // ---- Bed mode
        heading(getString(R.string.bed_mode))
        if (bedOn) {
            line(getString(R.string.bed_on_since, Fmt.time(this, store.bedStartMs.takeIf { it > 0 } ?: now)), 18f)
            if (store.smartAlarm && store.alarmAtMs > 0) line(getString(R.string.alarm_set_for, Fmt.time(this, store.alarmAtMs)), 16f, Ui.ACCENT)
            if (store.bedAuto) line(getString(R.string.bed_started_auto), 14f, Ui.MUTED)
            button(getString(R.string.bed_stop), filled = true) { BedService.stop(this); build() }
        } else {
            line(getString(R.string.bed_explain), 14f, Ui.MUTED)
            button(getString(R.string.bed_start), filled = true) { startBed() }
        }
        if (freshNight) {
            nightLines(night!!)
            val woke = store.wokeAtMs
            if (store.wokeEarlyMin > 0 && woke >= night.first && woke - night.first < FRESH_NIGHT_MS)
                line(getString(R.string.alarm_woke_early, store.wokeEarlyMin, Fmt.time(this, woke)), 14f, Ui.ACCENT)
        } else if (night != null && !bedOn) {
            line(getString(R.string.last_night_heading), 14f, Ui.MUTED)
            nightLines(night)
        }

        // ---- The week
        heading(getString(R.string.week))
        val rests = store.rests()
        val spans = rests.map { Week.Span(it.startMs, it.endMs) }
        val days = Days.lastDays(now, zone, 7)
        val byDay = Week.minutesByDay(spans, zone)
        column.addView(BarsView(this).apply {
            values = days.map { (byDay[it] ?: 0L) / 60f }
            labels = days.map { Fmt.dayShort(it) }
            goal = store.goalMinutes / 60f
        }, Ui.lp(h = Ui.dp(this, 130f), top = gap()))
        val week = Week.summary(spans, now, zone, store.goalMinutes)
        if (week.daysWithRest == 0) line(getString(R.string.week_empty), 14f, Ui.MUTED)
        else {
            line(getString(R.string.week_average, hm(week.averageMinutes.toLong()), week.daysWithRest))
            if (week.bedtimeSpreadMinutes >= 0) line(getString(R.string.week_steady, hm(week.bedtimeSpreadMinutes.toLong())), 14f, Ui.MUTED)
            if (week.shortMinutes > 0) line(getString(R.string.week_short, hm(week.shortMinutes.toLong()), hm(store.goalMinutes.toLong())), 14f, Ui.MUTED)
            else line(getString(R.string.week_met, hm(store.goalMinutes.toLong())), 14f, Ui.ACCENT)
        }

        // ---- Rests list
        if (rests.isNotEmpty()) {
            heading(getString(R.string.rests))
            for (r in rests.takeLast(RESTS_SHOWN).reversed()) {
                val t = line(getString(R.string.rest_row, Fmt.dayLong(r.endMs), Fmt.time(this, r.startMs), Fmt.time(this, r.endMs), hm(r.minutes)) +
                    if (r.edited) " " + getString(R.string.rest_row_set) else "", 16f)
                t.minHeight = Ui.dp(this, 44f)
                t.gravity = Gravity.CENTER_VERTICAL
                t.isClickable = true
                t.setOnClickListener { restMenu(r) }
            }
            line(getString(R.string.rests_tap), 13f, Ui.MUTED)
        }

        // ---- Smart alarm and bed mode on its own
        heading(getString(R.string.alarm_heading))
        switchSetting(getString(R.string.smart_alarm_setting), getString(R.string.smart_alarm_explain), store.smartAlarm) { on ->
            store.smartAlarm = on
            if (on) askNotifications()
            if (BedService.running) BedService.send(this, BedService.ACTION_RESCHEDULE)
            build()
        }
        if (store.smartAlarm) {
            button(getString(R.string.wake_at, clock(store.wakeHour, store.wakeMinute))) {
                TimePickerDialog(this, { _, h, m ->
                    store.wakeHour = h; store.wakeMinute = m
                    if (BedService.running) { store.alarmAtMs = 0; BedService.send(this, BedService.ACTION_RESCHEDULE) }
                    build()
                }, store.wakeHour, store.wakeMinute, is24()).apply { setTitle(R.string.wake_title) }.show()
            }
            stepper(getString(R.string.alarm_window_setting), store.alarmWindowMin, 0, 60, 5, { getString(R.string.minutes_n, it) }) {
                store.alarmWindowMin = it
                if (BedService.running) BedService.send(this, BedService.ACTION_RESCHEDULE)
            }
            switchSetting(getString(R.string.alarm_sound_setting), getString(R.string.alarm_sound_explain), store.alarmSound) { store.alarmSound = it }
        }
        switchSetting(getString(R.string.auto_bed_setting), getString(R.string.auto_bed_explain), store.autoBed) { on ->
            store.autoBed = on
            if (on) { askNotifications(); AutoBedCheck.arm(this) } else AutoBedCheck.disarm(this)
            build()
        }
        if (store.autoBed) {
            button(getString(R.string.auto_hours, hourText(store.autoFromHour), hourText(store.autoToHour))) {
                TimePickerDialog(this, { _, fh, _ ->
                    TimePickerDialog(this, { _, th, _ ->
                        store.autoFromHour = fh; store.autoToHour = th
                        AutoBedCheck.arm(this)
                        build()
                    }, store.autoToHour, 0, is24()).apply { setTitle(R.string.auto_to_title) }.show()
                }, store.autoFromHour, 0, is24()).apply { setTitle(R.string.auto_from_title) }.show()
            }
        }

        // ---- Settings
        heading(getString(R.string.settings))
        stepper(getString(R.string.goal_setting), store.goalMinutes, 4 * 60, 12 * 60, 30, { hm(it.toLong()) }) { store.goalMinutes = it; build() }
        stepper(getString(R.string.min_rest_setting), store.minRestHours, 2, 6, 1, { getString(R.string.hours_n, it) }) { store.minRestHours = it }
        line(getString(R.string.min_rest_explain), 14f, Ui.MUTED)
        if (StepReader.hasSensor(this)) {
            if (StepReader.hasPermission(this)) line(getString(R.string.pocket_on), 14f, Ui.MUTED)
            else {
                line(getString(R.string.pocket_explain), 14f, Ui.MUTED)
                button(getString(R.string.pocket_button)) {
                    store.askedSteps = true
                    requestPermissions(arrayOf(android.Manifest.permission.ACTIVITY_RECOGNITION), REQ_STEPS)
                }
            }
        }
        if (usage) {
            line(getString(R.string.usage_on), 14f, Ui.MUTED)
            button(getString(R.string.usage_change)) { openUsageAccess() }
        }

        // ---- Your data
        heading(getString(R.string.your_data))
        line(getString(R.string.privacy_line), 14f, Ui.MUTED)
        twoButtons(getString(R.string.backup_save), false, { saveBackup() }, getString(R.string.backup_load), { loadBackup() })
        button(getString(R.string.csv_save)) { saveCsv() }
        line(getString(R.string.computer_line), 14f, Ui.MUTED)

        // ---- Learn more
        heading(getString(R.string.learn_more))
        for ((label, url) in LEARN_MORE) {
            val t = line(getString(label), 16f, Ui.ACCENT)
            t.minHeight = Ui.dp(this, 44f)
            t.gravity = Gravity.CENTER_VERTICAL
            t.isClickable = true
            t.setOnClickListener { openLink(url) }
        }
        line(getString(R.string.bug_line), 14f, Ui.MUTED)
        button(getString(R.string.report_bug)) { systems.victis.reportbug.BugReport.open(this) }
        line(getString(R.string.about_line, versionName()), 13f, Ui.MUTED)
    }

    /** One bed-mode night: its length, the minute-by-minute strip, and how settled it was. */
    private fun nightLines(night: Pair<Long, String>) {
        val s = MotionNight.restore(night.first, night.second).summary()
        line(getString(R.string.night_of, Fmt.dayLong(night.first), hm(s.totalMinutes.toLong())))
        column.addView(NightView(this).apply { minutes = night.second }, Ui.lp(h = Ui.dp(this, 48f), top = Ui.dp(this, 8f)))
        line(getString(R.string.night_split, hm(s.stillMinutes.toLong()), hm(s.lightMinutes.toLong()), hm(s.restlessMinutes.toLong())), 14f, Ui.MUTED)
        if (s.settledAfter >= 0) line(getString(R.string.night_settled, s.settledAfter, s.restlessSpells), 14f, Ui.MUTED)
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (_: Exception) { "" }

    // ---------------------------------------------------------------- settings widgets

    /** A setting with − and + buttons, big enough to hit. */
    private fun stepper(label: String, value: Int, min: Int, max: Int, step: Int, show: (Int) -> String, save: (Int) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(Ui.text(this, 16f).apply { text = label }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        var v = value.coerceIn(min, max)
        val shown = Ui.text(this, 16f, bold = true).apply { text = show(v); gravity = Gravity.CENTER; minWidth = Ui.dp(this@MainActivity, 72f) }
        val less = Ui.button(this, "−") { if (v - step >= min) { v -= step; shown.text = show(v); save(v) } }
        val more = Ui.button(this, "+") { if (v + step <= max) { v += step; shown.text = show(v); save(v) } }
        less.contentDescription = getString(R.string.less, label)
        more.contentDescription = getString(R.string.more, label)
        row.addView(less); row.addView(shown); row.addView(more)
        column.addView(row, Ui.lp(top = Ui.dp(this, 10f)))
    }

    private fun switchSetting(label: String, explain: String, on: Boolean, change: (Boolean) -> Unit) {
        column.addView(Switch(this).apply {
            text = label
            textSize = 16f
            setTextColor(Ui.TEXT)
            isChecked = on
            minHeight = Ui.dp(this@MainActivity, 48f)
            setOnCheckedChangeListener { _, checked -> change(checked) }
        }, Ui.lp(top = Ui.dp(this, 8f)))
        line(explain, 14f, Ui.MUTED)
    }

    // ---------------------------------------------------------------- actions

    private fun welcome() {
        AlertDialog.Builder(this)
            .setTitle(R.string.welcome_title)
            .setMessage(R.string.welcome_text)
            .setPositiveButton(R.string.welcome_ok) { _, _ -> store.welcomed = true; if (!Rest.hasUsageAccess(this)) openUsageAccess() }
            .setNegativeButton(R.string.not_now) { _, _ -> store.welcomed = true }
            .setOnCancelListener { store.welcomed = true }
            .show()
    }

    private fun openUsageAccess() {
        // Some phones can open Rest Life's own entry; others only the list.
        val own = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setData(Uri.parse("package:$packageName"))
        try { startActivity(own) } catch (_: ActivityNotFoundException) {
            try { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, R.string.usage_missing, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openLink(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
        }
    }

    private fun startBed() {
        askNotifications()
        BedService.start(this)
        if (store.bedStartMs <= 0) Toast.makeText(this, R.string.bed_refused, Toast.LENGTH_LONG).show()
        build()
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !Notes.canPost(this)) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTES)
        }
    }

    /** Fix, or remove, one rest from the list. */
    private fun restMenu(r: Store.SavedRest) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.rest_row, Fmt.dayLong(r.endMs), Fmt.time(this, r.startMs), Fmt.time(this, r.endMs), hm(r.minutes)))
            .setItems(arrayOf(getString(R.string.rest_fix), getString(R.string.rest_delete))) { _, which ->
                if (which == 0) pickRest(r)
                else AlertDialog.Builder(this)
                    .setMessage(R.string.rest_delete_sure)
                    .setPositiveButton(R.string.rest_delete) { _, _ -> store.deleteRest(r.startMs); build() }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
            .show()
    }

    /**
     * Sets a rest's start and end with two clock pickers. With [existing] null it adds a new rest
     * that ended in the last day; otherwise it moves that rest, keeping the day it ended.
     */
    private fun pickRest(existing: Store.SavedRest?) {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val end0: ZonedDateTime = Instant.ofEpochMilli(existing?.endMs ?: now).atZone(zone)
        val start0: ZonedDateTime = Instant.ofEpochMilli(existing?.startMs ?: (now - 8 * 3_600_000L)).atZone(zone)
        TimePickerDialog(this, { _, sh, sm ->
            TimePickerDialog(this, { _, eh, em ->
                var newEnd = end0.withHour(eh).withMinute(em).withSecond(0).withNano(0)
                if (existing == null && newEnd.toInstant().toEpochMilli() > now) newEnd = newEnd.minusDays(1)
                var newStart = newEnd.withHour(sh).withMinute(sm)
                // A start later than the end means the rest began the day before.
                if (!newStart.isBefore(newEnd)) newStart = newStart.minusDays(1)
                val s = newStart.toInstant().toEpochMilli(); val e = newEnd.toInstant().toEpochMilli()
                if (e > now + 60_000) { Toast.makeText(this, R.string.rest_future, Toast.LENGTH_LONG).show(); return@TimePickerDialog }
                if (existing != null) store.deleteRest(existing.startMs)
                store.saveRest(s, e, edited = true)
                build()
            }, end0.hour, end0.minute, is24()).apply { setTitle(R.string.rest_woke) }.show()
        }, start0.hour, start0.minute, is24()).apply { setTitle(R.string.rest_lay_down) }.show()
    }

    private fun saveBackup() = create("text/plain", "rest-life-backup-${Days.key(System.currentTimeMillis(), ZoneId.systemDefault())}.txt", REQ_SAVE)

    private fun saveCsv() = create("text/csv", "rest-life-${Days.key(System.currentTimeMillis(), ZoneId.systemDefault())}.csv", REQ_CSV)

    private fun create(type: String, name: String, req: Int) {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                this.type = type
                putExtra(Intent.EXTRA_TITLE, name)
            }, req)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_files, Toast.LENGTH_LONG).show()
        }
    }

    private fun loadBackup() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/plain"
            }, REQ_LOAD)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_files, Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Framework callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        val ok = try {
            when (requestCode) {
                REQ_SAVE -> contentResolver.openOutputStream(uri, "wt")?.use { Backup.write(store, it) } != null
                REQ_CSV -> contentResolver.openOutputStream(uri, "wt")?.use { Csv.write(store, it, ZoneId.systemDefault()) } != null
                REQ_LOAD -> contentResolver.openInputStream(uri)?.use { Backup.read(store, it) } == true
                else -> return
            }
        } catch (_: Exception) { false }
        Toast.makeText(this, if (ok) R.string.backup_done else R.string.backup_failed, Toast.LENGTH_LONG).show()
        build()
    }

    @Deprecated("Framework callback")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == REQ_STEPS) StepReader.readOnce(this)
        build()
    }
}
