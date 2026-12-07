package com.xguard.app.domain.usecase

import com.xguard.app.domain.model.DateFilter
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.repository.IntrusionRepository
import kotlinx.coroutines.flow.Flow

class GetHistoryUseCase(
    private val intrusionRepository: IntrusionRepository,
    private val rangeResolver: DateFilterRangeResolver,
) {
    operator fun invoke(filter: DateFilter): Flow<List<IntrusionEvent>> {
        val range = rangeResolver.resolve(filter)
        return intrusionRepository.observeEventsBetween(
            startMillis = range.startMillis,
            endMillis = range.endMillis,
        )
    }
}
