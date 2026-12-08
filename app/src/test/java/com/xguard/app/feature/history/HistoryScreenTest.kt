package com.xguard.app.feature.history

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.DateFilter
import com.xguard.app.domain.model.IntrusionEvent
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
}
