package com.xguard.app.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xguard.app.domain.model.DateFilter
import com.xguard.app.domain.usecase.DeleteEventUseCase
import com.xguard.app.domain.usecase.GetHistoryUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface HistoryEffect {
    data class NavigateToEventDetail(val eventId: String) : HistoryEffect
}

class HistoryViewModel(
    private val getHistoryUseCase: GetHistoryUseCase,
    private val deleteEventUseCase: DeleteEventUseCase? = null,
) : ViewModel() {

    private val selectedFilterState = MutableStateFlow<DateFilter>(DateFilter.All)
    private val selectionModeState = MutableStateFlow(false)
    private val selectedIdsState = MutableStateFlow<Set<String>>(emptySet())
    private val deletingState = MutableStateFlow(false)

    private val _effects = Channel<HistoryEffect>(Channel.BUFFERED)
    val effects: Flow<HistoryEffect> = _effects.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val filteredEventsFlow = selectedFilterState
        .flatMapLatest { filter ->
            getHistoryUseCase(filter)
                .map { events -> filter to events }
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    emit(filter to emptyList())
                }
        }

    val uiState: StateFlow<HistoryUiState> = combine(
        filteredEventsFlow,
        selectionModeState,
        selectedIdsState,
        deletingState,
    ) { (filter, events), isSelectionMode, selectedIds, isDeleting ->
        val validIds = events.map { it.id }.toSet()
        val prunedSelection = selectedIds.intersect(validIds)
        HistoryUiState(
            selectedFilter = filter,
            events = events,
            isSelectionMode = isSelectionMode && events.isNotEmpty(),
            selectedEventIds = if (isSelectionMode && events.isNotEmpty()) prunedSelection else emptySet(),
            isDeleting = isDeleting,
            isLoading = false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HistoryUiState(isLoading = true),
    )

    fun onSelectFilter(filter: DateFilter) {
        selectedFilterState.value = filter
    }

    fun onEventClick(eventId: String) {
        if (selectionModeState.value) {
            onToggleEventSelection(eventId)
            return
        }
        viewModelScope.launch {
            _effects.send(HistoryEffect.NavigateToEventDetail(eventId))
        }
    }

    fun onEnterSelectionMode(initialEventId: String? = null) {
        selectionModeState.value = true
        if (initialEventId != null) {
            selectedIdsState.value = selectedIdsState.value + initialEventId
        }
    }

    fun onToggleEventSelection(eventId: String) {
        val current = selectedIdsState.value
        selectedIdsState.value = if (eventId in current) {
            current - eventId
        } else {
            current + eventId
        }
    }

    fun onSelectAll() {
        val allIds = uiState.value.events.map { it.id }.toSet()
        if (allIds.isEmpty()) return
        selectionModeState.value = true
        selectedIdsState.value = if (selectedIdsState.value.containsAll(allIds)) {
            emptySet()
        } else {
            allIds
        }
    }

    fun onExitSelectionMode() {
        selectionModeState.value = false
        selectedIdsState.value = emptySet()
    }

    fun onDeleteSingleEvent(eventId: String) {
        val useCase = deleteEventUseCase ?: return
        viewModelScope.launch {
            selectedIdsState.value = selectedIdsState.value - eventId
            useCase(eventId)
        }
    }

    fun onDeleteSelectedEvents() {
        val useCase = deleteEventUseCase ?: return
        val idsToDelete = uiState.value.selectedEventIds.toList()
        if (idsToDelete.isEmpty() || deletingState.value) return
        viewModelScope.launch {
            deletingState.value = true
            try {
                idsToDelete.forEach { id ->
                    useCase(id)
                }
                selectionModeState.value = false
                selectedIdsState.value = emptySet()
            } finally {
                deletingState.value = false
            }
        }
    }
}
