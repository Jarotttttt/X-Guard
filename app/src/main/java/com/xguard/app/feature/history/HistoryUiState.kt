package com.xguard.app.feature.history

import com.xguard.app.domain.model.DateFilter
import com.xguard.app.domain.model.IntrusionEvent

data class HistoryUiState(
    val selectedFilter: DateFilter = DateFilter.All,
    val events: List<IntrusionEvent> = emptyList(),
    val isLoading: Boolean = false,
)
