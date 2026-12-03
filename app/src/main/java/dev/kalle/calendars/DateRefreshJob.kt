package dev.kalle.calendars

import android.app.job.JobParameters
import android.app.job.JobService

/** A persisted safety net for a missed midnight alarm. Runs briefly without a notification or network. */
class DateRefreshJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        LauncherIcon.sync(applicationContext)
        return false // All work is complete; the framework retains the periodic schedule.
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
