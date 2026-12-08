package com.xguard.app

import android.app.Application
import androidx.work.Configuration
import com.xguard.app.core.common.DispatchersProvider
import com.xguard.app.domain.usecase.HandleFailedAuthAttemptUseCase
import com.xguard.app.domain.usecase.HandleSucceededAuthUseCase
import com.xguard.app.service.admin.XGuardContainerProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class XGuardApplication : Application(), Configuration.Provider, XGuardContainerProvider {

    override val applicationScope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val container: XGuardContainer by lazy {
        XGuardContainer(
            context = this,
            applicationScope = applicationScope,
        )
    }

    override val dispatchers: DispatchersProvider
        get() = container.dispatchers

    override val handleFailedAuthAttemptUseCase: HandleFailedAuthAttemptUseCase
        get() = container.handleFailedAuthAttemptUseCase

    override val handleSucceededAuthUseCase: HandleSucceededAuthUseCase
        get() = container.handleSucceededAuthUseCase

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(container.workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        container.evidenceStorageManager.ensureDirectories()
        container.retentionScheduler.schedulePeriodicCleanup()
    }
}
