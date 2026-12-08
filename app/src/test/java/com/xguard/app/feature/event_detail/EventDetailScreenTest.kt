package com.xguard.app.feature.event_detail

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.service.location.LocationSnapshot
import com.xguard.app.ui.theme.XGuardTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class EventDetailScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `displays factual timestamp failed attempt count alarm status Break-in time and location telegram sections`() {
        val event = IntrusionEvent(
            id = "evt-detail-1",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 4,
            unlockedAfterTimestamp = 1_765_100_180_000L,
            alarmStatus = AlarmStatus.TRIGGERED,
            photoStatus = PhotoStatus.NOT_ENABLED,
            telegramStatus = TelegramAlertStatus.NOT_CONFIGURED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                EventDetailScreen(
                    state = EventDetailUiState(event = event),
                    onBack = {},
                    onDeleteConfirmed = {},
                    onOpenLocationInMaps = {},
                    onSendTelegramAlert = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Detail Kejadian").assertIsDisplayed()
        composeTestRule.onNodeWithText("4 percobaan autentikasi gagal").assertIsDisplayed()
        composeTestRule.onNodeWithText("Alarm dipicu").assertIsDisplayed()
        composeTestRule.onNodeWithText("Indikator Break-in").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Perangkat berhasil dibuka pukul", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Foto Penyusup").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Lokasi Kejadian").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Fitur lokasi tidak aktif saat kejadian")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Peringatan Telegram").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Belum dikonfigurasi")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `does not display Break-in indicator when unlockedAfterTimestamp is null`() {
        val event = IntrusionEvent(
            id = "evt-detail-2",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 3,
            unlockedAfterTimestamp = null,
            alarmStatus = AlarmStatus.DISABLED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                EventDetailScreen(
                    state = EventDetailUiState(event = event),
                    onBack = {},
                    onDeleteConfirmed = {},
                    onOpenLocationInMaps = {},
                    onSendTelegramAlert = {},
                )
            }
        }

        composeTestRule.onNodeWithText("3 percobaan autentikasi gagal").assertIsDisplayed()
        composeTestRule.onNodeWithText("Alarm nonaktif").assertIsDisplayed()
        composeTestRule.onNodeWithText("Indikator Break-in").assertDoesNotExist()
    }

    @Test
    fun `confirmation dialog invokes onDeleteConfirmed only when confirmed`() {
        var deleteConfirmed = false
        val event = IntrusionEvent(
            id = "evt-detail-3",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 3,
            alarmStatus = AlarmStatus.TRIGGERED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                EventDetailScreen(
                    state = EventDetailUiState(event = event),
                    onBack = {},
                    onDeleteConfirmed = { deleteConfirmed = true },
                    onOpenLocationInMaps = {},
                    onSendTelegramAlert = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Hapus Kejadian").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Hapus Kejadian Ini?").assertIsDisplayed()
        composeTestRule.onNodeWithText("Batal").performClick()
        assertFalse(deleteConfirmed)

        composeTestRule.onNodeWithText("Hapus Kejadian").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Hapus").performClick()
        assertTrue(deleteConfirmed)
    }

    @Test
    fun `tapping back icon invokes onBack`() {
        var backClicked = false
        val event = IntrusionEvent(
            id = "evt-detail-4",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 3,
            alarmStatus = AlarmStatus.TRIGGERED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                EventDetailScreen(
                    state = EventDetailUiState(event = event),
                    onBack = { backClicked = true },
                    onDeleteConfirmed = {},
                    onOpenLocationInMaps = {},
                    onSendTelegramAlert = {},
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Kembali").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun `displays formatted location coordinates, accuracy, source, stale warning, and Buka di Peta action`() {
        var openMapsClicked = false
        val eventTime = 1_765_100_000_000L
        val event = IntrusionEvent(
            id = "evt-detail-loc",
            timestamp = eventTime,
            failedAttempts = 3,
            latitude = -6.200123,
            longitude = 106.816456,
            locationAccuracy = 18.7f,
            locationTimestamp = eventTime - LocationSnapshot.STALE_THRESHOLD_MILLIS - 60_000L,
            locationSource = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
            alarmStatus = AlarmStatus.TRIGGERED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                EventDetailScreen(
                    state = EventDetailUiState(event = event),
                    onBack = {},
                    onDeleteConfirmed = {},
                    onOpenLocationInMaps = { openMapsClicked = true },
                    onSendTelegramAlert = {},
                )
            }
        }

        composeTestRule.onNodeWithText("-6.200123, 106.816456").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("19 meter").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(LocationSnapshot.SOURCE_FUSED_LAST_KNOWN)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(
            "Lokasi terakhir yang tersedia (sudah kedaluwarsa, bukan lokasi real-time)",
        ).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Buka di Peta").performScrollTo().performClick()

        assertTrue(openMapsClicked)
    }

    @Test
    fun `displays factual null location status for permission denied and unavailable`() {
        val permissionDeniedEvent = IntrusionEvent(
            id = "evt-loc-denied",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 3,
            locationSource = LocationSnapshot.SOURCE_PERMISSION_DENIED,
            alarmStatus = AlarmStatus.TRIGGERED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                EventDetailScreen(
                    state = EventDetailUiState(event = permissionDeniedEvent),
                    onBack = {},
                    onDeleteConfirmed = {},
                    onOpenLocationInMaps = {},
                    onSendTelegramAlert = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Izin lokasi belum diberikan")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Buka di Peta").assertDoesNotExist()
    }

    @Test
    fun `displays Lokasi tidak tersedia when locationSource is SOURCE_UNAVAILABLE`() {
        val unavailableEvent = IntrusionEvent(
            id = "evt-loc-unavail",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 3,
            locationSource = LocationSnapshot.SOURCE_UNAVAILABLE,
            alarmStatus = AlarmStatus.TRIGGERED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                EventDetailScreen(
                    state = EventDetailUiState(event = unavailableEvent),
                    onBack = {},
                    onDeleteConfirmed = {},
                    onOpenLocationInMaps = {},
                    onSendTelegramAlert = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Lokasi tidak tersedia").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Buka di Peta").assertDoesNotExist()
    }

    @Test
    fun `displays TelegramAlertStatus, configured chatId, and invokes onSendTelegramAlert`() {
        var sendClicked = false
        val event = IntrusionEvent(
            id = "evt-tg-ui",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 3,
            alarmStatus = AlarmStatus.TRIGGERED,
            telegramStatus = TelegramAlertStatus.PENDING,
        )

        composeTestRule.setContent {
            XGuardTheme {
                EventDetailScreen(
                    state = EventDetailUiState(
                        event = event,
                        telegramConfigured = true,
                        telegramChatId = "-100999",
                    ),
                    onBack = {},
                    onDeleteConfirmed = {},
                    onOpenLocationInMaps = {},
                    onSendTelegramAlert = { sendClicked = true },
                )
            }
        }

        composeTestRule.onNodeWithText("Menunggu pengiriman").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("-100999").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Kirim Ulang ke Telegram").performScrollTo().performClick()

        assertTrue(sendClicked)
    }
}
