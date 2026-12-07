package com.xguard.app.domain.model

sealed interface DateFilter {
    data object All : DateFilter
    data object Today : DateFilter
    data object Last7Days : DateFilter
    data object Last30Days : DateFilter
    data class CustomRange(val startMillis: Long, val endMillis: Long) : DateFilter
}
