package systems.victis.restlife

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * The alarm buzzes here, as an alarm, so it wakes you even when the phone is on silent, and keeps
 * going until you tap I'm up or Snooze. The chime (see [Tone]) plays with it unless turned off.
 */
object Buzz {
    private const val TAG = "VictisBuzz"
    /** Gentle at first, then longer buzzes that repeat from index 3. */
    private val ALARM_PATTERN = longArrayOf(0, 300, 900, 500, 700, 800, 600)
    private const val ALARM_REPEAT = 3

    @Suppress("DEPRECATION")
    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else context.getSystemService(Vibrator::class.java)

    @Suppress("DEPRECATION")
    fun startAlarm(context: Context) {
        val v = vibrator(context)
        if (v == null || !v.hasVibrator()) { Log.i(TAG, "alarm: this phone has no vibrator"); return }
        val effect = VibrationEffect.createWaveform(ALARM_PATTERN, ALARM_REPEAT)
        if (Build.VERSION.SDK_INT >= 33) v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        else v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        Log.i(TAG, "alarm buzzing")
    }

    /** The alarm: a buzz, and the soft chime too unless the person turned it off. */
    fun startWake(context: Context) {
        startAlarm(context)
        if (Store(context).alarmSound) Tone.start()
    }

    fun stop(context: Context) {
        Tone.stop()
        vibrator(context)?.cancel()
        Log.i(TAG, "buzz stopped")
    }
}
