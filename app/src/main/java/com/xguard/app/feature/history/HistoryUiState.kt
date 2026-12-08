package com.xguard.app.feature.history

import com.xguard.app.domain.model.DateFilter
import com.xguard.app.domain.model.IntrusionEvent

data class HistoryUiState(
    val selectedFilter: DateFilter = DateFilter.All,
    val events: List<IntrusionEvent> = emptyList(),
    val isSelectionMode: Boolean = false,
    val selectedEventIds: Set<String> = emptySet(),
    val isDeleting: Boolean = false,
    val isLoading: Boolean = false,
)
