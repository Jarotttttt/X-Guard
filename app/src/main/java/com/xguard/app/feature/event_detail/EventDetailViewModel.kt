package com.xguard.app.feature.event_detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xguard.app.domain.model.EmailStatus
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.domain.usecase.DeleteEventUseCase
import com.xguard.app.domain.usecase.UpdateEventEmailStatusUseCase
import com.xguard.app.service.email.EmailReportDraft
import com.xguard.app.service.email.EmailReportFormatter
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
    data class OpenEmailComposer(val draft: EmailReportDraft) : EventDetailEffect
    data object ShowEmailComposerError : EventDetailEffect
}

class EventDetailViewModel(
    private val eventId: String,
    private val intrusionRepository: IntrusionRepository,
    private val settingsRepository: SettingsRepository,
    private val deleteEventUseCase: DeleteEventUseCase,
    private val emailReportFormatter: EmailReportFormatter,
    private val updateEventEmailStatusUseCase: UpdateEventEmailStatusUseCase,
) : ViewModel() {

    private val deletingState = MutableStateFlow(false)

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
    ) { (event, files), settings, isDeleting ->
        EventDetailUiState(
            event = event,
            evidenceFiles = files,
            emailRecipient = settings.emailRecipient,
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
                    emailRecipient = null,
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

    fun onSendEmailReport() {
        viewModelScope.launch {
            val event = uiState.value.event
                ?: intrusionRepository.observeEventById(eventId).firstOrNull()
                ?: return@launch
            val recipient = settingsRepository.getCurrentSettings()
                .getOrNull()
                ?.emailRecipient
                ?: uiState.value.emailRecipient
            val draft = emailReportFormatter.format(event, recipient)
            _effects.send(EventDetailEffect.OpenEmailComposer(draft))
        }
    }

    fun onEmailComposerLaunched() {
        viewModelScope.launch {
            updateEventEmailStatusUseCase(eventId, EmailStatus.SENT)
        }
    }

    fun onEmailComposerFailed() {
        viewModelScope.launch {
            updateEventEmailStatusUseCase(eventId, EmailStatus.FAILED)
            _effects.send(EventDetailEffect.ShowEmailComposerError)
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
