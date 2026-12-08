package com.xguard.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.xguard.app.core.common.DataError
import com.xguard.app.core.common.DispatchersProvider
import com.xguard.app.core.datastore.PreferencesKeys
import com.xguard.app.core.datastore.SettingsDataStoreFactory
import com.xguard.app.core.security.PassthroughTokenCipher
import com.xguard.app.core.security.TokenCipher
import com.xguard.app.domain.model.SecuritySettings
import com.xguard.app.domain.repository.SettingsRepository
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SettingsRepositoryImplTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun `emits default SecuritySettings when DataStore is empty`() = runTest {
        val repository = createRepository(backgroundScope, testScheduler)

        repository.settings.test {
            assertEquals(SecuritySettings(), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }

        val current = repository.getCurrentSettings()
        assertTrue(current.isSuccess)
        assertEquals(SecuritySettings(), current.getOrNull())
    }

    @Test
    fun `setOnboardingCompleted setProtectionEnabled and setAlarmEnabled persist updates`() = runTest {
        val repository = createRepository(backgroundScope, testScheduler)

        assertTrue(repository.setOnboardingCompleted(true).isSuccess)
        assertTrue(repository.setProtectionEnabled(true).isSuccess)
        assertTrue(repository.setAlarmEnabled(false).isSuccess)

        repository.settings.test {
            val current = awaitItem()
            assertTrue(current.onboardingCompleted)
            assertTrue(current.protectionEnabled)
            assertFalse(current.alarmEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setAttemptThreshold clamps input and setRetentionDays normalizes to 7 30 90`() = runTest {
        val repository = createRepository(backgroundScope, testScheduler)

        assertTrue(repository.setAttemptThreshold(0).isSuccess)
        assertEquals(1, repository.getCurrentSettings().getOrThrow().attemptThreshold)

        assertTrue(repository.setAttemptThreshold(-5).isSuccess)
        assertEquals(1, repository.getCurrentSettings().getOrThrow().attemptThreshold)

        assertTrue(repository.setAttemptThreshold(42).isSuccess)
        assertEquals(10, repository.getCurrentSettings().getOrThrow().attemptThreshold)

        assertTrue(repository.setAttemptThreshold(5).isSuccess)
        assertEquals(5, repository.getCurrentSettings().getOrThrow().attemptThreshold)

        assertTrue(repository.setRetentionDays(7).isSuccess)
        assertEquals(7, repository.getCurrentSettings().getOrThrow().retentionDays)

        assertTrue(repository.setRetentionDays(90).isSuccess)
        assertEquals(90, repository.getCurrentSettings().getOrThrow().retentionDays)

        assertTrue(repository.setRetentionDays(14).isSuccess)
        assertEquals(30, repository.getCurrentSettings().getOrThrow().retentionDays)
    }

    @Test
    fun `setLocationEnabled setCameraEnabled and setTelegramEnabled persist updates`() = runTest {
        val repository = createRepository(backgroundScope, testScheduler)

        assertTrue(repository.setLocationEnabled(true).isSuccess)
        assertTrue(repository.setCameraEnabled(true).isSuccess)
        assertTrue(repository.setTelegramEnabled(true).isSuccess)

        val updated = repository.getCurrentSettings().getOrThrow()
        assertTrue(updated.locationEnabled)
        assertTrue(updated.cameraEnabled)
        assertTrue(updated.telegramEnabled)

        assertTrue(repository.setLocationEnabled(false).isSuccess)
        assertTrue(repository.setCameraEnabled(false).isSuccess)
        assertTrue(repository.setTelegramEnabled(false).isSuccess)

        val disabled = repository.getCurrentSettings().getOrThrow()
        assertFalse(disabled.locationEnabled)
        assertFalse(disabled.cameraEnabled)
        assertFalse(disabled.telegramEnabled)
    }

    @Test
    fun `setTelegramConfig encrypts botToken in DataStore decrypts on read trims inputs and clears blanks`() = runTest {
        val storeDir = tempFolder.newFolder()
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(storeDir, "xguard_settings.preferences_pb") },
        )
        val prefixCipher = object : TokenCipher {
            override fun encrypt(plainText: String): String = "ENC[$plainText]"
            override fun decrypt(cipherText: String): String {
                if (!cipherText.startsWith("ENC[") || !cipherText.endsWith("]")) {
                    throw AEADBadTagException("invalid ciphertext")
                }
                return cipherText.removePrefix("ENC[").removeSuffix("]")
            }
        }
        val repository = SettingsRepositoryImpl(
            dataStore = dataStore,
            dispatchers = testDispatchers(testScheduler),
            tokenCipher = prefixCipher,
        )

        assertTrue(repository.setTelegramConfig("  12345:AAH_SECRET_TOKEN \n ", "  -100998877  ").isSuccess)

        // Raw DataStore must hold encrypted token, never plaintext.
        val rawPrefs = dataStore.data.first()
        assertEquals("ENC[12345:AAH_SECRET_TOKEN]", rawPrefs[PreferencesKeys.TELEGRAM_BOT_TOKEN_ENCRYPTED])
        assertEquals("-100998877", rawPrefs[PreferencesKeys.TELEGRAM_CHAT_ID])

        val loaded = repository.getCurrentSettings().getOrThrow()
        assertEquals("12345:AAH_SECRET_TOKEN", loaded.telegramBotToken)
        assertEquals("-100998877", loaded.telegramChatId)

        // Blank values remove stored keys cleanly.
        assertTrue(repository.setTelegramConfig("   \t  ", "   ").isSuccess)
        val afterBlank = repository.getCurrentSettings().getOrThrow()
        assertNull(afterBlank.telegramBotToken)
        assertNull(afterBlank.telegramChatId)
        val prefsAfterBlank = dataStore.data.first()
        assertNull(prefsAfterBlank[PreferencesKeys.TELEGRAM_BOT_TOKEN_ENCRYPTED])
        assertNull(prefsAfterBlank[PreferencesKeys.TELEGRAM_CHAT_ID])

        // Corrupted / undecryptable ciphertext in DataStore safely yields null token instead of crashing.
        dataStore.updateData { prefs ->
            prefs.toMutablePreferences().apply {
                this[PreferencesKeys.TELEGRAM_BOT_TOKEN_ENCRYPTED] = "corrupted-payload"
            }
        }
        val afterCorrupt = repository.getCurrentSettings().getOrThrow()
        assertNull(afterCorrupt.telegramBotToken)
    }

    @Test
    fun `setTelegramConfig maps GeneralSecurityException from cipher to DataError Local`() = runTest {
        val failingCipher = object : TokenCipher {
            override fun encrypt(plainText: String): String = throw GeneralSecurityException("keystore locked")
            override fun decrypt(cipherText: String): String = plainTextFallback()
            private fun plainTextFallback(): String = ""
        }
        val storeDir = tempFolder.newFolder()
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(storeDir, "xguard_settings.preferences_pb") },
        )
        val repository = SettingsRepositoryImpl(
            dataStore = dataStore,
            dispatchers = testDispatchers(testScheduler),
            tokenCipher = failingCipher,
        )

        val result = repository.setTelegramConfig("123:secret", "456")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is DataError.Local)
        assertTrue(result.exceptionOrNull()?.cause is GeneralSecurityException)
    }

    @Test
    fun `updateAlarmSound updates URI and increments alarmChannelVersion`() = runTest {
        val repository = createRepository(backgroundScope, testScheduler)

        val firstVersion = repository.updateAlarmSound("content://media/internal/audio/media/42")
        assertTrue(firstVersion.isSuccess)
        assertEquals(2, firstVersion.getOrNull())

        val afterFirst = repository.getCurrentSettings().getOrThrow()
        assertEquals("content://media/internal/audio/media/42", afterFirst.alarmSoundUri)
        assertEquals(2, afterFirst.alarmChannelVersion)

        val secondVersion = repository.updateAlarmSound(SecuritySettings.SILENT_SOUND_URI)
        assertTrue(secondVersion.isSuccess)
        assertEquals(3, secondVersion.getOrNull())

        val afterSilent = repository.getCurrentSettings().getOrThrow()
        assertEquals(SecuritySettings.SILENT_SOUND_URI, afterSilent.alarmSoundUri)
        assertEquals(3, afterSilent.alarmChannelVersion)

        val thirdVersion = repository.updateAlarmSound(null)
        assertTrue(thirdVersion.isSuccess)
        assertEquals(4, thirdVersion.getOrNull())

        val afterDefault = repository.getCurrentSettings().getOrThrow()
        assertNull(afterDefault.alarmSoundUri)
        assertEquals(4, afterDefault.alarmChannelVersion)
    }

    @Test
    fun `recordSessionFailedAttempt keeps original sessionStartedAt across multiple failures and clearFailedSession clears both`() =
        runTest {
            val repository = createRepository(backgroundScope, testScheduler)

            assertTrue(repository.recordSessionFailedAttempt(attemptCount = 1, timestamp = 1_000L).isSuccess)
            val afterFirst = repository.getCurrentSettings().getOrThrow()
            assertEquals(1, afterFirst.sessionFailedAttempts)
            assertEquals(1_000L, afterFirst.sessionStartedAt)

            assertTrue(repository.recordSessionFailedAttempt(attemptCount = 2, timestamp = 2_500L).isSuccess)
            val afterSecond = repository.getCurrentSettings().getOrThrow()
            assertEquals(2, afterSecond.sessionFailedAttempts)
            assertEquals(1_000L, afterSecond.sessionStartedAt)

            assertTrue(repository.clearFailedSession(succeededAt = 5_000L).isSuccess)
            val afterClear = repository.getCurrentSettings().getOrThrow()
            assertEquals(0, afterClear.sessionFailedAttempts)
            assertNull(afterClear.sessionStartedAt)
            assertEquals(5_000L, afterClear.lastAuthSuccessAt)

            assertTrue(repository.recordSessionFailedAttempt(attemptCount = 1, timestamp = 9_000L).isSuccess)
            val nextSession = repository.getCurrentSettings().getOrThrow()
            assertEquals(1, nextSession.sessionFailedAttempts)
            assertEquals(9_000L, nextSession.sessionStartedAt)
        }

    @Test
    fun `resetAll clears preferences back to defaults`() = runTest {
        val repository = createRepository(backgroundScope, testScheduler)

        repository.setOnboardingCompleted(true).getOrThrow()
        repository.setProtectionEnabled(true).getOrThrow()
        repository.setAttemptThreshold(7).getOrThrow()
        repository.setAlarmEnabled(false).getOrThrow()
        repository.updateAlarmSound("content://alarm/custom").getOrThrow()
        repository.setRetentionDays(90).getOrThrow()
        repository.setLocationEnabled(true).getOrThrow()
        repository.setCameraEnabled(true).getOrThrow()
        repository.setTelegramEnabled(true).getOrThrow()
        repository.setTelegramConfig("123:token", "987654").getOrThrow()
        repository.recordSessionFailedAttempt(attemptCount = 3, timestamp = 1_500L).getOrThrow()
        repository.clearFailedSession(succeededAt = 2_500L).getOrThrow()
        repository.recordSessionFailedAttempt(attemptCount = 1, timestamp = 3_500L).getOrThrow()

        val resetResult = repository.resetAll()
        assertTrue(resetResult.isSuccess)

        repository.settings.test {
            assertEquals(SecuritySettings(), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `recovers from IOException with default settings but rethrows non-IOException`() = runTest {
        val ioFailingDataStore = FakeDataStore(
            dataFlow = flow { throw IOException("corrupt read") },
        )
        val ioRepository = SettingsRepositoryImpl(
            dataStore = ioFailingDataStore,
            dispatchers = testDispatchers(testScheduler),
            tokenCipher = PassthroughTokenCipher,
        )

        ioRepository.settings.test {
            assertEquals(SecuritySettings(), awaitItem())
            awaitComplete()
        }

        val currentOnIo = ioRepository.getCurrentSettings()
        assertTrue(currentOnIo.isSuccess)
        assertEquals(SecuritySettings(), currentOnIo.getOrNull())

        val illegalStateDataStore = FakeDataStore(
            dataFlow = flow { throw IllegalStateException("unexpected state") },
        )
        val illegalRepository = SettingsRepositoryImpl(
            dataStore = illegalStateDataStore,
            dispatchers = testDispatchers(testScheduler),
            tokenCipher = PassthroughTokenCipher,
        )

        illegalRepository.settings.test {
            val error = awaitError()
            assertTrue(error is IllegalStateException)
        }
    }

    @Test
    fun `maps IOException and SecurityException to DataError Local and rethrows CancellationException`() = runTest {
        val ioWriteRepo = SettingsRepositoryImpl(
            dataStore = FakeDataStore(
                onUpdate = { throw IOException("disk full") },
            ),
            dispatchers = testDispatchers(testScheduler),
            tokenCipher = PassthroughTokenCipher,
        )
        val ioWriteResult = ioWriteRepo.setProtectionEnabled(true)
        assertTrue(ioWriteResult.isFailure)
        assertTrue(ioWriteResult.exceptionOrNull() is DataError.Local)
        assertTrue(ioWriteResult.exceptionOrNull()?.cause is IOException)

        val securityWriteRepo = SettingsRepositoryImpl(
            dataStore = FakeDataStore(
                onUpdate = { throw SecurityException("permission denied") },
            ),
            dispatchers = testDispatchers(testScheduler),
            tokenCipher = PassthroughTokenCipher,
        )
        val securityWriteResult = securityWriteRepo.updateAlarmSound("content://tone")
        assertTrue(securityWriteResult.isFailure)
        assertTrue(securityWriteResult.exceptionOrNull() is DataError.Local)
        assertTrue(securityWriteResult.exceptionOrNull()?.cause is SecurityException)

        val securityReadRepo = SettingsRepositoryImpl(
            dataStore = FakeDataStore(
                dataFlow = flow { throw SecurityException("denied") },
            ),
            dispatchers = testDispatchers(testScheduler),
            tokenCipher = PassthroughTokenCipher,
        )
        val securityReadResult = securityReadRepo.getCurrentSettings()
        assertTrue(securityReadResult.isFailure)
        assertTrue(securityReadResult.exceptionOrNull() is DataError.Local)
        assertTrue(securityReadResult.exceptionOrNull()?.cause is SecurityException)

        val cancellingRepo = SettingsRepositoryImpl(
            dataStore = FakeDataStore(
                onUpdate = { throw CancellationException("cancelled") },
            ),
            dispatchers = testDispatchers(testScheduler),
            tokenCipher = PassthroughTokenCipher,
        )
        var rethrown = false
        try {
            cancellingRepo.resetAll()
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }

    @Test
    fun `SettingsDataStoreFactory creates xguard_settings preferences_pb in standard app filesDir`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataStore = SettingsDataStoreFactory.create(context = context, scope = backgroundScope)
        val repository: SettingsRepository = SettingsRepositoryImpl(
            dataStore = dataStore,
            dispatchers = testDispatchers(testScheduler),
            tokenCipher = PassthroughTokenCipher,
        )

        repository.setOnboardingCompleted(true).getOrThrow()
        assertTrue(repository.getCurrentSettings().getOrThrow().onboardingCompleted)

        val expectedFile = File(context.filesDir, "datastore/xguard_settings.preferences_pb")
        assertTrue(expectedFile.exists())
        assertFalse(expectedFile.canonicalPath.contains("device_protected"))
    }

    private fun createRepository(
        scope: CoroutineScope,
        scheduler: TestCoroutineScheduler,
    ): SettingsRepository {
        val storeDir = tempFolder.newFolder()
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(storeDir, "xguard_settings.preferences_pb") },
        )
        return SettingsRepositoryImpl(
            dataStore = dataStore,
            dispatchers = testDispatchers(scheduler),
            tokenCipher = PassthroughTokenCipher,
        )
    }

    private fun testDispatchers(scheduler: TestCoroutineScheduler): DispatchersProvider {
        val dispatcher = StandardTestDispatcher(scheduler)
        return object : DispatchersProvider {
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
            override val main: CoroutineDispatcher = dispatcher
        }
    }

    private class FakeDataStore(
        private val dataFlow: Flow<Preferences> = flow { emit(emptyPreferences()) },
        private val onUpdate: suspend (Preferences) -> Preferences = { it },
    ) : DataStore<Preferences> {
        override val data: Flow<Preferences>
            get() = dataFlow

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            onUpdate(transform(emptyPreferences()))
    }
}
