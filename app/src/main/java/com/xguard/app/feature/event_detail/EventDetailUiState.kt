package com.xguard.app.feature.event_detail

import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent

enum class EventDetailTelegramFeedback {
    NONE,
    SENT,
    FAILED,
}

data class EventDetailUiState(
    val event: IntrusionEvent? = null,
    val evidenceFiles: List<EvidenceFile> = emptyList(),
    val telegramConfigured: Boolean = false,
    val telegramChatId: String? = null,
    val isSendingTelegram: Boolean = false,
    val telegramFeedback: EventDetailTelegramFeedback = EventDetailTelegramFeedback.NONE,
    val isLoading: Boolean = false,
    val isDeleting: Boolean = false,
    val notFound: Boolean = false,
)
