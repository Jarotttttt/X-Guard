package com.xguard.app.worker.maintenance

import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class RetentionScheduler(
    private val workManager: WorkManager,
) {
    fun schedulePeriodicCleanup() {
        val request = PeriodicWorkRequestBuilder<RetentionCleanupWorker>(
            REPEAT_INTERVAL_HOURS,
            TimeUnit.HOURS,
        ).build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun triggerImmediateCleanup() {
        val request = OneTimeWorkRequestBuilder<RetentionCleanupWorker>().build()
        workManager.enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    companion object {
        const val UNIQUE_WORK_NAME = "xguard_retention_cleanup"
        const val IMMEDIATE_WORK_NAME = "xguard_retention_cleanup_immediate"
        const val REPEAT_INTERVAL_HOURS = 24L
    }
}
