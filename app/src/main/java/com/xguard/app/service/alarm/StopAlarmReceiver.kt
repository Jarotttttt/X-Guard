package com.xguard.app.service.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xguard.app.XGuardApplication

class StopAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_STOP_ALARM) return
        val app = context.applicationContext as? XGuardApplication ?: return
        app.container.securityAlarmService.cancelAllAlarms()
    }

    companion object {
        const val ACTION_STOP_ALARM = "com.xguard.app.action.STOP_ALARM"
    }
}
