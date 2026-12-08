package com.xguard.app.domain.usecase

import com.xguard.app.core.common.suspendRunCatching
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.service.admin.DeviceAdminController
import com.xguard.app.service.alarm.SecurityAlarmService

class DeleteAllDataUseCase(
    private val intrusionRepository: IntrusionRepository,
    private val settingsRepository: SettingsRepository,
    private val securityAlarmService: SecurityAlarmService,
    private val deviceAdminController: DeviceAdminController,
) {
    suspend operator fun invoke(): Result<Unit> = suspendRunCatching {
        intrusionRepository.deleteAllEvents().getOrThrow()
        settingsRepository.resetAll().getOrThrow()
        securityAlarmService.cancelAllAlarms()
        deviceAdminController.removeActiveAdmin()
        Unit
    }
}
