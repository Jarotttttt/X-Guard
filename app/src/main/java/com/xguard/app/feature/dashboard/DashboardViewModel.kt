package com.xguard.app.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xguard.app.core.notifications.NotificationPermissionChecker
import com.xguard.app.domain.model.ProtectionIssue
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.ResolveProtectionStateUseCase
import com.xguard.app.feature.permissions.DeviceReadiness
import com.xguard.app.service.admin.DeviceAdminController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DashboardEffect {
    data object RequestDeviceAdminActivation : DashboardEffect
    data object OpenLockScreenSettings : DashboardEffect
    data object RequestNotificationPermission : DashboardEffect
    data class NavigateToEventDetail(val eventId: String) : DashboardEffect
    data object ShowSaveError : DashboardEffect
}

class DashboardViewModel(
    private val settingsRepository: SettingsRepository,
    private val intrusionRepository: IntrusionRepository,
    private val resolveProtectionStateUseCase: ResolveProtectionStateUseCase,
    private val deviceAdminController: DeviceAdminController,
    private val notificationPermissionChecker: NotificationPermissionChecker,
) : ViewModel() {

    private val readinessState = MutableStateFlow(readDeviceReadiness())
    private val updatingProtectionState = MutableStateFlow(false)

    private val _effects = Channel<DashboardEffect>(Channel.BUFFERED)
    val effects: Flow<DashboardEffect> = _effects.receiveAsFlow()

    val uiState: StateFlow<DashboardUiState> = combine(
        settingsRepository.settings,
        intrusionRepository.observeEventCount(),
        intrusionRepository.observeLatestEvent(),
        readinessState,
        updatingProtectionState,
    ) { settings, eventCount, latestEvent, readiness, isUpdating ->
        DashboardUiState(
            protectionState = resolveProtectionStateUseCase(settings),
            protectionEnabled = settings.protectionEnabled,
            alarmEnabled = settings.alarmEnabled,
            attemptThreshold = settings.attemptThreshold,
            totalEventCount = eventCount,
            latestEvent = latestEvent,
            readiness = readiness,
            isUpdatingProtection = isUpdating,
        )
    }
        .catch { throwable ->
            if (throwable is CancellationException) throw throwable
            emit(
                DashboardUiState(
                    readiness = readinessState.value,
                    isUpdatingProtection = updatingProtectionState.value,
                ),
            )
        }
        .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DashboardUiState(
            readiness = readinessState.value,
        ),
    )

    fun onToggleProtection(enabled: Boolean) {
        if (updatingProtectionState.value) return
        viewModelScope.launch {
            updatingProtectionState.value = true
            try {
                val result = settingsRepository.setProtectionEnabled(enabled)
                if (result.isFailure) {
                    _effects.send(DashboardEffect.ShowSaveError)
                }
            } finally {
                updatingProtectionState.value = false
            }
        }
    }

    fun onFixIssue(issue: ProtectionIssue) {
        viewModelScope.launch {
            when (issue) {
                ProtectionIssue.DEVICE_ADMIN_INACTIVE ->
                    _effects.send(DashboardEffect.RequestDeviceAdminActivation)
                ProtectionIssue.LOCK_SCREEN_NOT_SECURE ->
                    _effects.send(DashboardEffect.OpenLockScreenSettings)
                ProtectionIssue.NOTIFICATION_PERMISSION_DENIED ->
                    _effects.send(DashboardEffect.RequestNotificationPermission)
                ProtectionIssue.DEVICE_ADMIN_UNSUPPORTED -> Unit
            }
        }
    }

    fun onLatestEventClick(eventId: String) {
        viewModelScope.launch {
            _effects.send(DashboardEffect.NavigateToEventDetail(eventId))
        }
    }

    fun refreshReadiness() {
        readinessState.value = readDeviceReadiness()
    }

    private fun readDeviceReadiness(): DeviceReadiness = DeviceReadiness(
        isDeviceAdminSupported = deviceAdminController.isDeviceAdminSupported(),
        isDeviceAdminActive = deviceAdminController.isDeviceAdminActive(),
        isLockScreenSecure = deviceAdminController.isLockScreenSecure(),
        canPostNotifications = notificationPermissionChecker.canPostNotifications(),
    )
}
