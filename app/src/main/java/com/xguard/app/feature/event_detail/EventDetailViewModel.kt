package com.xguard.app.feature.event_detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.usecase.DeleteEventUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface EventDetailEffect {
    data object NavigateBack : EventDetailEffect
    data object ShowDeleteError : EventDetailEffect
}

class EventDetailViewModel(
    private val eventId: String,
    private val intrusionRepository: IntrusionRepository,
    private val deleteEventUseCase: DeleteEventUseCase,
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

    val uiState: StateFlow<EventDetailUiState> = combine(
        eventAndFilesFlow,
        deletingState,
    ) { (event, files), isDeleting ->
        EventDetailUiState(
            event = event,
            evidenceFiles = files,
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
