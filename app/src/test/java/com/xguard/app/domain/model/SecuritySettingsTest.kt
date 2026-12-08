package com.xguard.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecuritySettingsTest {

    @Test
    fun `normalizeThreshold clamps values between 1 and 10`() {
        assertEquals(1, SecuritySettings.normalizeThreshold(0))
        assertEquals(1, SecuritySettings.normalizeThreshold(-5))
        assertEquals(5, SecuritySettings.normalizeThreshold(5))
        assertEquals(10, SecuritySettings.normalizeThreshold(42))
    }

    @Test
    fun `normalizeRetentionDays keeps 7 30 90 and defaults invalid values to 30`() {
        assertEquals(7, SecuritySettings.normalizeRetentionDays(7))
        assertEquals(30, SecuritySettings.normalizeRetentionDays(30))
        assertEquals(90, SecuritySettings.normalizeRetentionDays(90))
        assertEquals(30, SecuritySettings.normalizeRetentionDays(14))
    }

    @Test
    fun `default values match P0 specification`() {
        val settings = SecuritySettings()
        assertFalse(settings.onboardingCompleted)
        assertFalse(settings.protectionEnabled)
        assertEquals(3, settings.attemptThreshold)
        assertTrue(settings.alarmEnabled)
        assertNull(settings.alarmSoundUri)
        assertEquals(1, settings.alarmChannelVersion)
        assertEquals(30, settings.retentionDays)
        assertEquals(0, settings.sessionFailedAttempts)
        assertNull(settings.sessionStartedAt)
        assertNull(settings.lastAuthSuccessAt)
        assertFalse(settings.locationEnabled)
        assertFalse(settings.cameraEnabled)
        assertFalse(settings.telegramEnabled)
        assertNull(settings.telegramBotToken)
        assertNull(settings.telegramChatId)
        assertEquals("", SecuritySettings.SILENT_SOUND_URI)
    }
}
