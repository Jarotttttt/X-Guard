package com.xguard.app.domain.usecase

import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.suspendRunCatching
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.service.alarm.SecurityAlarmService

class HandleSucceededAuthUseCase(
    private val settingsRepository: SettingsRepository,
    private val intrusionRepository: IntrusionRepository,
    private val clock: Clock,
    private val securityAlarmService: SecurityAlarmService? = null,
) {
    suspend operator fun invoke(): Result<Unit> = suspendRunCatching {
        securityAlarmService?.cancelAllAlarms()

        val settings = settingsRepository.getCurrentSettings().getOrThrow()
        val now = clock.nowMillis()

        if (settings.sessionFailedAttempts > 0 && settings.sessionStartedAt != null) {
            intrusionRepository.markSessionEventsUnlocked(
                sinceTimestamp = settings.sessionStartedAt,
                unlockedAt = now,
            ).getOrThrow()
        }

        settingsRepository.clearFailedSession(succeededAt = now).getOrThrow()
    }
}
