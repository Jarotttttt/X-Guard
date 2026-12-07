package com.xguard.app.domain.usecase

import com.xguard.app.core.common.suspendRunCatching
import com.xguard.app.domain.repository.IntrusionRepository

class DeleteEventUseCase(
    private val intrusionRepository: IntrusionRepository,
) {
    suspend operator fun invoke(eventId: String): Result<Unit> = suspendRunCatching {
        intrusionRepository.deleteEvent(eventId).getOrThrow()
    }
}
