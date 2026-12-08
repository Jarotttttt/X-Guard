package com.xguard.app.feature.history

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.DateFilter
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.service.location.LocationSnapshot
import com.xguard.app.ui.theme.XGuardTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class HistoryScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `tapping filter chips invokes onSelectFilter with corresponding DateFilter`() {
        val selectedFilters = mutableListOf<DateFilter>()

        composeTestRule.setContent {
            XGuardTheme {
                HistoryScreen(
                    state = HistoryUiState(selectedFilter = DateFilter.All),
                    onSelectFilter = { selectedFilters.add(it) },
                    onEventClick = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Hari Ini").performClick()
        composeTestRule.onNodeWithText("7 Hari").performClick()
        composeTestRule.onNodeWithText("30 Hari").performClick()
        composeTestRule.onNodeWithText("Semua").performClick()

        assertEquals(
            listOf(
                DateFilter.Today,
                DateFilter.Last7Days,
                DateFilter.Last30Days,
                DateFilter.All,
            ),
            selectedFilters,
        )
    }

    @Test
    fun `selecting custom range in date picker invokes onSelectFilter with CustomRange`() {
        var selectedFilter: DateFilter? = null

        composeTestRule.setContent {
            XGuardTheme {
                HistoryScreen(
                    state = HistoryUiState(selectedFilter = DateFilter.All),
                    onSelectFilter = { selectedFilter = it },
                    onEventClick = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Pilih Tanggal").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Terapkan").assertIsDisplayed()

        composeTestRule.onAllNodes(hasText(" 10", substring = true) and hasClickAction())
            .onFirst()
            .performClick()
        composeTestRule.onAllNodes(hasText(" 15", substring = true) and hasClickAction())
            .onFirst()
            .performClick()
        composeTestRule.onNodeWithText("Terapkan").performClick()

        assertTrue(selectedFilter is DateFilter.CustomRange)
    }

    @Test
    fun `renders empty state cleanly when events list is empty`() {
        composeTestRule.setContent {
            XGuardTheme {
                HistoryScreen(
                    state = HistoryUiState(
                        selectedFilter = DateFilter.All,
                        events = emptyList(),
                        isLoading = false,
                    ),
                    onSelectFilter = {},
                    onEventClick = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Belum ada kejadian tercatat").assertIsDisplayed()
    }

    @Test
    fun `displays Break-in indicator when unlockedAfterTimestamp is present and invokes onEventClick`() {
        var clickedEventId: String? = null
        val breakInEvent = IntrusionEvent(
            id = "evt-breakin-99",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 4,
            unlockedAfterTimestamp = 1_765_100_120_000L,
            alarmStatus = AlarmStatus.TRIGGERED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                HistoryScreen(
                    state = HistoryUiState(
                        selectedFilter = DateFilter.All,
                        events = listOf(breakInEvent),
                    ),
                    onSelectFilter = {},
                    onEventClick = { clickedEventId = it },
                )
            }
        }

        composeTestRule.onNodeWithText("4 percobaan autentikasi gagal").assertIsDisplayed()
        composeTestRule.onNodeWithText("Break-in", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("4 percobaan autentikasi gagal").performClick()

        assertEquals("evt-breakin-99", clickedEventId)
    }

    @Test
    fun `displays Lokasi tersedia badge with alarm and Foto nonaktif badges for fresh location`() {
        val eventTime = 1_765_100_000_000L
        val event = IntrusionEvent(
            id = "evt-loc-fresh",
            timestamp = eventTime,
            failedAttempts = 3,
            latitude = -6.200000,
            longitude = 106.816666,
            locationAccuracy = 12f,
            locationTimestamp = eventTime - 60_000L,
            locationSource = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
            alarmStatus = AlarmStatus.TRIGGERED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                HistoryScreen(
                    state = HistoryUiState(
                        selectedFilter = DateFilter.All,
                        events = listOf(event),
                    ),
                    onSelectFilter = {},
                    onEventClick = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Alarm dipicu").assertIsDisplayed()
        composeTestRule.onNodeWithText("Lokasi tersedia").assertIsDisplayed()
        composeTestRule.onNodeWithText("Foto nonaktif").assertIsDisplayed()
    }

    @Test
    fun `displays Lokasi tersedia lama badge when location timestamp is stale`() {
        val eventTime = 1_765_100_000_000L
        val event = IntrusionEvent(
            id = "evt-loc-stale",
            timestamp = eventTime,
            failedAttempts = 3,
            latitude = -6.200000,
            longitude = 106.816666,
            locationTimestamp = eventTime - LocationSnapshot.STALE_THRESHOLD_MILLIS - 1_000L,
            locationSource = LocationSnapshot.SOURCE_FUSED_LAST_KNOWN,
            alarmStatus = AlarmStatus.DISABLED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                HistoryScreen(
                    state = HistoryUiState(
                        selectedFilter = DateFilter.All,
                        events = listOf(event),
                    ),
                    onSelectFilter = {},
                    onEventClick = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Alarm nonaktif").assertIsDisplayed()
        composeTestRule.onNodeWithText("Lokasi tersedia (lama)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Foto nonaktif").assertIsDisplayed()
    }

    @Test
    fun `displays Lokasi tidak tersedia badge when coordinates are null`() {
        val event = IntrusionEvent(
            id = "evt-loc-null",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 3,
            latitude = null,
            longitude = null,
            locationSource = LocationSnapshot.SOURCE_PERMISSION_DENIED,
            alarmStatus = AlarmStatus.PERMISSION_DENIED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                HistoryScreen(
                    state = HistoryUiState(
                        selectedFilter = DateFilter.All,
                        events = listOf(event),
                    ),
                    onSelectFilter = {},
                    onEventClick = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Izin notifikasi ditolak").assertIsDisplayed()
        composeTestRule.onNodeWithText("Lokasi tidak tersedia").assertIsDisplayed()
        composeTestRule.onNodeWithText("Foto nonaktif").assertIsDisplayed()
    }

    @Test
    fun `displays photo and Telegram badges accurately across all status combinations`() {
        val capturedSent = IntrusionEvent(
            id = "evt-1",
            timestamp = 1_765_100_000_000L,
            failedAttempts = 3,
            photoPath = "/data/user/0/com.xguard.app/files/evidence/photos/e1.jpg",
            photoStatus = PhotoStatus.CAPTURED,
            alarmStatus = AlarmStatus.TRIGGERED,
            telegramStatus = TelegramAlertStatus.SENT,
        )
        val failedPending = IntrusionEvent(
            id = "evt-2",
            timestamp = 1_765_100_010_000L,
            failedAttempts = 4,
            photoPath = null,
            photoStatus = PhotoStatus.FAILED,
            alarmStatus = AlarmStatus.TRIGGERED,
            telegramStatus = TelegramAlertStatus.PENDING,
        )
        val unavailableFailed = IntrusionEvent(
            id = "evt-3",
            timestamp = 1_765_100_020_000L,
            failedAttempts = 5,
            photoPath = null,
            photoStatus = PhotoStatus.UNAVAILABLE,
            alarmStatus = AlarmStatus.TRIGGERED,
            telegramStatus = TelegramAlertStatus.FAILED,
        )
        val capturedBlankPath = IntrusionEvent(
            id = "evt-4",
            timestamp = 1_765_100_030_000L,
            failedAttempts = 6,
            photoPath = "   ",
            photoStatus = PhotoStatus.CAPTURED,
            alarmStatus = AlarmStatus.TRIGGERED,
            telegramStatus = TelegramAlertStatus.NOT_CONFIGURED,
        )

        composeTestRule.setContent {
            XGuardTheme {
                HistoryScreen(
                    state = HistoryUiState(
                        selectedFilter = DateFilter.All,
                        events = listOf(capturedSent, failedPending, unavailableFailed, capturedBlankPath),
                    ),
                    onSelectFilter = {},
                    onEventClick = {},
                )
            }
        }

        val list = composeTestRule.onNode(hasScrollToNodeAction())

        list.performScrollToNode(hasText("Foto tersedia"))
        composeTestRule.onNodeWithText("Foto tersedia").assertIsDisplayed()
        composeTestRule.onNodeWithText("Telegram terkirim").assertIsDisplayed()

        list.performScrollToNode(hasText("Foto gagal"))
        composeTestRule.onNodeWithText("Foto gagal").assertIsDisplayed()
        composeTestRule.onNodeWithText("Menunggu Telegram").assertIsDisplayed()

        list.performScrollToNode(hasText("Telegram gagal"))
        composeTestRule.onNodeWithText("Telegram gagal").assertIsDisplayed()

        list.performScrollToIndex(3)
        composeTestRule.onNode(
            hasText("6 percobaan autentikasi gagal", substring = true) and hasText("Foto tidak tersedia"),
        ).assertIsDisplayed()
    }
}
