package com.xguard.app.service.admin

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import com.xguard.app.core.common.DispatchersProvider
import com.xguard.app.domain.usecase.HandleFailedAuthAttemptUseCase
import com.xguard.app.domain.usecase.HandleSucceededAuthUseCase
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

interface XGuardContainerProvider {
    val applicationScope: CoroutineScope
    val dispatchers: DispatchersProvider
    val handleFailedAuthAttemptUseCase: HandleFailedAuthAttemptUseCase
    val handleSucceededAuthUseCase: HandleSucceededAuthUseCase
}

class XGuardDeviceAdminReceiver : DeviceAdminReceiver() {

    // Override the 2-arg callbacks; framework DeviceAdminReceiver's 3-arg (UserHandle)
    // overloads delegate here in Java, avoiding Kotlin non-null checks if EXTRA_USER is absent.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onPasswordFailed(context: Context, intent: Intent) {
        handlePasswordFailed(context)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onPasswordSucceeded(context: Context, intent: Intent) {
        handlePasswordSucceeded(context)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        // Keep protectionEnabled untouched so ResolveProtectionStateUseCase reports
        // AttentionRequired(DEVICE_ADMIN_INACTIVE) when the user opens the app.
    }

    private fun handlePasswordFailed(context: Context) {
        runAsyncWithTimeout(context, FAILED_AUTH_TIMEOUT_MS) { provider ->
            provider.handleFailedAuthAttemptUseCase()
        }
    }

    private fun handlePasswordSucceeded(context: Context) {
        runAsyncWithTimeout(context, SUCCEEDED_AUTH_TIMEOUT_MS) { provider ->
            provider.handleSucceededAuthUseCase()
        }
    }

    private fun runAsyncWithTimeout(
        context: Context,
        timeoutMs: Long,
        block: suspend (XGuardContainerProvider) -> Unit,
    ) {
        val provider = context.applicationContext as? XGuardContainerProvider ?: return
        val pendingResult = goAsync()
        val finished = AtomicBoolean(false)
        val finishOnce = {
            if (finished.compareAndSet(false, true)) {
                pendingResult?.finish()
            }
        }
        try {
            val job = provider.applicationScope.launch(provider.dispatchers.io) {
                try {
                    withTimeout(timeoutMs) {
                        // Serialize lockscreen auth broadcasts so failed/succeeded pipelines
                        // never interleave DataStore session state and Room event writes.
                        authEventMutex.withLock {
                            block(provider)
                        }
                    }
                } catch (cancellationException: CancellationException) {
                    throw cancellationException
                } catch (_: Throwable) {
                    // Use cases already capture domain failures in Result; prevent receiver crash.
                } finally {
                    finishOnce()
                }
            }
            job.invokeOnCompletion { finishOnce() }
        } catch (throwable: Throwable) {
            finishOnce()
            throw throwable
        }
    }

    private companion object {
        const val FAILED_AUTH_TIMEOUT_MS = 9_000L
        const val SUCCEEDED_AUTH_TIMEOUT_MS = 5_000L
        val authEventMutex = Mutex()
    }
}
