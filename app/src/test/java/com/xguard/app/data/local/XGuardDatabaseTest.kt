package com.xguard.app.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.xguard.app.data.local.dao.EvidenceFileDao
import com.xguard.app.data.local.dao.IntrusionEventDao
import com.xguard.app.data.local.database.XGuardDatabase
import com.xguard.app.data.local.entity.EvidenceFileEntity
import com.xguard.app.data.local.entity.IntrusionEventEntity
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.TelegramAlertStatus
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class XGuardDatabaseTest {

    private lateinit var database: XGuardDatabase
    private lateinit var intrusionEventDao: IntrusionEventDao
    private lateinit var evidenceFileDao: EvidenceFileDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            XGuardDatabase::class.java,
        )
            .allowMainThreadQueries()
            .build()
        intrusionEventDao = database.intrusionEventDao()
        evidenceFileDao = database.evidenceFileDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `insert and observeEventsBetween returns descending order and respects bounds`() = runTest {
        intrusionEventDao.insertEvent(createEventEntity(id = "e1", timestamp = 1_000L))
        intrusionEventDao.insertEvent(createEventEntity(id = "e2", timestamp = 2_000L))
        intrusionEventDao.insertEvent(createEventEntity(id = "e3", timestamp = 3_000L))

        intrusionEventDao.observeEventsBetween(startMillis = null, endMillis = null).test {
            val all = awaitItem()
            assertEquals(listOf("e3", "e2", "e1"), all.map { it.id })
            cancelAndIgnoreRemainingEvents()
        }

        intrusionEventDao.observeEventsBetween(startMillis = 1_500L, endMillis = 3_000L).test {
            val bounded = awaitItem()
            assertEquals(listOf("e3", "e2"), bounded.map { it.id })
            cancelAndIgnoreRemainingEvents()
        }

        intrusionEventDao.observeEventsBetween(startMillis = 2_000L, endMillis = 2_000L).test {
            val exact = awaitItem()
            assertEquals(listOf("e2"), exact.map { it.id })
            cancelAndIgnoreRemainingEvents()
        }

        intrusionEventDao.observeEventsBetween(startMillis = 4_000L, endMillis = null).test {
            val empty = awaitItem()
            assertTrue(empty.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `deleting intrusion event cascades to evidence_files rows`() = runTest {
        intrusionEventDao.insertEvent(createEventEntity(id = "e1", timestamp = 1_000L))
        intrusionEventDao.insertEvent(createEventEntity(id = "e2", timestamp = 2_000L))
        evidenceFileDao.insertEvidenceFile(createEvidenceEntity(id = "f1", eventId = "e1"))
        evidenceFileDao.insertEvidenceFile(createEvidenceEntity(id = "f2", eventId = "e1"))
        evidenceFileDao.insertEvidenceFile(createEvidenceEntity(id = "f3", eventId = "e2"))

        assertEquals(2, evidenceFileDao.getEvidenceFilesForEvent("e1").size)

        intrusionEventDao.deleteEventById("e1")

        assertTrue(evidenceFileDao.getEvidenceFilesForEvent("e1").isEmpty())
        assertEquals(listOf("f3"), evidenceFileDao.getEvidenceFilesForEvent("e2").map { it.id })
    }

    @Test
    fun `markSessionEventsUnlocked updates only events at or after sinceTimestamp with null unlockedAfterTimestamp`() =
        runTest {
            intrusionEventDao.insertEvent(
                createEventEntity(
                    id = "old_unmarked",
                    timestamp = 1_000L,
                    unlockedAfterTimestamp = null,
                ),
            )
            intrusionEventDao.insertEvent(
                createEventEntity(
                    id = "prev_session_marked",
                    timestamp = 2_500L,
                    unlockedAfterTimestamp = 2_600L,
                ),
            )
            intrusionEventDao.insertEvent(
                createEventEntity(
                    id = "current_1",
                    timestamp = 3_000L,
                    unlockedAfterTimestamp = null,
                ),
            )
            intrusionEventDao.insertEvent(
                createEventEntity(
                    id = "current_2",
                    timestamp = 3_500L,
                    unlockedAfterTimestamp = null,
                ),
            )

            intrusionEventDao.markSessionEventsUnlocked(
                sinceTimestamp = 2_000L,
                unlockedAt = 4_000L,
            )

            assertNull(intrusionEventDao.getEventById("old_unmarked")?.unlockedAfterTimestamp)
            assertEquals(2_600L, intrusionEventDao.getEventById("prev_session_marked")?.unlockedAfterTimestamp)
            assertEquals(4_000L, intrusionEventDao.getEventById("current_1")?.unlockedAfterTimestamp)
            assertEquals(4_000L, intrusionEventDao.getEventById("current_2")?.unlockedAfterTimestamp)
        }

    @Test
    fun `observeEventCount observeLatestEvent observeEventById and updateAlarmStatus reflect mutations`() =
        runTest {
            intrusionEventDao.insertEvent(
                createEventEntity(
                    id = "e1",
                    timestamp = 1_000L,
                    alarmStatus = AlarmStatus.FAILED.name,
                ),
            )
            intrusionEventDao.insertEvent(
                createEventEntity(
                    id = "e2",
                    timestamp = 2_000L,
                    alarmStatus = AlarmStatus.FAILED.name,
                ),
            )

            intrusionEventDao.updateAlarmStatus(id = "e2", alarmStatus = AlarmStatus.TRIGGERED.name)

            intrusionEventDao.observeEventCount().test {
                assertEquals(2, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }

            intrusionEventDao.observeLatestEvent().test {
                val latest = awaitItem()
                assertEquals("e2", latest?.id)
                assertEquals(AlarmStatus.TRIGGERED.name, latest?.alarmStatus)
                cancelAndIgnoreRemainingEvents()
            }

            intrusionEventDao.observeEventById("e1").test {
                assertEquals("e1", awaitItem()?.id)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `updateLocation and updateTelegramStatus persist changes only to target event`() = runTest {
        intrusionEventDao.insertEvent(createEventEntity(id = "e1", timestamp = 1_000L))
        intrusionEventDao.insertEvent(createEventEntity(id = "e2", timestamp = 2_000L))

        intrusionEventDao.updateLocation(
            id = "e1",
            latitude = -6.2088,
            longitude = 106.8456,
            accuracy = 12.5f,
            locationTimestamp = 1_100L,
            locationSource = "Fused Last Known",
        )
        intrusionEventDao.updateTelegramStatus(id = "e1", telegramStatus = TelegramAlertStatus.PENDING.name)

        val updated = intrusionEventDao.getEventById("e1")
        assertEquals(-6.2088, updated?.latitude ?: 0.0, 0.0001)
        assertEquals(106.8456, updated?.longitude ?: 0.0, 0.0001)
        assertEquals(12.5f, updated?.locationAccuracy ?: 0f, 0.001f)
        assertEquals(1_100L, updated?.locationTimestamp)
        assertEquals("Fused Last Known", updated?.locationSource)
        assertEquals(TelegramAlertStatus.PENDING.name, updated?.emailStatus)

        val untouched = intrusionEventDao.getEventById("e2")
        assertNull(untouched?.latitude)
        assertNull(untouched?.longitude)
        assertNull(untouched?.locationAccuracy)
        assertNull(untouched?.locationTimestamp)
        assertNull(untouched?.locationSource)
        assertEquals(TelegramAlertStatus.NOT_CONFIGURED.name, untouched?.emailStatus)

        intrusionEventDao.updateLocation(
            id = "e2",
            latitude = null,
            longitude = null,
            accuracy = null,
            locationTimestamp = null,
            locationSource = "Unavailable",
        )
        intrusionEventDao.updateTelegramStatus(id = "e1", telegramStatus = TelegramAlertStatus.SENT.name)

        assertEquals("Unavailable", intrusionEventDao.getEventById("e2")?.locationSource)
        assertNull(intrusionEventDao.getEventById("e2")?.latitude)
        assertEquals(TelegramAlertStatus.SENT.name, intrusionEventDao.getEventById("e1")?.emailStatus)
    }

    @Test
    fun `updatePhoto persists photoPath and photoStatus only to target event`() = runTest {
        intrusionEventDao.insertEvent(createEventEntity(id = "e1", timestamp = 1_000L))
        intrusionEventDao.insertEvent(createEventEntity(id = "e2", timestamp = 2_000L))

        intrusionEventDao.updatePhoto(
            id = "e1",
            photoPath = "/data/user/0/com.xguard.app/files/evidence/photos/event_e1_1000.jpg",
            photoStatus = PhotoStatus.CAPTURED.name,
        )

        val updated = intrusionEventDao.getEventById("e1")
        assertEquals(
            "/data/user/0/com.xguard.app/files/evidence/photos/event_e1_1000.jpg",
            updated?.photoPath,
        )
        assertEquals(PhotoStatus.CAPTURED.name, updated?.photoStatus)

        val untouched = intrusionEventDao.getEventById("e2")
        assertNull(untouched?.photoPath)
        assertEquals(PhotoStatus.NOT_ENABLED.name, untouched?.photoStatus)

        intrusionEventDao.updatePhoto(
            id = "e1",
            photoPath = null,
            photoStatus = PhotoStatus.FAILED.name,
        )
        val cleared = intrusionEventDao.getEventById("e1")
        assertNull(cleared?.photoPath)
        assertEquals(PhotoStatus.FAILED.name, cleared?.photoStatus)
    }

    private fun createEventEntity(
        id: String,
        timestamp: Long,
        failedAttempts: Int = 3,
        unlockedAfterTimestamp: Long? = null,
        alarmStatus: String = AlarmStatus.TRIGGERED.name,
    ): IntrusionEventEntity = IntrusionEventEntity(
        id = id,
        timestamp = timestamp,
        failedAttempts = failedAttempts,
        unlockedAfterTimestamp = unlockedAfterTimestamp,
        latitude = null,
        longitude = null,
        locationAccuracy = null,
        locationTimestamp = null,
        locationSource = null,
        photoPath = null,
        photoStatus = PhotoStatus.NOT_ENABLED.name,
        alarmStatus = alarmStatus,
        emailStatus = TelegramAlertStatus.NOT_CONFIGURED.name,
    )

    private fun createEvidenceEntity(
        id: String,
        eventId: String,
    ): EvidenceFileEntity = EvidenceFileEntity(
        id = id,
        eventId = eventId,
        filePath = "photos/$id.jpg",
        mimeType = "image/jpeg",
        fileSize = 1024L,
        createdAt = 1_000L,
    )
}
