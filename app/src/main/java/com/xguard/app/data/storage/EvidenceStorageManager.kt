package com.xguard.app.data.storage

import java.io.File
import java.io.IOException
import java.nio.file.InvalidPathException

class EvidenceStorageManager(filesDir: File) {

    val evidenceDir: File = File(filesDir, EVIDENCE_DIR_NAME)
    val photosDir: File
        get() = File(evidenceDir, PHOTOS_DIR_NAME)
    private val exportsDir: File = File(evidenceDir, EXPORTS_DIR_NAME)

    fun ensureDirectories() {
        ensureDirectory(photosDir)
        ensureDirectory(exportsDir)
    }

    fun createPhotoFile(eventId: String, timestamp: Long, suffix: String = ""): File {
        ensureDirectory(photosDir)
        val safeEventId = eventId
            .replace('/', '_')
            .replace('\\', '_')
            .replace('\u0000', '_')
        val safeSuffix = suffix
            .trim()
            .replace('/', '_')
            .replace('\\', '_')
            .replace('\u0000', '_')
        val fileName = if (safeSuffix.isEmpty()) {
            "event_${safeEventId}_${timestamp}.jpg"
        } else {
            "event_${safeEventId}_${timestamp}_${safeSuffix}.jpg"
        }
        return File(photosDir, fileName)
    }

    /**
     * Deletes a file only if its canonical path resides strictly inside [evidenceDir].
     * Returns `false` without modifying disk when path traversal or an invalid path is detected,
     * and returns `true` if the file was deleted or is already absent.
     */
    fun deleteFileSafely(filePath: String): Boolean {
        if (filePath.isBlank()) return false

        val rawFile = File(filePath)
        val candidate = if (rawFile.isAbsolute) rawFile else File(evidenceDir, filePath)

        val rootPath = evidenceDir.canonicalFile.toPath()
        val (candidateCanonical, candidatePath) = try {
            candidate.toPath()
            val canonical = candidate.canonicalFile
            canonical to canonical.toPath()
        } catch (_: InvalidPathException) {
            return false
        } catch (_: IOException) {
            return false
        }

        if (!candidatePath.startsWith(rootPath) || candidatePath == rootPath) {
            return false
        }
        if (candidateCanonical.isDirectory) {
            return false
        }
        if (!candidateCanonical.exists()) {
            return true
        }
        return candidateCanonical.delete()
    }

    fun clearAllEvidence(): Boolean {
        val deleted = if (evidenceDir.exists()) {
            evidenceDir.deleteRecursively()
        } else {
            true
        }
        ensureDirectories()
        return deleted && photosDir.isDirectory && exportsDir.isDirectory
    }

    private fun ensureDirectory(dir: File) {
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) {
            throw IOException("Failed to create directory: ${dir.absolutePath}")
        }
    }

    private companion object {
        const val EVIDENCE_DIR_NAME = "evidence"
        const val PHOTOS_DIR_NAME = "photos"
        const val EXPORTS_DIR_NAME = "exports"
    }
}
