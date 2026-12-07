package com.xguard.app.navigation

import android.net.Uri

object XGuardRoutes {
    const val ONBOARDING = "onboarding"
    const val DASHBOARD = "dashboard"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val EVENT_ID_ARG = "eventId"
    const val EVENT_DETAIL_PATTERN = "event_detail/{$EVENT_ID_ARG}"

    fun eventDetail(eventId: String): String = "event_detail/${Uri.encode(eventId)}"
}
