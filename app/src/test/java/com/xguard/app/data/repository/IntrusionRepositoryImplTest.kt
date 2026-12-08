package com.xguard.app.data.repository

import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.xguard.app.core.common.DataError
import com.xguard.app.core.common.DispatchersProvider
import com.xguard.app.data.local.dao.IntrusionEventDao
import com.xguard.app.data.local.database.XGuardDatabase
import com.xguard.app.data.local.entity.EvidenceFileEntity
import com.xguard.app.data.local.entity.IntrusionEventEntity
import com.xguard.app.data.storage.EvidenceStorageManager
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EvidenceFile
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus
import com.xguard.app.domain.model.TelegramAlertStatus
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class IntrusionRepositoryImplTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private lateinit var filesDir: File
    private lateinit var storageManager: EvidenceStorageManager
    private lateinit var database: XGuardDatabase

    @Before
    fun setUp() {
        filesDir = tempFolder.newFolder("files")
        storageManager = EvidenceStorageManager(filesDir).apply { ensureDirectories() }
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            XGuardDatabase::class.java,
        )
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `insertEvent maps SQLiteException to Result failure with DataError Local`() = runTest {
        val failingDao = object : IntrusionEventDao {
            override fun observeEventsBetween(startMillis: Long?, endMillis: Long?): Flow<List<IntrusionEventEntity>> =
                emptyFlow()

            override fun observeEventCount(): Flow<Int> = emptyFlow()

            override fun observeLatestEvent(): Flow<IntrusionEventEntity?> = emptyFlow()

            override fun observeEventById(id: String): Flow<IntrusionEventEntity?> = emptyFlow()

            override suspend fun getEventById(id: String): IntrusionEventEntity? = null

            override suspend fun insertEvent(event: IntrusionEventEntity) {
                throw SQLiteException("disk full")
            }

            override suspend fun updateAlarmStatus(id: String, alarmStatus: String) = Unit

            override suspend fun updateLocation(
                id: String,
                latitude: Double?,
                longitude: Double?,
                accuracy: Float?,
                locationTimestamp: Long?,
                locationSource: String?,
            ) = Unit

            override suspend fun updateTelegramStatus(id: String, telegramStatus: String) = Unit

            override suspend fun updatePhoto(id: String, photoPath: String?, photoStatus: String) = Unit

            override suspend fun markSessionEventsUnlocked(sinceTimestamp: Long, unlockedAt: Long) = Unit

            override suspend fun deleteEventById(id: String) = Unit

            override suspend fun deleteAllEvents() = Unit

            override suspend fun getExpiredEventIds(cutoffMillis: Long): List<String> = emptyList()

            override suspend fun getExpiredPhotoPaths(cutoffMillis: Long): List<String> = emptyList()

            override suspend fun deleteEventsBefore(cutoffMillis: Long): Int = 0
        }
        val repository = IntrusionRepositoryImpl(
            intrusionEventDao = failingDao,
            evidenceFileDao = database.evidenceFileDao(),
            storageManager = storageManager,
            dispatchers = testDispatchers(testScheduler),
        )

        val result = repository.insertEvent(createDomainEvent(id = "e1", timestamp = 1_000L))

        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()
        assertTrue(error is DataError.Local)
        assertTrue(error?.cause is SQLiteException)
    }

    @Test
    fun `deleteAllEvents maps IOException to Result failure with DataError Local`() = runTest {
        // Passing a regular file as filesDir prevents ensureDirectories() from creating evidence/photos
        val blockedFilesDir = tempFolder.newFile("not_a_directory")
        val brokenStorageManager = EvidenceStorageManager(blockedFilesDir)
        val repository = IntrusionRepositoryImpl(
            intrusionEventDao = database.intrusionEventDao(),
            evidenceFileDao = database.evidenceFileDao(),
            storageManager = brokenStorageManager,
            dispatchers = testDispatchers(testScheduler),
        )

        val result = repository.deleteAllEvents()

        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()
        assertTrue(error is DataError.Local)
        assertTrue(error?.cause is IOException)
    }

    @Test
    fun `updateAlarmStatus maps SecurityException to Result failure with DataError Local`() = runTest {
        val realDao = database.intrusionEventDao()
        val throwingDao = object : IntrusionEventDao by realDao {
            override suspend fun updateAlarmStatus(id: String, alarmStatus: String) {
                throw SecurityException("storage permission denied")
            }
        }
        val repository = IntrusionRepositoryImpl(
            intrusionEventDao = throwingDao,
            evidenceFileDao = database.evidenceFileDao(),
            storageManager = storageManager,
            dispatchers = testDispatchers(testScheduler),
        )

        val result = repository.updateAlarmStatus("e1", AlarmStatus.TRIGGERED)

        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()
        assertTrue(error is DataError.Local)
        assertTrue(error?.cause is SecurityException)
    }

    @Test
    fun `insertEvent rethrows CancellationException without wrapping`() = runTest {
        val realDao = database.intrusionEventDao()
        val cancellingDao = object : IntrusionEventDao by realDao {
            override suspend fun insertEvent(event: IntrusionEventEntity) {
                throw CancellationException("job cancelled")
            }
        }
        val repository = IntrusionRepositoryImpl(
            intrusionEventDao = cancellingDao,
            evidenceFileDao = database.evidenceFileDao(),
            storageManager = storageManager,
            dispatchers = testDispatchers(testScheduler),
        )

        var rethrown = false
        try {
            repository.insertEvent(createDomainEvent(id = "e1", timestamp = 1_000L))
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }

    @Test
    fun `deleteEvent removes valid physical evidence files before deleting event row`() = runTest {
        val validEvidenceFile = File(storageManager.evidenceDir, "photos/e1.jpg").apply {
            writeText("photo-bytes")
        }
        val outsideFile = File(filesDir, "outside.txt").apply {
            writeText("do-not-delete")
        }

        val realDao = database.intrusionEventDao()
        var fileExistedWhenRowDeleted: Boolean? = null
        val recordingDao = object : IntrusionEventDao by realDao {
            override suspend fun deleteEventById(id: String) {
                fileExistedWhenRowDeleted = validEvidenceFile.exists()
                realDao.deleteEventById(id)
            }
        }
        val evidenceFileDao = database.evidenceFileDao()
        val repository = IntrusionRepositoryImpl(
            intrusionEventDao = recordingDao,
            evidenceFileDao = evidenceFileDao,
            storageManager = storageManager,
            dispatchers = testDispatchers(testScheduler),
        )

        repository.insertEvent(createDomainEvent(id = "e1", timestamp = 1_000L)).getOrThrow()
        evidenceFileDao.insertEvidenceFile(
            EvidenceFileEntity(
                id = "f-valid",
                eventId = "e1",
                filePath = validEvidenceFile.absolutePath,
                mimeType = "image/jpeg",
                fileSize = 11L,
                createdAt = 1_000L,
            ),
        )
        evidenceFileDao.insertEvidenceFile(
            EvidenceFileEntity(
                id = "f-traversal",
                eventId = "e1",
                filePath = "../outside.txt",
                mimeType = "text/plain",
                fileSize = 13L,
                createdAt = 1_000L,
            ),
        )

        val deleteResult = repository.deleteEvent("e1")

        assertTrue(deleteResult.isSuccess)
        assertEquals(false, fileExistedWhenRowDeleted)
        assertFalse(validEvidenceFile.exists())
        assertTrue(outsideFile.exists())
        assertNull(realDao.getEventById("e1"))
        assertTrue(evidenceFileDao.getEvidenceFilesForEvent("e1").isEmpty())
    }

    @Test
    fun `deleteEvent skips corrupted evidence path and still deletes valid files and event row`() = runTest {
        val validEvidenceFile = File(storageManager.evidenceDir, "photos/e2.jpg").apply {
            writeText("photo-bytes")
        }
        val realDao = database.intrusionEventDao()
        val evidenceFileDao = database.evidenceFileDao()
        val repository = IntrusionRepositoryImpl(
            intrusionEventDao = realDao,
            evidenceFileDao = evidenceFileDao,
            storageManager = storageManager,
            dispatchers = testDispatchers(testScheduler),
        )

        repository.insertEvent(createDomainEvent(id = "e2", timestamp = 1_000L)).getOrThrow()
        evidenceFileDao.insertEvidenceFile(
            EvidenceFileEntity(
                id = "f-corrupt",
                eventId = "e2",
                filePath = "\u0000invalid",
                mimeType = "image/jpeg",
                fileSize = 0L,
                createdAt = 1_000L,
            ),
        )
        evidenceFileDao.insertEvidenceFile(
            EvidenceFileEntity(
                id = "f-valid-2",
                eventId = "e2",
                filePath = validEvidenceFile.absolutePath,
                mimeType = "image/jpeg",
                fileSize = 11L,
                createdAt = 1_000L,
            ),
        )

        val deleteResult = repository.deleteEvent("e2")

        assertTrue(deleteResult.isSuccess)
        assertFalse(validEvidenceFile.exists())
        assertNull(realDao.getEventById("e2"))
    }

    @Test
    fun `deleteExpiredEvents removes expired physical files and preserves events at or after cutoff`() = runTest {
        val expiredFile = File(storageManager.evidenceDir, "photos/expired.jpg").apply { writeText("old") }
        val keptFile = File(storageManager.evidenceDir, "photos/kept.jpg").apply { writeText("new") }
        val evidenceFileDao = database.evidenceFileDao()
        val repository = IntrusionRepositoryImpl(
            intrusionEventDao = database.intrusionEventDao(),
            evidenceFileDao = evidenceFileDao,
            storageManager = storageManager,
            dispatchers = testDispatchers(testScheduler),
        )

        repository.insertEvent(createDomainEvent(id = "expired", timestamp = 1_000L)).getOrThrow()
        repository.insertEvent(createDomainEvent(id = "boundary", timestamp = 2_000L)).getOrThrow()
        repository.insertEvent(createDomainEvent(id = "recent", timestamp = 3_000L)).getOrThrow()

        evidenceFileDao.insertEvidenceFile(
            EvidenceFileEntity("f1", "expired", expiredFile.absolutePath, "image/jpeg", 3L, 1_000L),
        )
        evidenceFileDao.insertEvidenceFile(
            EvidenceFileEntity("f2", "boundary", keptFile.absolutePath, "image/jpeg", 3L, 2_000L),
        )

        val result = repository.deleteExpiredEvents(cutoffMillis = 2_000L)

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())
        assertFalse(expiredFile.exists())
        assertTrue(keptFile.exists())

        repository.observeEventsBetween(null, null).test {
            assertEquals(listOf("recent", "boundary"), awaitItem().map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `deleteAllEvents clears evidence files and removes all rows`() = runTest {
        val photoFile = File(storageManager.evidenceDir, "photos/e1.jpg").apply { writeText("img") }
        val repository = IntrusionRepositoryImpl(
            intrusionEventDao = database.intrusionEventDao(),
            evidenceFileDao = database.evidenceFileDao(),
            storageManager = storageManager,
            dispatchers = testDispatchers(testScheduler),
        )

        repository.insertEvent(createDomainEvent(id = "e1", timestamp = 1_000L)).getOrThrow()
        database.evidenceFileDao().insertEvidenceFile(
            EvidenceFileEntity("f1", "e1", photoFile.absolutePath, "image/jpeg", 3L, 1_000L),
        )

        val result = repository.deleteAllEvents()

        assertTrue(result.isSuccess)
        assertFalse(photoFile.exists())
        assertTrue(File(storageManager.evidenceDir, "photos").isDirectory)
        assertTrue(File(storageManager.evidenceDir, "exports").isDirectory)

        repository.observeEventCount().test {
            assertEquals(0, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `repository reads and updates map domain models faithfully`() = runTest {
        val repository = IntrusionRepositoryImpl(
            intrusionEventDao = database.intrusionEventDao(),
            evidenceFileDao = database.evidenceFileDao(),
            storageManager = storageManager,
            dispatchers = testDispatchers(testScheduler),
        )
        val event = createDomainEvent(
            id = "e1",
            timestamp = 5_000L,
            alarmStatus = AlarmStatus.FAILED,
        )

        repository.insertEvent(event).getOrThrow()
        repository.updateAlarmStatus("e1", AlarmStatus.TRIGGERED).getOrThrow()
        repository.updateLocation(
            id = "e1",
            latitude = -6.2088,
            longitude = 106.8456,
            accuracy = 8.5f,
            locationTimestamp = 5_100L,
            locationSource = "Fused Last Known",
        ).getOrThrow()
        repository.updateTelegramStatus("e1", TelegramAlertStatus.SENT).getOrThrow()
        repository.updatePhoto(
            id = "e1",
            photoPath = "/tmp/evidence/photos/event_e1_5000.jpg",
            photoStatus = PhotoStatus.CAPTURED,
        ).getOrThrow()
        repository.markSessionEventsUnlocked(sinceTimestamp = 4_000L, unlockedAt = 6_000L).getOrThrow()
        repository.insertEvidenceFile(
            EvidenceFile(
                id = "f1",
                eventId = "e1",
                filePath = "photos/e1.jpg",
                mimeType = "image/jpeg",
                fileSize = 42L,
                createdAt = 5_000L,
            ),
        ).getOrThrow()

        repository.observeLatestEvent().test {
            val latest = awaitItem()
            assertEquals("e1", latest?.id)
            assertEquals(AlarmStatus.TRIGGERED, latest?.alarmStatus)
            assertEquals(-6.2088, latest?.latitude ?: 0.0, 0.0001)
            assertEquals(106.8456, latest?.longitude ?: 0.0, 0.0001)
            assertEquals(8.5f, latest?.locationAccuracy ?: 0f, 0.001f)
            assertEquals(5_100L, latest?.locationTimestamp)
            assertEquals("Fused Last Known", latest?.locationSource)
            assertEquals("/tmp/evidence/photos/event_e1_5000.jpg", latest?.photoPath)
            assertEquals(PhotoStatus.CAPTURED, latest?.photoStatus)
            assertEquals(TelegramAlertStatus.SENT, latest?.telegramStatus)
            assertEquals(6_000L, latest?.unlockedAfterTimestamp)
            cancelAndIgnoreRemainingEvents()
        }

        repository.observeEventById("e1").test {
            val byId = awaitItem()
            assertEquals("e1", byId?.id)
            cancelAndIgnoreRemainingEvents()
        }

        val evidenceFiles = repository.getEvidenceFilesForEvent("e1").getOrThrow()
        assertEquals(1, evidenceFiles.size)
        assertEquals("f1", evidenceFiles.first().id)
        assertEquals(42L, evidenceFiles.first().fileSize)
    }

    @Test
    fun `updateLocation and updateTelegramStatus map SQLiteException and SecurityException to DataError Local`() =
        runTest {
            val realDao = database.intrusionEventDao()
            val throwingDao = object : IntrusionEventDao by realDao {
                override suspend fun updateLocation(
                    id: String,
                    latitude: Double?,
                    longitude: Double?,
                    accuracy: Float?,
                    locationTimestamp: Long?,
                    locationSource: String?,
                ) {
                    throw SQLiteException("location update failed")
                }

                override suspend fun updateTelegramStatus(id: String, telegramStatus: String) {
                    throw SecurityException("telegram status denied")
                }
            }
            val repository = IntrusionRepositoryImpl(
                intrusionEventDao = throwingDao,
                evidenceFileDao = database.evidenceFileDao(),
                storageManager = storageManager,
                dispatchers = testDispatchers(testScheduler),
            )

            val locationResult = repository.updateLocation(
                id = "e1",
                latitude = 1.0,
                longitude = 2.0,
                accuracy = 5.0f,
                locationTimestamp = 1_000L,
                locationSource = "Fused Last Known",
            )
            assertTrue(locationResult.isFailure)
            assertTrue(locationResult.exceptionOrNull() is DataError.Local)
            assertTrue(locationResult.exceptionOrNull()?.cause is SQLiteException)

            val telegramResult = repository.updateTelegramStatus("e1", TelegramAlertStatus.FAILED)
            assertTrue(telegramResult.isFailure)
            assertTrue(telegramResult.exceptionOrNull() is DataError.Local)
            assertTrue(telegramResult.exceptionOrNull()?.cause is SecurityException)
        }

    @Test
    fun `updatePhoto and insertEvidenceFile map SQLiteException and SecurityException to DataError Local`() =
        runTest {
            val realDao = database.intrusionEventDao()
            val throwingEventDao = object : IntrusionEventDao by realDao {
                override suspend fun updatePhoto(id: String, photoPath: String?, photoStatus: String) {
                    throw SQLiteException("photo update failed")
                }
            }
            val realEvidenceDao = database.evidenceFileDao()
            val throwingEvidenceDao = object : com.xguard.app.data.local.dao.EvidenceFileDao by realEvidenceDao {
                override suspend fun insertEvidenceFile(file: EvidenceFileEntity) {
                    throw SecurityException("evidence insert denied")
                }
            }
            val repository = IntrusionRepositoryImpl(
                intrusionEventDao = throwingEventDao,
                evidenceFileDao = throwingEvidenceDao,
                storageManager = storageManager,
                dispatchers = testDispatchers(testScheduler),
            )

            val photoResult = repository.updatePhoto(
                id = "e1",
                photoPath = "/tmp/p.jpg",
                photoStatus = PhotoStatus.CAPTURED,
            )
            assertTrue(photoResult.isFailure)
            assertTrue(photoResult.exceptionOrNull() is DataError.Local)
            assertTrue(photoResult.exceptionOrNull()?.cause is SQLiteException)

            val evidenceResult = repository.insertEvidenceFile(
                EvidenceFile(
                    id = "f-err",
                    eventId = "e1",
                    filePath = "/tmp/p.jpg",
                    mimeType = "image/jpeg",
                    fileSize = 10L,
                    createdAt = 1_000L,
                ),
            )
            assertTrue(evidenceResult.isFailure)
            assertTrue(evidenceResult.exceptionOrNull() is DataError.Local)
            assertTrue(evidenceResult.exceptionOrNull()?.cause is SecurityException)
        }

    private fun testDispatchers(scheduler: TestCoroutineScheduler): DispatchersProvider {
        val dispatcher = StandardTestDispatcher(scheduler)
        return object : DispatchersProvider {
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
            override val main: CoroutineDispatcher = dispatcher
        }
    }

    private fun createDomainEvent(
        id: String,
        timestamp: Long,
        alarmStatus: AlarmStatus = AlarmStatus.TRIGGERED,
    ): IntrusionEvent = IntrusionEvent(
        id = id,
        timestamp = timestamp,
        failedAttempts = 3,
        unlockedAfterTimestamp = null,
        latitude = null,
        longitude = null,
        locationAccuracy = null,
        locationTimestamp = null,
        locationSource = null,
        photoPath = null,
        photoStatus = PhotoStatus.NOT_ENABLED,
        alarmStatus = alarmStatus,
        telegramStatus = TelegramAlertStatus.NOT_CONFIGURED,
    )
}
