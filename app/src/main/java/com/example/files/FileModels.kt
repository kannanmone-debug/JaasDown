package com.example.files

import android.net.Uri
import java.io.File

enum class FileCategory(val label: String) {
  ALL("All Files"),
  DOWNLOADS("Downloads"),
  VIDEOS("Videos"),
  MUSIC("Music"),
  DOCUMENTS("Documents"),
  PDF("PDF"),
  APK("APK"),
  ARCHIVES("Archives"),
  IMAGES("Images"),
  OTHER("Other Files")
}

enum class FileSortField(val label: String) {
  NAME("Name"),
  SIZE("Size"),
  DATE("Date"),
  TYPE("Type")
}

enum class SortOrder {
  ASCENDING,
  DESCENDING
}

enum class FileSource {
  JAAS_DOWNLOADS,
  MEDIA_STORE,
  SAF_FOLDER
}

data class ManagedFileItem(
  val id: String,
  val name: String,
  val extension: String,
  val mimeType: String,
  val sizeBytes: Long,
  val createdAtMillis: Long?,
  val modifiedAtMillis: Long,
  val storageLocation: String,
  val category: FileCategory,
  val source: FileSource,
  val localFile: File? = null,
  val contentUri: Uri? = null,
  val parentUri: Uri? = null,
  val canRename: Boolean = true,
  val canDelete: Boolean = true,
  val canMoveOrCopy: Boolean = true
)

data class StorageSummary(
  val totalStorageBytes: Long?,
  val usedStorageBytes: Long?,
  val availableStorageBytes: Long?,
  val jaasDownloadsBytes: Long,
  val categoryCounts: Map<FileCategory, Int>
)

data class DuplicateGroup(
  val fileSize: Long,
  val sha256: String,
  val files: List<ManagedFileItem>
)

sealed class FileOperationResult {
  data class Success(val message: String) : FileOperationResult()
  data class Error(val message: String) : FileOperationResult()
  data class PermissionRequired(val message: String) : FileOperationResult()
}
