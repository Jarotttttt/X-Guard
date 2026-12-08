package com.xguard.app.worker.telegram

fun interface TelegramAlertEnqueuer {
    fun enqueueAlert(eventId: String)
}
