package com.example.engine

import android.os.Build
import com.example.data.entity.DownloadSegmentEntity
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class MergeResult(
  val finalFile: File,
  val fileSize: Long,
  val sha256: String
)

object FileMerger {

  private const val BUFFER_SIZE = 65536

  fun sanitizeFileName(name: String): String {
    val baseName = name.substringAfterLast('/').substringAfterLast('\\')
    val sanitized = baseName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    return if (sanitized.isBlank() || sanitized == "." || sanitized == "..") {
      "downloaded_file"
    } else {
      sanitized
    }
  }

  fun hasSufficientStorage(directory: File, requiredBytes: Long): Boolean {
    if (requiredBytes <= 0L) return true
    if (!directory.exists()) {
      directory.mkdirs()
    }
    return directory.usableSpace >= requiredBytes
  }

  /**
   * Resolves destination file handling when an existing file collides with [sanitizedName].
   * Returns null when [conflictPolicy] is "SKIP" and a file already exists.
   */
  fun resolveDestinationFile(
    directory: File,
    sanitizedName: String,
    conflictPolicy: String = "RENAME"
  ): File? {
    val cleanName = sanitizeFileName(sanitizedName)
    val baseTarget = File(directory, cleanName)
    if (!baseTarget.exists()) return baseTarget

    return when (conflictPolicy.uppercase()) {
      "OVERWRITE" -> baseTarget
      "SKIP" -> null
      else -> {
        val dotIndex = cleanName.lastIndexOf('.')
        val stem = if (dotIndex > 0) cleanName.substring(0, dotIndex) else cleanName
        val ext = if (dotIndex > 0) cleanName.substring(dotIndex) else ""
        for (i in 1..9999) {
          val candidate = File(directory, "${stem}_($i)$ext")
          if (!candidate.exists()) return candidate
        }
        File(directory, "${stem}_${System.currentTimeMillis()}$ext")
      }
    }
  }

  suspend fun mergeSegments(
    segments: List<DownloadSegmentEntity>,
    totalBytes: Long,
    destinationFile: File,
    expectedSha256: String? = null
  ): MergeResult {
    if (!SegmentManager.validateSegments(segments, totalBytes)) {
      throw DownloadException.FileMergeException("Invalid or non-contiguous segments for merge (total=$totalBytes)")
    }

    val sortedSegments = segments.sortedBy { it.segmentIndex }
    for (segment in sortedSegments) {
      val expectedLength = segment.endByte - segment.startByte + 1L
      val segFile = File(segment.temporaryFilePath)
      if (!segFile.exists()) {
        throw DownloadException.FileMergeException("Missing segment file for segment ${segment.segmentIndex}")
      }
      if (segFile.length() != expectedLength) {
        throw DownloadException.FileMergeException(
          "Segment ${segment.segmentIndex} size mismatch: expected $expectedLength, actual ${segFile.length()}"
        )
      }
    }

    val parentDir = destinationFile.parentFile ?: throw DownloadException.FileMergeException("Invalid destination directory")
    if (!parentDir.exists()) {
      parentDir.mkdirs()
    }

    if (!hasSufficientStorage(parentDir, totalBytes)) {
      throw DownloadException.InsufficientStorageException("Insufficient storage space to merge ${totalBytes} bytes")
    }

    val mergedTempFile = File(parentDir, "${destinationFile.name}.merging_${System.currentTimeMillis()}.tmp")
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(BUFFER_SIZE)
    var totalWritten = 0L

    try {
      FileOutputStream(mergedTempFile).use { output ->
        for (segment in sortedSegments) {
          coroutineContext.ensureActive()
          val segFile = File(segment.temporaryFilePath)
          FileInputStream(segFile).use { input ->
            var bytesRead: Int
            while (input.read(buffer).also { bytesRead = it } != -1) {
              coroutineContext.ensureActive()
              output.write(buffer, 0, bytesRead)
              digest.update(buffer, 0, bytesRead)
              totalWritten += bytesRead
            }
          }
        }
        output.flush()
      }

      if (totalWritten != totalBytes || mergedTempFile.length() != totalBytes) {
        throw DownloadException.FileMergeException(
          "Merged file size mismatch: expected $totalBytes, got ${mergedTempFile.length()}"
        )
      }

      val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
      if (expectedSha256 != null && !sha256.equals(expectedSha256, ignoreCase = true)) {
        throw DownloadException.FileMergeException("SHA-256 verification failed: expected $expectedSha256, got $sha256")
      }

      moveAtomically(mergedTempFile, destinationFile)

      // Clean up temporary segment files only after successful publish
      sortedSegments.forEach { segment ->
        try {
          File(segment.temporaryFilePath).takeIf { it.exists() }?.delete()
        } catch (_: Exception) {
        }
      }

      return MergeResult(
        finalFile = destinationFile,
        fileSize = destinationFile.length(),
        sha256 = sha256
      )
    } catch (e: Throwable) {
      try {
        if (mergedTempFile.exists()) mergedTempFile.delete()
      } catch (_: Exception) {
      }
      throw e
    }
  }

  fun computeSha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(BUFFER_SIZE)
    FileInputStream(file).use { input ->
      var bytesRead: Int
      while (input.read(buffer).also { bytesRead = it } != -1) {
        digest.update(buffer, 0, bytesRead)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }

  fun moveAtomically(source: File, target: File) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      try {
        Files.move(
          source.toPath(),
          target.toPath(),
          StandardCopyOption.ATOMIC_MOVE,
          StandardCopyOption.REPLACE_EXISTING
        )
        return
      } catch (_: Exception) {
        // Fallback below if filesystem doesn't support atomic move across mounts
      }
      Files.move(
        source.toPath(),
        target.toPath(),
        StandardCopyOption.REPLACE_EXISTING
      )
    } else {
      if (target.exists() && !target.delete()) {
        throw DownloadException.FileMergeException("Cannot replace existing file: ${target.absolutePath}")
      }
      if (!source.renameTo(target)) {
        throw DownloadException.FileMergeException("Failed to rename ${source.name} to ${target.name}")
      }
    }
  }
}
