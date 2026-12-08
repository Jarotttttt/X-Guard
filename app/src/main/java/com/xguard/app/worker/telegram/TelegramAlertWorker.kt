package com.xguard.app.worker.telegram

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.xguard.app.domain.usecase.SendTelegramAlertUseCase

class TelegramAlertWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val sendTelegramAlertUseCase: SendTelegramAlertUseCase,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val eventId = inputData.getString(KEY_EVENT_ID)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return Result.failure()

        return if (sendTelegramAlertUseCase(eventId).isSuccess) {
            Result.success()
        } else if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.failure()
        }
    }

    companion object {
        const val KEY_EVENT_ID = "event_id"
        const val MAX_RETRY_ATTEMPTS = 5
    }
}
