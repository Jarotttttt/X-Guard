package com.xguard.app.worker.maintenance

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.xguard.app.domain.usecase.RunRetentionCleanupUseCase
import com.xguard.app.domain.usecase.SendTelegramAlertUseCase
import com.xguard.app.worker.telegram.TelegramAlertWorker

class XGuardWorkerFactory(
    private val runRetentionCleanupUseCase: RunRetentionCleanupUseCase,
    private val sendTelegramAlertUseCase: SendTelegramAlertUseCase? = null,
) : WorkerFactory() {

    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        RetentionCleanupWorker::class.java.name -> RetentionCleanupWorker(
            appContext = appContext,
            workerParams = workerParameters,
            runRetentionCleanupUseCase = runRetentionCleanupUseCase,
        )
        TelegramAlertWorker::class.java.name -> sendTelegramAlertUseCase?.let { useCase ->
            TelegramAlertWorker(
                appContext = appContext,
                workerParams = workerParameters,
                sendTelegramAlertUseCase = useCase,
            )
        }
        else -> null
    }
}
