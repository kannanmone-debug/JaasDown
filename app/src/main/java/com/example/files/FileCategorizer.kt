package com.example.files

import android.webkit.MimeTypeMap
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

object FileCategorizer {

  private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "flv", "ts")
  private val MUSIC_EXTENSIONS = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "mid")
  private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg")
  private val ARCHIVE_EXTENSIONS = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso", "dmg", "tgz")
  private val DOCUMENT_EXTENSIONS = setOf(
    "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "csv", "odt", "ods", "odp", "epub", "md", "json", "xml"
  )

  fun extractExtension(fileName: String): String {
    val dotIndex = fileName.lastIndexOf('.')
    if (dotIndex <= 0 || dotIndex == fileName.length - 1) return ""
    return fileName.substring(dotIndex + 1).lowercase(Locale.US)
  }

  fun inferMimeType(fileName: String, rawMimeType: String? = null): String {
    val cleaned = rawMimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
    if (cleaned.isNotEmpty() && cleaned != "application/octet-stream" && cleaned != "*/*") {
      return cleaned
    }
    val ext = extractExtension(fileName)
    if (ext.isEmpty()) return "application/octet-stream"
    return when (ext) {
      "pdf" -> "application/pdf"
      "apk" -> "application/vnd.android.package-archive"
      "zip" -> "application/zip"
      "rar" -> "application/vnd.rar"
      "7z" -> "application/x-7z-compressed"
      "mp4" -> "video/mp4"
      "mkv" -> "video/x-matroska"
      "webm" -> "video/webm"
      "mp3" -> "audio/mpeg"
      "m4a" -> "audio/mp4"
      "flac" -> "audio/flac"
      "wav" -> "audio/wav"
      "jpg", "jpeg" -> "image/jpeg"
      "png" -> "image/png"
      "webp" -> "image/webp"
      "txt" -> "text/plain"
      "csv" -> "text/csv"
      else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
  }

  fun categorize(fileName: String, mimeType: String?): FileCategory {
    val ext = extractExtension(fileName)
    val mime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()

    return when {
      ext == "pdf" || mime == "application/pdf" -> FileCategory.PDF
      ext == "apk" || mime == "application/vnd.android.package-archive" -> FileCategory.APK
      ext in VIDEO_EXTENSIONS || mime.startsWith("video/") -> FileCategory.VIDEOS
      ext in MUSIC_EXTENSIONS || mime.startsWith("audio/") -> FileCategory.MUSIC
      ext in IMAGE_EXTENSIONS || mime.startsWith("image/") -> FileCategory.IMAGES
      ext in ARCHIVE_EXTENSIONS ||
        mime == "application/zip" ||
        mime == "application/x-zip-compressed" ||
        mime == "application/x-rar-compressed" ||
        mime == "application/x-7z-compressed" ||
        mime == "application/gzip" ||
        mime == "application/x-tar" -> FileCategory.ARCHIVES
      ext in DOCUMENT_EXTENSIONS ||
        mime.startsWith("text/") ||
        mime.contains("wordprocessingml") ||
        mime.contains("spreadsheetml") ||
        mime.contains("presentationml") ||
        mime == "application/msword" ||
        mime == "application/epub+zip" -> FileCategory.DOCUMENTS
      else -> FileCategory.OTHER
    }
  }

  fun matchesCategory(item: ManagedFileItem, category: FileCategory): Boolean {
    return when (category) {
      FileCategory.ALL -> true
      FileCategory.DOWNLOADS -> item.source == FileSource.JAAS_DOWNLOADS ||
        item.storageLocation.contains("Download", ignoreCase = true)
      else -> item.category == category
    }
  }

  fun filterAndSort(
    items: List<ManagedFileItem>,
    category: FileCategory,
    searchQuery: String,
    sortField: FileSortField,
    sortOrder: SortOrder
  ): List<ManagedFileItem> {
    val trimmedQuery = searchQuery.trim().lowercase(Locale.US)
    val filtered = items.filter { item ->
      if (!matchesCategory(item, category)) return@filter false
      if (trimmedQuery.isEmpty()) return@filter true

      val normalizedExt = item.extension.lowercase(Locale.US)
      val cleanQuery = trimmedQuery.removePrefix(".")
      item.name.lowercase(Locale.US).contains(trimmedQuery) ||
        (normalizedExt.isNotEmpty() && (normalizedExt == cleanQuery || normalizedExt.contains(cleanQuery)))
    }

    val comparator = when (sortField) {
      FileSortField.NAME -> compareBy<ManagedFileItem> { it.name.lowercase(Locale.US) }
      FileSortField.SIZE -> compareBy<ManagedFileItem> { it.sizeBytes }
      FileSortField.DATE -> compareBy<ManagedFileItem> { it.modifiedAtMillis }
      FileSortField.TYPE -> compareBy<ManagedFileItem> { it.category.label }
        .thenBy { it.extension.lowercase(Locale.US) }
        .thenBy { it.name.lowercase(Locale.US) }
    }

    return if (sortOrder == SortOrder.ASCENDING) {
      filtered.sortedWith(comparator)
    } else {
      filtered.sortedWith(comparator.reversed())
    }
  }

  fun formatBytes(bytes: Long): String {
    if (bytes < 0L) return "Unknown"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
      gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
      mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
      kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
      else -> "$bytes B"
    }
  }

  fun computeSha256Streaming(inputStream: InputStream): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    inputStream.use { stream ->
      var read: Int
      while (stream.read(buffer).also { read = it } != -1) {
        digest.update(buffer, 0, read)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }
}
