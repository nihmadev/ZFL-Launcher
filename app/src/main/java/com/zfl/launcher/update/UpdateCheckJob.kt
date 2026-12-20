package com.zfl.launcher.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.zfl.launcher.settings.LauncherSettings
import com.zfl.launcher.settings.UpdatePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The daily background check, scheduled with [JobScheduler] (no WorkManager): about once every
 * 24 hours, only with a network (an unmetered one with "Download on Wi-Fi Only"). The job is
 * not persisted across reboots, so it needs no boot permission: the launcher is started after
 * every boot as the home app and schedules it again ([ensureScheduled]).
 */
class UpdateCheckJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running = scope.launch {
            if (LauncherSettings.get(applicationContext).state.value.updates.autoCheck) {
                runCatching { UpdateManager.get(applicationContext).backgroundCheck() }
                    .onFailure { Log.w(TAG, "Background check failed", it) }
            } else {
                UpdateCheckJob.cancel(applicationContext)
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return true
    }

    companion object {
        private const val TAG = "ZflUpdate"
        private const val JOB_ID = 0x5A46_0001
        private const val PERIOD_MS = 24L * 60 * 60 * 1000
        private const val FLEX_MS = 4L * 60 * 60 * 1000
        private const val ESTIMATED_BYTES = 16L * 1024

        /** Schedules (or reschedules after a setting change) the job; cancels it when automatic checks are off. */
        fun ensureScheduled(context: Context, prefs: UpdatePreferences) {
            if (!prefs.autoCheck) return cancel(context)
            val scheduler = context.getSystemService(JobScheduler::class.java)
            val network = if (prefs.wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
            val pending = scheduler.getPendingJob(JOB_ID)
            if (pending != null && pending.networkType == network && pending.intervalMillis == PERIOD_MS) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, UpdateCheckJob::class.java))
                .setRequiredNetworkType(network)
                .setPeriodic(PERIOD_MS, FLEX_MS)
                .setEstimatedNetworkBytes(ESTIMATED_BYTES, 0L)
                .build()
            scheduler.schedule(job)
        }

        fun cancel(context: Context) {
            context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
        }
    }
}
