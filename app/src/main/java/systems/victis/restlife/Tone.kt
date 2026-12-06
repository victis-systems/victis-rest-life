package systems.victis.restlife

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The alarm's sound: a soft two-note chime made in code (no sound files), played as an alarm so it
 * isn't silenced with the ringer. It starts very quiet and gets louder over two minutes, like
 * Victis Sleep's alarm.
 */
object Tone {
    private const val TAG = "RestLifeTone"
    private const val RATE = 22_050
    private const val RAMP_MS = 120_000L
    private const val START_VOLUME = 0.04f
    private var track: AudioTrack? = null
    private val handler = Handler(Looper.getMainLooper())
    private var startedAt = 0L

    /** Two bell notes (E5 then B4) a second apart, with a pause, made once. */
    fun chime(): ShortArray {
        val n = RATE * 3
        val out = ShortArray(n)
        fun bell(freq: Double, at: Int) {
            for (i in 0 until RATE * 2) {
                val idx = at + i
                if (idx >= n) break
                val t = i.toDouble() / RATE
                val env = exp(-t * 2.2) * (if (t < 0.01) t / 0.01 else 1.0)
                val v = (sin(2 * PI * freq * t) + 0.35 * sin(2 * PI * freq * 2.0 * t)) * env * 0.45
                out[idx] = (out[idx] + v * Short.MAX_VALUE).coerceIn(Short.MIN_VALUE.toDouble(), Short.MAX_VALUE.toDouble()).toInt().toShort()
            }
        }
        bell(659.25, 0)
        bell(493.88, RATE)
        return out
    }

    private val ramp = object : Runnable {
        override fun run() {
            val t = track ?: return
            val f = ((System.currentTimeMillis() - startedAt).toFloat() / RAMP_MS).coerceIn(0f, 1f)
            try { t.setVolume(START_VOLUME + (1f - START_VOLUME) * f) } catch (_: RuntimeException) {}
            if (f < 1f) handler.postDelayed(this, 2_000)
        }
    }

    fun start() {
        stop()
        try {
            val pcm = chime()
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            t.write(pcm, 0, pcm.size)
            t.setLoopPoints(0, pcm.size, -1)
            t.setVolume(START_VOLUME)
            t.play()
            track = t
            startedAt = System.currentTimeMillis()
            handler.postDelayed(ramp, 2_000)
            Log.i(TAG, "alarm chime playing")
        } catch (e: RuntimeException) {
            // No sound device (a silent emulator) or the system refused: the buzz still wakes you.
            Log.i(TAG, "alarm chime could not play: ${e.javaClass.simpleName}")
            track = null
        }
    }

    fun stop() {
        handler.removeCallbacks(ramp)
        track?.let { t -> try { t.stop() } catch (_: RuntimeException) {}; t.release() }
        if (track != null) Log.i(TAG, "alarm chime stopped")
        track = null
    }

    val playing: Boolean get() = track != null
}
