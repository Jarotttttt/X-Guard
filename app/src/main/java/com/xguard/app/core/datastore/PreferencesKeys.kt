package com.xguard.app.core.datastore

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

object PreferencesKeys {
    val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    val PROTECTION_ENABLED = booleanPreferencesKey("protection_enabled")
    val ATTEMPT_THRESHOLD = intPreferencesKey("attempt_threshold")
    val ALARM_ENABLED = booleanPreferencesKey("alarm_enabled")
    val ALARM_SOUND_URI = stringPreferencesKey("alarm_sound_uri")
    val ALARM_CHANNEL_VERSION = intPreferencesKey("alarm_channel_version")
    val ALARM_DURATION_MINUTES = intPreferencesKey("alarm_duration_minutes")
    val RETENTION_DAYS = intPreferencesKey("retention_days")
    val SESSION_FAILED_ATTEMPTS = intPreferencesKey("session_failed_attempts")
    val SESSION_STARTED_AT = longPreferencesKey("session_started_at")
    val LAST_AUTH_SUCCESS_AT = longPreferencesKey("last_auth_success_at")
    val LOCATION_ENABLED = booleanPreferencesKey("location_enabled")
    val CAMERA_ENABLED = booleanPreferencesKey("camera_enabled")
    val CAMERA_CAPTURE_MODE = stringPreferencesKey("camera_capture_mode")
    val TELEGRAM_ENABLED = booleanPreferencesKey("telegram_enabled")
    val TELEGRAM_BOT_TOKEN_ENCRYPTED = stringPreferencesKey("telegram_bot_token_encrypted")
    val TELEGRAM_CHAT_ID = stringPreferencesKey("telegram_chat_id")
}
