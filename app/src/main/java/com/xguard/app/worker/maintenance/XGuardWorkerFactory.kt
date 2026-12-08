package com.xguard.app.worker.maintenance

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.xguard.app.domain.usecase.RunRetentionCleanupUseCase

class XGuardWorkerFactory(
    private val runRetentionCleanupUseCase: RunRetentionCleanupUseCase,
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
        else -> null
    }
}
