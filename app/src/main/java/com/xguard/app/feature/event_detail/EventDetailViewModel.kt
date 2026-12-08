package com.xguard.app.feature.event_detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.DeleteEventUseCase
import com.xguard.app.domain.usecase.SendTelegramAlertUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface EventDetailEffect {
    data object NavigateBack : EventDetailEffect
    data object ShowDeleteError : EventDetailEffect
    data class OpenLocationInMaps(val latitude: Double, val longitude: Double) : EventDetailEffect
    data object ShowTelegramError : EventDetailEffect
}

class EventDetailViewModel(
    private val eventId: String,
    private val intrusionRepository: IntrusionRepository,
    private val settingsRepository: SettingsRepository,
    private val deleteEventUseCase: DeleteEventUseCase,
    private val sendTelegramAlertUseCase: SendTelegramAlertUseCase,
) : ViewModel() {

    private val deletingState = MutableStateFlow(false)
    private val sendingTelegramState = MutableStateFlow(false)
    private val telegramFeedbackState = MutableStateFlow(EventDetailTelegramFeedback.NONE)

    private val _effects = Channel<EventDetailEffect>(Channel.BUFFERED)
    val effects: Flow<EventDetailEffect> = _effects.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val eventAndFilesFlow = intrusionRepository.observeEventById(eventId)
        .mapLatest { event ->
            if (event == null) {
                null to emptyList()
            } else {
                val files = intrusionRepository.getEvidenceFilesForEvent(event.id)
                    .getOrElse { emptyList() }
                event to files
            }
        }

    private val settingsFlow = settingsRepository.settings
        .catch { throwable ->
            if (throwable is CancellationException) throw throwable
            emit(SecuritySettings())
        }

    val uiState: StateFlow<EventDetailUiState> = combine(
        eventAndFilesFlow,
        settingsFlow,
        deletingState,
        sendingTelegramState,
        telegramFeedbackState,
    ) { (event, files), settings, isDeleting, isSendingTelegram, telegramFeedback ->
        val isTelegramConfigured = settings.telegramEnabled &&
            !settings.telegramBotToken.isNullOrBlank() &&
            !settings.telegramChatId.isNullOrBlank()
        EventDetailUiState(
            event = event,
            evidenceFiles = files,
            telegramConfigured = isTelegramConfigured,
            telegramChatId = settings.telegramChatId,
            isSendingTelegram = isSendingTelegram,
            telegramFeedback = telegramFeedback,
            isLoading = false,
            isDeleting = isDeleting,
            notFound = event == null,
        )
    }
        .catch { throwable ->
            if (throwable is CancellationException) throw throwable
            emit(
                EventDetailUiState(
                    event = null,
                    evidenceFiles = emptyList(),
                    telegramConfigured = false,
                    telegramChatId = null,
                    isSendingTelegram = sendingTelegramState.value,
                    telegramFeedback = telegramFeedbackState.value,
                    isLoading = false,
                    isDeleting = deletingState.value,
                    notFound = true,
                ),
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = EventDetailUiState(isLoading = true),
        )

    fun onOpenLocationInMaps() {
        viewModelScope.launch {
            val event = uiState.value.event
                ?: intrusionRepository.observeEventById(eventId).firstOrNull()
                ?: return@launch
            val latitude = event.latitude ?: return@launch
            val longitude = event.longitude ?: return@launch
            if (!latitude.isFinite() || !longitude.isFinite()) return@launch
            _effects.send(EventDetailEffect.OpenLocationInMaps(latitude, longitude))
        }
    }

    fun onSendTelegramAlert() {
        if (sendingTelegramState.value) return
        viewModelScope.launch {
            sendingTelegramState.value = true
            telegramFeedbackState.value = EventDetailTelegramFeedback.NONE
            try {
                val result = sendTelegramAlertUseCase(eventId)
                if (result.isSuccess) {
                    val latestStatus = intrusionRepository.observeEventById(eventId)
                        .firstOrNull()
                        ?.telegramStatus
                    telegramFeedbackState.value = if (latestStatus == TelegramAlertStatus.SENT) {
                        EventDetailTelegramFeedback.SENT
                    } else {
                        EventDetailTelegramFeedback.NONE
                    }
                } else {
                    telegramFeedbackState.value = EventDetailTelegramFeedback.FAILED
                    _effects.send(EventDetailEffect.ShowTelegramError)
                }
            } finally {
                sendingTelegramState.value = false
            }
        }
    }

    fun onDeleteConfirmed() {
        if (deletingState.value) return
        viewModelScope.launch {
            deletingState.value = true
            try {
                val result = deleteEventUseCase(eventId)
                if (result.isSuccess) {
                    _effects.send(EventDetailEffect.NavigateBack)
                } else {
                    _effects.send(EventDetailEffect.ShowDeleteError)
                }
            } finally {
                deletingState.value = false
            }
        }
    }
}
