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
import com.xguard.app.domain.model.EmailStatus
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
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
    fun `displays factual timestamp failed attempt count alarm status Break-in time and P0 placeholders`() {
        val event = IntrusionEvent(
            id = "evt-detail-1",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 4,
            unlockedAfterTimestamp = 1_765_100_180_000L,
            alarmStatus = AlarmStatus.TRIGGERED,
            photoStatus = PhotoStatus.NOT_ENABLED,
            emailStatus = EmailStatus.NOT_CONFIGURED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                EventDetailScreen(
                    state = EventDetailUiState(event = event),
                    onBack = {},
                    onDeleteConfirmed = {},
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
        composeTestRule.onNodeWithText("Lokasi Perangkat").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Notifikasi Email").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Belum dikonfigurasi — hadir di P1")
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
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Kembali").performClick()
        assertTrue(backClicked)
    }
}
