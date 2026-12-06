package systems.victis.restlife

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import systems.victis.restlife.core.StepSamples

/**
 * Reads the phone's hardware step counter once and keeps the reading. Rest Life doesn't count
 * steps for their own sake: the readings only tell a rest apart from a phone carried in a pocket.
 *
 * The counter lives in the phone's low-power sensor chip, so reading it now and then costs almost
 * no battery. Needs the Physical activity permission, which is optional.
 */
object StepReader {
    private const val TIMEOUT_MS = 4_000L

    fun hasSensor(context: Context): Boolean =
        sensorManager(context)?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(android.Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    private fun sensorManager(context: Context) = context.getSystemService(SensorManager::class.java)

    /** Wall-clock time the phone last started. */
    fun bootTimeMs(): Long = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    /**
     * Reads the counter, keeps the reading, and calls [done] with the raw count
     * (or -1 if there's no sensor, no permission, or no answer in time). [done] is called once.
     */
    fun readOnce(context: Context, done: (Long) -> Unit = {}) {
        val app = context.applicationContext
        val sm = sensorManager(app)
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (sm == null || sensor == null || !hasPermission(app)) { done(-1); return }
        val handler = Handler(Looper.getMainLooper())
        var finished = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (finished) return
                finished = true
                sm.unregisterListener(this)
                handler.removeCallbacksAndMessages(null)
                val count = event.values[0].toLong()
                record(app, count)
                done(count)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        try {
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, handler)
        } catch (_: RuntimeException) { done(-1); return }
        handler.postDelayed({
            if (!finished) {
                finished = true
                sm.unregisterListener(listener)
                done(-1)
            }
        }, TIMEOUT_MS)
    }

    /** Keeps one raw reading. Also used by the debug build's test hook. */
    fun record(context: Context, count: Long, timeMs: Long = System.currentTimeMillis(), bootMs: Long = bootTimeMs()) {
        if (count < 0) return
        Store(context).addStepSample(StepSamples.Sample(timeMs, bootMs, count))
    }
}
