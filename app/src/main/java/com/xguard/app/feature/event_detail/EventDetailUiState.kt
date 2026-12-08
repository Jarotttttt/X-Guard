package com.xguard.app.feature.event_detail

import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent

data class EventDetailUiState(
    val event: IntrusionEvent? = null,
    val evidenceFiles: List<EvidenceFile> = emptyList(),
    val emailRecipient: String? = null,
    val isLoading: Boolean = false,
    val isDeleting: Boolean = false,
    val notFound: Boolean = false,
)
