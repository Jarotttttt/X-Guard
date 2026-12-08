package com.xguard.app.domain.repository

import com.xguard.app.domain.model.SecuritySettings
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<SecuritySettings>
    suspend fun getCurrentSettings(): Result<SecuritySettings>
    suspend fun setOnboardingCompleted(completed: Boolean): Result<Unit>
    suspend fun setProtectionEnabled(enabled: Boolean): Result<Unit>
    suspend fun setAttemptThreshold(threshold: Int): Result<Unit>
    suspend fun setAlarmEnabled(enabled: Boolean): Result<Unit>
    suspend fun updateAlarmSound(soundUri: String?): Result<Int>
    suspend fun setRetentionDays(days: Int): Result<Unit>
    suspend fun setLocationEnabled(enabled: Boolean): Result<Unit>
    suspend fun setEmailEnabled(enabled: Boolean): Result<Unit>
    suspend fun setEmailRecipient(recipient: String?): Result<Unit>
    suspend fun recordSessionFailedAttempt(attemptCount: Int, timestamp: Long): Result<Unit>
    suspend fun clearFailedSession(succeededAt: Long): Result<Unit>
    suspend fun resetAll(): Result<Unit>
}
