package com.xguard.app.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.xguard.app.core.common.DataError
import com.xguard.app.core.common.DispatchersProvider
import com.xguard.app.core.datastore.PreferencesKeys
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.repository.SettingsRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class SettingsRepositoryImpl(
    private val dataStore: DataStore<Preferences>,
    private val dispatchers: DispatchersProvider,
) : SettingsRepository {

    override val settings: Flow<SecuritySettings> =
        dataStore.data
            .catch { e ->
                if (e is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw e
                }
            }
            .map { prefs -> prefs.toSecuritySettings() }
            .flowOn(dispatchers.io)

    override suspend fun getCurrentSettings(): Result<SecuritySettings> =
        runLocalOperation {
            settings.first()
        }

    override suspend fun setOnboardingCompleted(completed: Boolean): Result<Unit> =
        editPreferences { prefs ->
            prefs[PreferencesKeys.ONBOARDING_COMPLETED] = completed
        }

    override suspend fun setProtectionEnabled(enabled: Boolean): Result<Unit> =
        editPreferences { prefs ->
            prefs[PreferencesKeys.PROTECTION_ENABLED] = enabled
        }

    override suspend fun setAttemptThreshold(threshold: Int): Result<Unit> =
        editPreferences { prefs ->
            prefs[PreferencesKeys.ATTEMPT_THRESHOLD] = SecuritySettings.normalizeThreshold(threshold)
        }

    override suspend fun setAlarmEnabled(enabled: Boolean): Result<Unit> =
        editPreferences { prefs ->
            prefs[PreferencesKeys.ALARM_ENABLED] = enabled
        }

    override suspend fun updateAlarmSound(soundUri: String?): Result<Int> =
        runLocalOperation {
            val updatedPrefs = dataStore.edit { prefs ->
                val currentVersion = (prefs[PreferencesKeys.ALARM_CHANNEL_VERSION]
                    ?: DEFAULT_ALARM_CHANNEL_VERSION)
                    .coerceAtLeast(DEFAULT_ALARM_CHANNEL_VERSION)
                prefs[PreferencesKeys.ALARM_CHANNEL_VERSION] = currentVersion + 1
                when (soundUri) {
                    null -> prefs.remove(PreferencesKeys.ALARM_SOUND_URI)
                    SecuritySettings.SILENT_SOUND_URI ->
                        prefs[PreferencesKeys.ALARM_SOUND_URI] = SecuritySettings.SILENT_SOUND_URI
                    else -> prefs[PreferencesKeys.ALARM_SOUND_URI] = soundUri
                }
            }
            updatedPrefs[PreferencesKeys.ALARM_CHANNEL_VERSION]
                ?: (DEFAULT_ALARM_CHANNEL_VERSION + 1)
        }

    override suspend fun setRetentionDays(days: Int): Result<Unit> =
        editPreferences { prefs ->
            prefs[PreferencesKeys.RETENTION_DAYS] = SecuritySettings.normalizeRetentionDays(days)
        }

    override suspend fun setLocationEnabled(enabled: Boolean): Result<Unit> =
        editPreferences { prefs ->
            prefs[PreferencesKeys.LOCATION_ENABLED] = enabled
        }

    override suspend fun setEmailEnabled(enabled: Boolean): Result<Unit> =
        editPreferences { prefs ->
            prefs[PreferencesKeys.EMAIL_ENABLED] = enabled
        }

    override suspend fun setEmailRecipient(recipient: String?): Result<Unit> =
        editPreferences { prefs ->
            val trimmed = recipient?.trim()
            if (trimmed.isNullOrBlank()) {
                prefs.remove(PreferencesKeys.EMAIL_RECIPIENT)
            } else {
                prefs[PreferencesKeys.EMAIL_RECIPIENT] = trimmed
            }
        }

    override suspend fun recordSessionFailedAttempt(
        attemptCount: Int,
        timestamp: Long,
    ): Result<Unit> = editPreferences { prefs ->
        prefs[PreferencesKeys.SESSION_FAILED_ATTEMPTS] = attemptCount.coerceAtLeast(0)
        if (prefs[PreferencesKeys.SESSION_STARTED_AT] == null) {
            prefs[PreferencesKeys.SESSION_STARTED_AT] = timestamp
        }
    }

    override suspend fun clearFailedSession(succeededAt: Long): Result<Unit> =
        editPreferences { prefs ->
            prefs[PreferencesKeys.SESSION_FAILED_ATTEMPTS] = 0
            prefs.remove(PreferencesKeys.SESSION_STARTED_AT)
            prefs[PreferencesKeys.LAST_AUTH_SUCCESS_AT] = succeededAt
        }

    override suspend fun resetAll(): Result<Unit> =
        editPreferences { prefs ->
            prefs.clear()
        }

    private suspend inline fun editPreferences(
        crossinline transform: (MutablePreferences) -> Unit,
    ): Result<Unit> = runLocalOperation {
        dataStore.edit { prefs -> transform(prefs) }
    }

    private suspend inline fun <T> runLocalOperation(
        crossinline block: suspend () -> T,
    ): Result<T> = withContext(dispatchers.io) {
        try {
            Result.success(block())
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (e: IOException) {
            Result.failure(DataError.Local(cause = e))
        } catch (e: SecurityException) {
            Result.failure(DataError.Local(cause = e))
        }
    }

    private fun Preferences.toSecuritySettings(): SecuritySettings = SecuritySettings(
        onboardingCompleted = this[PreferencesKeys.ONBOARDING_COMPLETED] ?: false,
        protectionEnabled = this[PreferencesKeys.PROTECTION_ENABLED] ?: false,
        attemptThreshold = SecuritySettings.normalizeThreshold(
            this[PreferencesKeys.ATTEMPT_THRESHOLD] ?: SecuritySettings.DEFAULT_THRESHOLD,
        ),
        alarmEnabled = this[PreferencesKeys.ALARM_ENABLED] ?: true,
        alarmSoundUri = this[PreferencesKeys.ALARM_SOUND_URI],
        alarmChannelVersion = (this[PreferencesKeys.ALARM_CHANNEL_VERSION] ?: DEFAULT_ALARM_CHANNEL_VERSION)
            .coerceAtLeast(DEFAULT_ALARM_CHANNEL_VERSION),
        retentionDays = SecuritySettings.normalizeRetentionDays(
            this[PreferencesKeys.RETENTION_DAYS] ?: SecuritySettings.DEFAULT_RETENTION_DAYS,
        ),
        sessionFailedAttempts = (this[PreferencesKeys.SESSION_FAILED_ATTEMPTS] ?: 0).coerceAtLeast(0),
        sessionStartedAt = this[PreferencesKeys.SESSION_STARTED_AT],
        lastAuthSuccessAt = this[PreferencesKeys.LAST_AUTH_SUCCESS_AT],
        locationEnabled = this[PreferencesKeys.LOCATION_ENABLED] ?: false,
        emailEnabled = this[PreferencesKeys.EMAIL_ENABLED] ?: false,
        emailRecipient = this[PreferencesKeys.EMAIL_RECIPIENT]?.trim()?.takeIf { it.isNotEmpty() },
    )

    private companion object {
        const val DEFAULT_ALARM_CHANNEL_VERSION = 1
    }
}
