package systems.victis.restlife

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/**
 * The one background job. Android runs it about every 15 minutes (less often when the phone is idle
 * on a table at night, which is fine: the screen record waits for it). Each run takes a step counter
 * reading, copies the screen record and saves new rests, and, while charging in bedtime hours,
 * looks whether bed mode should start on its own. No service, no notification, no network.
 */
class RestJob : JobService() {

    companion object {
        const val JOB_ID = 7101
        private const val PERIOD_MS = 15 * 60_000L

        fun schedule(context: Context) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(JOB_ID) != null) return
            val info = JobInfo.Builder(JOB_ID, ComponentName(context, RestJob::class.java))
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build()
            try { js.schedule(info) } catch (_: RuntimeException) {}
        }

        /** One look, right now. Also run when the app opens. */
        fun runOnce(context: Context, done: () -> Unit = {}) {
            val app = context.applicationContext
            StepReader.readOnce(app) {
                try { Rest.refresh(app) } catch (_: RuntimeException) {}
                if (Store(app).autoBed && AutoBedCheck.charging(app)) AutoBedCheck.check(app) { done() }
                else done()
            }
        }
    }

    override fun onStartJob(params: JobParameters): Boolean {
        runOnce(this) { jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}
