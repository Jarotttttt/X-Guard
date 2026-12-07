package com.xguard.app.domain.usecase

import com.xguard.app.core.common.Clock
import com.xguard.app.core.common.suspendRunCatching
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository

class RunRetentionCleanupUseCase(
    private val settingsRepository: SettingsRepository,
    private val intrusionRepository: IntrusionRepository,
    private val clock: Clock,
) {
    suspend operator fun invoke(): Result<Int> = suspendRunCatching {
        val settings = settingsRepository.getCurrentSettings().getOrThrow()
        val retentionDays = SecuritySettings.normalizeRetentionDays(settings.retentionDays)
        val cutoffMillis = clock.nowMillis() - retentionDays.toLong() * DAY_IN_MILLIS
        intrusionRepository.deleteExpiredEvents(cutoffMillis).getOrThrow()
    }

    private companion object {
        const val DAY_IN_MILLIS = 86_400_000L
    }
}
