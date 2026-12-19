package com.example.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

object SafStorageHelper {

  fun hasPersistedPermission(context: Context, uriString: String): Boolean {
    if (uriString.isBlank()) return false
    return try {
      val uri = Uri.parse(uriString)
      context.contentResolver.persistedUriPermissions.any { perm ->
        perm.uri.toString() == uri.toString() && perm.isWritePermission
      }
    } catch (_: Throwable) {
      false
    }
  }

  fun hasReadPermission(context: Context, uriString: String): Boolean {
    if (uriString.isBlank()) return false
    return try {
      val uri = Uri.parse(uriString)
      context.contentResolver.persistedUriPermissions.any { perm ->
        perm.uri.toString() == uri.toString() && perm.isReadPermission
      }
    } catch (_: Throwable) {
      false
    }
  }

  fun takePermission(context: Context, uri: Uri) {
    try {
      val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
      context.contentResolver.takePersistableUriPermission(uri, flags)
    } catch (_: Throwable) {
      try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      } catch (_: Throwable) {
      }
    }
  }

  fun getDocumentFolder(context: Context, uriString: String): DocumentFile? {
    if (uriString.isBlank()) return null
    return try {
      val uri = Uri.parse(uriString)
      DocumentFile.fromTreeUri(context, uri)
    } catch (_: Throwable) {
      null
    }
  }

  fun getStorageDisplayName(context: Context, uriString: String): String {
    if (uriString.isBlank()) return "Internal App Downloads (Default)"
    val doc = getDocumentFolder(context, uriString)
    if (doc != null && doc.name != null) {
      val name = doc.name!!
      return if (uriString.contains("primary", ignoreCase = true) || uriString.contains("internal", ignoreCase = true)) {
        "Internal Storage: $name"
      } else if (uriString.contains("external", ignoreCase = true) || uriString.contains("card", ignoreCase = true) || uriString.contains("sd", ignoreCase = true)) {
        "SD Card: $name"
      } else {
        "Custom Folder: $name"
      }
    }
    return "Custom Folder (SAF)"
  }

  fun publishFile(
    context: Context,
    stagedFile: File,
    targetTreeUriString: String,
    suggestedFileName: String,
    conflictPolicy: String = "RENAME"
  ): FileResult {
    if (!stagedFile.exists() || !stagedFile.isFile || !stagedFile.canRead()) {
      return FileResult.Error("Staged file missing or unreadable")
    }
    val expectedBytes = stagedFile.length()
    if (expectedBytes <= 0L) {
      return FileResult.Error("Staged file is empty")
    }
    if (targetTreeUriString.isBlank() || !hasPersistedPermission(context, targetTreeUriString)) {
      return FileResult.Error("Storage permission not granted or folder unavailable")
    }
    val rootDoc = getDocumentFolder(context, targetTreeUriString)
    if (rootDoc == null || !rootDoc.isDirectory || !rootDoc.canWrite()) {
      return FileResult.Error("Selected folder is not writable or no longer exists")
    }

    val mime = getMimeType(suggestedFileName)
    val baseName = suggestedFileName.substringBeforeLast('.', suggestedFileName)
    val ext = suggestedFileName.substringAfterLast('.', "")

    var targetDoc = rootDoc.findFile(suggestedFileName)
    if (targetDoc != null && targetDoc.exists()) {
      when (conflictPolicy.uppercase()) {
        "SKIP" -> return FileResult.Skipped("File already exists")
        "OVERWRITE" -> {
          try {
            targetDoc.delete()
          } catch (_: Throwable) {}
          targetDoc = rootDoc.createFile(mime, suggestedFileName)
        }
        else -> {
          // RENAME
          var newName = suggestedFileName
          var counter = 1
          while (rootDoc.findFile(newName) != null && counter < 1000) {
            newName = if (ext.isNotEmpty()) "$baseName ($counter).$ext" else "$baseName ($counter)"
            counter++
          }
          targetDoc = rootDoc.createFile(mime, newName)
        }
      }
    } else {
      targetDoc = rootDoc.createFile(mime, suggestedFileName)
    }

    if (targetDoc == null || !targetDoc.exists()) {
      return FileResult.Error("Failed to create destination file in SAF folder")
    }

    try {
      var bytesCopied = 0L
      val buffer = ByteArray(65536)
      context.contentResolver.openOutputStream(targetDoc.uri, "w")?.use { output ->
        stagedFile.inputStream().use { input ->
          var read: Int
          while (input.read(buffer).also { read = it } != -1) {
            output.write(buffer, 0, read)
            bytesCopied += read.toLong()
          }
          output.flush()
        }
      } ?: run {
        try { targetDoc.delete() } catch (_: Throwable) {}
        return FileResult.Error("Could not open output stream for SAF target")
      }

      if (bytesCopied != expectedBytes) {
        try { targetDoc.delete() } catch (_: Throwable) {}
        return FileResult.Error("SAF copy size mismatch: wrote $bytesCopied of $expectedBytes bytes")
      }

      val reportedLength = targetDoc.length()
      if (reportedLength > 0L && reportedLength != expectedBytes) {
        try { targetDoc.delete() } catch (_: Throwable) {}
        return FileResult.Error("SAF target verification mismatch: expected $expectedBytes, got $reportedLength")
      }
      val verifiedSize = if (reportedLength > 0L) reportedLength else bytesCopied

      return FileResult.Success(targetDoc.uri.toString(), targetDoc.name ?: suggestedFileName, verifiedSize)
    } catch (e: Throwable) {
      try { targetDoc.delete() } catch (_: Throwable) {}
      return FileResult.Error("Failed writing to SAF target: ${e.message}")
    }
  }

  private fun getMimeType(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
  }
}

sealed class FileResult {
  data class Success(val uriString: String, val fileName: String, val sizeBytes: Long) : FileResult()
  data class Skipped(val reason: String) : FileResult()
  data class Error(val message: String) : FileResult()
}
