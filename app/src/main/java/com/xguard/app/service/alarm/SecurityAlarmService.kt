package com.xguard.app.service.alarm

import com.xguard.app.domain.model.SecuritySettings

interface SecurityAlarmService {
    fun triggerSecurityAlarm(
        eventId: String,
        failedAttempts: Int,
        settings: SecuritySettings,
    ): Result<Unit>

    fun triggerTestAlarm(settings: SecuritySettings): Result<Unit>

    fun cancelAllAlarms()

    companion object {
        const val EXTRA_EVENT_ID = "extra_event_id"
        const val TEST_ALARM_NOTIFICATION_ID = 9001
    }
}
