package com.example.domain.proactive

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.example.data.local.AppDatabase
import com.example.data.repository.YuzinRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Native OS-persistent JobScheduler recovery service providing a lightweight safety net
 * alongside AlarmManager to reconcile missed reminders, timezone/DST shifts, and stale alarms
 * after process death or device restarts without requiring external background-work dependencies.
 */
class ReminderRecoveryJobService : JobService() {

    private var serviceScope: CoroutineScope? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        serviceScope = scope
        scope.launch {
            try {
                val db = AppDatabase.getInstance(applicationContext)
                val repository = YuzinRepository(db)
                repository.getUserProfileSync()
                ProactiveManager.rescheduleAllActiveReminders(applicationContext, repository)
            } catch (_: Exception) {
                // Keep JobScheduler non-fatal
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        serviceScope?.cancel()
        serviceScope = null
        return true
    }

    companion object {
        const val RECOVERY_JOB_ID = 40_001
        private const val PERIODIC_INTERVAL_MS = 30L * 60_000L

        fun scheduleRecoveryJob(context: Context): Boolean {
            return try {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
                    ?: return false
                val existing = scheduler.getPendingJob(RECOVERY_JOB_ID)
                if (existing != null) {
                    return true
                }
                val component = ComponentName(context, ReminderRecoveryJobService::class.java)
                val builder = JobInfo.Builder(RECOVERY_JOB_ID, component)
                    .setPersisted(true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    builder.setPeriodic(PERIODIC_INTERVAL_MS, 10L * 60_000L)
                } else {
                    builder.setPeriodic(PERIODIC_INTERVAL_MS)
                }
                scheduler.schedule(builder.build()) == JobScheduler.RESULT_SUCCESS
            } catch (_: Exception) {
                false
            }
        }

        fun cancelRecoveryJob(context: Context) {
            try {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
                scheduler?.cancel(RECOVERY_JOB_ID)
            } catch (_: Exception) {
                // Ignore in restricted environments
            }
        }

        fun isRecoveryJobScheduled(context: Context): Boolean {
            return try {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
                    ?: return false
                scheduler.getPendingJob(RECOVERY_JOB_ID) != null
            } catch (_: Exception) {
                false
            }
        }
    }
}
