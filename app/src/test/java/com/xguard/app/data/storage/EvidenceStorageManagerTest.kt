package com.xguard.app.data.storage

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EvidenceStorageManagerTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private lateinit var filesDir: File
    private lateinit var storageManager: EvidenceStorageManager

    @Before
    fun setUp() {
        filesDir = tempFolder.newFolder("files")
        storageManager = EvidenceStorageManager(filesDir)
    }

    @Test
    fun `ensureDirectories creates evidence photos and exports directories`() {
        storageManager.ensureDirectories()

        assertTrue(storageManager.evidenceDir.isDirectory)
        assertTrue(File(storageManager.evidenceDir, "photos").isDirectory)
        assertTrue(File(storageManager.evidenceDir, "exports").isDirectory)
    }

    @Test
    fun `deleteFileSafely deletes file inside evidenceDir and ignores missing file`() {
        storageManager.ensureDirectories()
        val photoFile = File(storageManager.evidenceDir, "photos/intrusion_1.jpg").apply {
            writeText("image-bytes")
        }
        val relativeFile = File(storageManager.evidenceDir, "exports/report_1.json").apply {
            writeText("{}")
        }

        assertTrue(photoFile.exists())
        assertTrue(storageManager.deleteFileSafely(photoFile.absolutePath))
        assertFalse(photoFile.exists())

        // Idempotent when file is already absent
        assertTrue(storageManager.deleteFileSafely(photoFile.absolutePath))

        // Relative path inside evidenceDir resolves safely
        assertTrue(relativeFile.exists())
        assertTrue(storageManager.deleteFileSafely("exports/report_1.json"))
        assertFalse(relativeFile.exists())
    }

    @Test
    fun `deleteFileSafely rejects path traversal outside evidenceDir`() {
        storageManager.ensureDirectories()
        val outsideFile = File(filesDir, "outside.txt").apply {
            writeText("sensitive-data")
        }
        val siblingDir = File(filesDir, "evidence_evil").apply {
            mkdirs()
        }
        val siblingFile = File(siblingDir, "secret.txt").apply {
            writeText("sibling-data")
        }

        assertFalse(storageManager.deleteFileSafely("../outside.txt"))
        assertTrue(outsideFile.exists())

        assertFalse(storageManager.deleteFileSafely(outsideFile.absolutePath))
        assertTrue(outsideFile.exists())

        assertFalse(storageManager.deleteFileSafely("photos/../../outside.txt"))
        assertTrue(outsideFile.exists())

        assertFalse(storageManager.deleteFileSafely(siblingFile.absolutePath))
        assertTrue(siblingFile.exists())

        assertFalse(storageManager.deleteFileSafely(storageManager.evidenceDir.absolutePath))
        assertFalse(storageManager.deleteFileSafely(""))
        assertFalse(storageManager.deleteFileSafely("."))
        assertTrue(storageManager.evidenceDir.isDirectory)
    }

    @Test
    fun `deleteFileSafely returns false on invalid path characters without throwing`() {
        storageManager.ensureDirectories()
        val existingFile = File(storageManager.evidenceDir, "photos/keep.jpg").apply {
            writeText("keep")
        }

        assertFalse(storageManager.deleteFileSafely("\u0000invalid"))
        assertFalse(storageManager.deleteFileSafely("photos/bad\u0000name.jpg"))
        assertTrue(existingFile.exists())
    }

    @Test
    fun `clearAllEvidence deletes all files and recreates empty directory structure`() {
        storageManager.ensureDirectories()
        val photoFile = File(storageManager.evidenceDir, "photos/p1.jpg").apply { writeText("1") }
        val exportFile = File(storageManager.evidenceDir, "exports/e1.zip").apply { writeText("2") }

        val cleared = storageManager.clearAllEvidence()

        assertTrue(cleared)
        assertFalse(photoFile.exists())
        assertFalse(exportFile.exists())
        assertTrue(File(storageManager.evidenceDir, "photos").isDirectory)
        assertTrue(File(storageManager.evidenceDir, "exports").isDirectory)
        assertTrue(File(storageManager.evidenceDir, "photos").listFiles().orEmpty().isEmpty())
        assertTrue(File(storageManager.evidenceDir, "exports").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `photosDir points to evidence photos directory and createPhotoFile creates directory and returns expected path`() {
        val expectedPhotosDir = File(storageManager.evidenceDir, "photos")
        assertFalse(expectedPhotosDir.exists())
        org.junit.Assert.assertEquals(expectedPhotosDir.absolutePath, storageManager.photosDir.absolutePath)

        val photoFile = storageManager.createPhotoFile(eventId = "evt-123", timestamp = 1_765_100_000_000L)

        assertTrue(storageManager.photosDir.isDirectory)
        org.junit.Assert.assertEquals(
            File(expectedPhotosDir, "event_evt-123_1765100000000.jpg").absolutePath,
            photoFile.absolutePath,
        )
        assertFalse(photoFile.exists())
    }

    @Test
    fun `createPhotoFile keeps generated file strictly inside photosDir even with traversal characters`() {
        val photoFile = storageManager.createPhotoFile(eventId = "../evil/evt", timestamp = 9_999L)

        assertTrue(storageManager.photosDir.isDirectory)
        assertTrue(
            photoFile.canonicalFile.toPath().startsWith(storageManager.photosDir.canonicalFile.toPath()),
        )
    }
}
