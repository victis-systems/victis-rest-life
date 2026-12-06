package systems.victis.restlife

import android.app.Application

/** Sets up the notification channels and the background job. Nothing runs all the time. */
class RestLifeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notes.channels(this)
        RestJob.schedule(this)
    }
}
