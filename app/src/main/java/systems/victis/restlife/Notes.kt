package systems.victis.restlife

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Notification channels and the few notifications Rest Life shows: bed mode, and the alarm. */
object Notes {
    const val CH_BED = "bed"
    const val CH_ALARM = "alarm"
    const val ID_BED = 2
    const val ID_SENSORS_OFF = 4
    const val ID_ALARM = 5

    fun channels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CH_BED, context.getString(R.string.ch_bed), NotificationManager.IMPORTANCE_LOW))
        // The alarm buzzes and chimes on its own (see Buzz and Tone), so the notification itself is silent and still.
        nm.createNotificationChannel(NotificationChannel(CH_ALARM, context.getString(R.string.ch_alarm), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
        })
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openApp(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun build(context: Context, channel: String, title: String, text: String, ongoing: Boolean): Notification =
        Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(ongoing)
            .setContentIntent(openApp(context))
            .setShowWhen(!ongoing)
            .build()

    fun cancel(context: Context, id: Int) {
        context.getSystemService(NotificationManager::class.java)?.cancel(id)
    }

    fun post(context: Context, id: Int, n: Notification) {
        if (!canPost(context)) return
        context.getSystemService(NotificationManager::class.java)?.notify(id, n)
    }
}
