package com.xguard.app.worker.maintenance

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.xguard.app.domain.usecase.RunRetentionCleanupUseCase

class RetentionCleanupWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val runRetentionCleanupUseCase: RunRetentionCleanupUseCase,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return if (runRetentionCleanupUseCase().isSuccess) {
            Result.success()
        } else {
            Result.retry()
        }
    }
}
