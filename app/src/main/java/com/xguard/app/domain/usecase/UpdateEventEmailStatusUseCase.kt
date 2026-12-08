package com.xguard.app.domain.usecase

import com.xguard.app.core.common.suspendRunCatching
import com.xguard.app.domain.model.EmailStatus
import com.xguard.app.domain.repository.IntrusionRepository

class UpdateEventEmailStatusUseCase(
    private val intrusionRepository: IntrusionRepository,
) {
    suspend operator fun invoke(
        eventId: String,
        status: EmailStatus,
    ): Result<Unit> = suspendRunCatching {
        intrusionRepository.updateEmailStatus(eventId, status).getOrThrow()
    }
}
