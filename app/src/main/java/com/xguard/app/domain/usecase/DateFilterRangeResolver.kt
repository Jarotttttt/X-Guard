package com.xguard.app.domain.usecase

import com.xguard.app.core.common.Clock
import com.xguard.app.domain.model.DateFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class TimeRange(
    val startMillis: Long?,
    val endMillis: Long?,
)

class DateFilterRangeResolver(
    private val clock: Clock,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    fun resolve(filter: DateFilter): TimeRange {
        val now = clock.nowMillis()
        return when (filter) {
            DateFilter.All -> TimeRange(startMillis = null, endMillis = null)
            DateFilter.Today -> {
                val today = Instant.ofEpochMilli(now).atZone(zoneId).toLocalDate()
                localDayBounds(startDate = today, endDate = today)
            }
            DateFilter.Last7Days -> TimeRange(
                startMillis = now - 7L * DAY_IN_MILLIS,
                endMillis = null,
            )
            DateFilter.Last30Days -> TimeRange(
                startMillis = now - 30L * DAY_IN_MILLIS,
                endMillis = null,
            )
            is DateFilter.CustomRange -> {
                val normalizedStartMillis = minOf(filter.startMillis, filter.endMillis)
                val normalizedEndMillis = maxOf(filter.startMillis, filter.endMillis)
                // Material 3 DateRangePicker returns UTC-midnight millis for selected calendar dates.
                val startDate = Instant.ofEpochMilli(normalizedStartMillis)
                    .atZone(ZoneOffset.UTC)
                    .toLocalDate()
                val endDate = Instant.ofEpochMilli(normalizedEndMillis)
                    .atZone(ZoneOffset.UTC)
                    .toLocalDate()
                localDayBounds(startDate = startDate, endDate = endDate)
            }
        }
    }

    private fun localDayBounds(
        startDate: LocalDate,
        endDate: LocalDate,
    ): TimeRange {
        val startMillis = startDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endMillis = endDate.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1L
        return TimeRange(startMillis = startMillis, endMillis = endMillis)
    }

    private companion object {
        const val DAY_IN_MILLIS = 86_400_000L
    }
}
