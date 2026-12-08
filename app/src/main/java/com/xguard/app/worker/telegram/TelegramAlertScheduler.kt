package com.xguard.app.worker.telegram

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

class TelegramAlertScheduler(
    private val workManager: WorkManager,
) : TelegramAlertEnqueuer {

    override fun enqueueAlert(eventId: String) {
        scheduleAlert(eventId)
    }

    fun scheduleAlert(eventId: String) {
        val trimmedId = eventId.trim()
        if (trimmedId.isEmpty()) return

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<TelegramAlertWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(TelegramAlertWorker.KEY_EVENT_ID to trimmedId))
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                BACKOFF_DELAY_SECONDS,
                TimeUnit.SECONDS,
            )
            .build()

        workManager.enqueueUniqueWork(
            uniqueWorkName(trimmedId),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    companion object {
        const val BACKOFF_DELAY_SECONDS = 15L
        private const val UNIQUE_WORK_PREFIX = "xguard_telegram_alert_"

        fun uniqueWorkName(eventId: String): String = "$UNIQUE_WORK_PREFIX$eventId"
    }
}
