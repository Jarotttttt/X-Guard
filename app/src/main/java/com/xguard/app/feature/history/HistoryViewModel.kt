package com.xguard.app.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xguard.app.domain.model.DateFilter
import com.xguard.app.domain.usecase.GetHistoryUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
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
) : ViewModel() {

    private val selectedFilterState = MutableStateFlow<DateFilter>(DateFilter.All)

    private val _effects = Channel<HistoryEffect>(Channel.BUFFERED)
    val effects: Flow<HistoryEffect> = _effects.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<HistoryUiState> = selectedFilterState
        .flatMapLatest { filter ->
            getHistoryUseCase(filter)
                .map { events ->
                    HistoryUiState(
                        selectedFilter = filter,
                        events = events,
                        isLoading = false,
                    )
                }
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    emit(
                        HistoryUiState(
                            selectedFilter = filter,
                            events = emptyList(),
                            isLoading = false,
                        ),
                    )
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HistoryUiState(isLoading = true),
        )

    fun onSelectFilter(filter: DateFilter) {
        selectedFilterState.value = filter
    }

    fun onEventClick(eventId: String) {
        viewModelScope.launch {
            _effects.send(HistoryEffect.NavigateToEventDetail(eventId))
        }
    }
}
