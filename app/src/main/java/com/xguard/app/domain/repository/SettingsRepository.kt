package com.xguard.app.domain.repository

import com.xguard.app.domain.model.CameraCaptureMode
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
    suspend fun setAlarmDurationMinutes(minutes: Int): Result<Unit> = Result.success(Unit)
    suspend fun setRetentionDays(days: Int): Result<Unit>
    suspend fun setLocationEnabled(enabled: Boolean): Result<Unit>
    suspend fun setCameraEnabled(enabled: Boolean): Result<Unit>
    suspend fun setCameraCaptureMode(mode: CameraCaptureMode): Result<Unit> = Result.success(Unit)
    suspend fun setTelegramEnabled(enabled: Boolean): Result<Unit>
    suspend fun setTelegramConfig(botToken: String?, chatId: String?): Result<Unit>
    suspend fun recordSessionFailedAttempt(attemptCount: Int, timestamp: Long): Result<Unit>
    suspend fun clearFailedSession(succeededAt: Long): Result<Unit>
    suspend fun resetAll(): Result<Unit>
}
