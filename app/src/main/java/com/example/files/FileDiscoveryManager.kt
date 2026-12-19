package com.example.files

import android.content.ClipData
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.engine.FileMerger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.coroutines.coroutineContext

class FileDiscoveryManager(
  private val context: Context,
  private val jaasDownloadsDirProvider: () -> File,
  private val safTreeProvider: (ContentResolver) -> List<Uri> = { resolver ->
    try {
      resolver.persistedUriPermissions
        .filter { it.isReadPermission }
        .map { it.uri }
    } catch (_: Throwable) {
      emptyList()
    }
  }
) {

  private val contentResolver: ContentResolver
    get() = context.contentResolver

  val fileProviderAuthority: String
    get() = "${context.packageName}.fileprovider"

  fun getJaasDownloadsDir(): File {
    return jaasDownloadsDirProvider().apply {
      if (!exists()) mkdirs()
    }
  }

  fun listSubfolders(): List<File> {
    val root = getJaasDownloadsDir()
    val result = mutableListOf(root)
    collectSubfolders(root, depth = 0, maxDepth = 3, out = result)
    return result
  }

  private fun collectSubfolders(dir: File, depth: Int, maxDepth: Int, out: MutableList<File>) {
    if (depth >= maxDepth) return
    val children = dir.listFiles() ?: return
    children.filter { it.isDirectory && !it.name.startsWith(".") }
      .sortedBy { it.name.lowercase() }
      .forEach { sub ->
        out.add(sub)
        collectSubfolders(sub, depth + 1, maxDepth, out)
      }
  }

  fun getPersistedSafTreeUris(): List<Uri> = safTreeProvider(contentResolver)

  suspend fun discoverAllFiles(): List<ManagedFileItem> = withContext(Dispatchers.IO) {
    val seenIds = HashSet<String>()
    val discovered = mutableListOf<ManagedFileItem>()

    val localRoot = getJaasDownloadsDir()
    discoverLocalDirectory(localRoot, localRoot, depth = 0, maxDepth = 5, out = discovered, seenIds = seenIds)
    coroutineContext.ensureActive()

    discoverMediaStoreBucket(discovered, seenIds)
    coroutineContext.ensureActive()

    getPersistedSafTreeUris().forEach { treeUri ->
      coroutineContext.ensureActive()
      discoverSafTree(treeUri, out = discovered, seenIds = seenIds)
    }

    discovered
  }

  private fun discoverLocalDirectory(
    rootDir: File,
    currentDir: File,
    depth: Int,
    maxDepth: Int,
    out: MutableList<ManagedFileItem>,
    seenIds: MutableSet<String>
  ) {
    if (depth > maxDepth || !currentDir.exists() || !currentDir.canRead()) return
    val entries = currentDir.listFiles() ?: return
    val relativeFolder = if (currentDir.absolutePath == rootDir.absolutePath) {
      "JAAS Downloads"
    } else {
      val rel = currentDir.absolutePath.removePrefix(rootDir.absolutePath).trimStart(File.separatorChar)
      "JAAS Downloads / $rel"
    }

    for (entry in entries) {
      if (entry.isDirectory) {
        if (!entry.name.startsWith(".")) {
          discoverLocalDirectory(rootDir, entry, depth + 1, maxDepth, out, seenIds)
        }
      } else if (entry.isFile) {
        if (isTemporaryDownloadArtifact(entry.name)) continue
        val id = "local:${entry.absolutePath}"
        if (!seenIds.add(id)) continue

        val mime = FileCategorizer.inferMimeType(entry.name)
        val ext = FileCategorizer.extractExtension(entry.name)
        val category = FileCategorizer.categorize(entry.name, mime)
        out.add(
          ManagedFileItem(
            id = id,
            name = entry.name,
            extension = ext,
            mimeType = mime,
            sizeBytes = entry.length().coerceAtLeast(0L),
            createdAtMillis = null,
            modifiedAtMillis = entry.lastModified(),
            storageLocation = relativeFolder,
            category = category,
            source = FileSource.JAAS_DOWNLOADS,
            localFile = entry,
            contentUri = null,
            parentUri = null,
            canRename = entry.canWrite() || entry.parentFile?.canWrite() == true,
            canDelete = entry.canWrite() || entry.parentFile?.canWrite() == true,
            canMoveOrCopy = entry.canRead()
          )
        )
      }
    }
  }

  private fun isTemporaryDownloadArtifact(name: String): Boolean {
    return name.endsWith(".tmp", ignoreCase = true) || name.contains(".merging_", ignoreCase = true)
  }

  private fun discoverMediaStoreBucket(
    out: MutableList<ManagedFileItem>,
    seenIds: MutableSet<String>
  ) {
    val queries = mutableListOf<Pair<Uri, String>>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      queries.add(MediaStore.Downloads.EXTERNAL_CONTENT_URI to "Device Downloads")
    }
    queries.add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "MediaStore / Videos")
    queries.add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "MediaStore / Music")
    queries.add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "MediaStore / Images")

    val projection = arrayOf(
      MediaStore.MediaColumns._ID,
      MediaStore.MediaColumns.DISPLAY_NAME,
      MediaStore.MediaColumns.MIME_TYPE,
      MediaStore.MediaColumns.SIZE,
      MediaStore.MediaColumns.DATE_ADDED,
      MediaStore.MediaColumns.DATE_MODIFIED
    )

    for ((collectionUri, locationLabel) in queries) {
      try {
        contentResolver.query(
          collectionUri,
          projection,
          null,
          null,
          "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        )?.use { cursor ->
          val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
          val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
          val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
          val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
          val addedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
          val modCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)

          var count = 0
          while (cursor.moveToNext() && count < 500) {
            count++
            if (idCol < 0 || nameCol < 0) continue
            val mediaId = cursor.getLong(idCol)
            val name = cursor.getString(nameCol) ?: continue
            if (isTemporaryDownloadArtifact(name)) continue
            val itemUri = ContentUris.withAppendedId(collectionUri, mediaId)
            val key = "ms:$itemUri"
            if (!seenIds.add(key)) continue

            val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
            val mime = FileCategorizer.inferMimeType(name, rawMime)
            val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
            val addedSec = if (addedCol >= 0) cursor.getLong(addedCol) else 0L
            val modSec = if (modCol >= 0) cursor.getLong(modCol) else 0L
            val createdMs = if (addedSec > 0L) addedSec * 1000L else null
            val modifiedMs = if (modSec > 0L) modSec * 1000L else System.currentTimeMillis()

            out.add(
              ManagedFileItem(
                id = key,
                name = name,
                extension = FileCategorizer.extractExtension(name),
                mimeType = mime,
                sizeBytes = size,
                createdAtMillis = createdMs,
                modifiedAtMillis = modifiedMs,
                storageLocation = locationLabel,
                category = FileCategorizer.categorize(name, mime),
                source = FileSource.MEDIA_STORE,
                localFile = null,
                contentUri = itemUri,
                parentUri = null,
                canRename = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
                canDelete = true,
                canMoveOrCopy = true
              )
            )
          }
        }
      } catch (_: SecurityException) {
        // Scoped storage: skip restricted buckets gracefully without requesting broad permissions
      } catch (_: Throwable) {
      }
    }
  }

  private fun discoverSafTree(
    treeUri: Uri,
    out: MutableList<ManagedFileItem>,
    seenIds: MutableSet<String>
  ) {
    try {
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      traverseSafDirectory(
        treeUri = treeUri,
        parentDocId = rootDocId,
        locationPrefix = "SAF Folder",
        depth = 0,
        maxDepth = 3,
        out = out,
        seenIds = seenIds
      )
    } catch (_: SecurityException) {
    } catch (_: Throwable) {
    }
  }

  private fun traverseSafDirectory(
    treeUri: Uri,
    parentDocId: String,
    locationPrefix: String,
    depth: Int,
    maxDepth: Int,
    out: MutableList<ManagedFileItem>,
    seenIds: MutableSet<String>
  ) {
    if (depth > maxDepth) return
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    val projection = arrayOf(
      DocumentsContract.Document.COLUMN_DOCUMENT_ID,
      DocumentsContract.Document.COLUMN_DISPLAY_NAME,
      DocumentsContract.Document.COLUMN_MIME_TYPE,
      DocumentsContract.Document.COLUMN_SIZE,
      DocumentsContract.Document.COLUMN_LAST_MODIFIED,
      DocumentsContract.Document.COLUMN_FLAGS
    )

    contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
      val docIdCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
      val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
      val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
      val flagsCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)

      var count = 0
      while (cursor.moveToNext() && count < 400) {
        count++
        if (docIdCol < 0 || nameCol < 0) continue
        val childDocId = cursor.getString(docIdCol) ?: continue
        val name = cursor.getString(nameCol) ?: continue
        val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null

        if (rawMime == DocumentsContract.Document.MIME_TYPE_DIR) {
          if (!name.startsWith(".")) {
            traverseSafDirectory(
              treeUri = treeUri,
              parentDocId = childDocId,
              locationPrefix = "$locationPrefix / $name",
              depth = depth + 1,
              maxDepth = maxDepth,
              out = out,
              seenIds = seenIds
            )
          }
          continue
        }

        if (isTemporaryDownloadArtifact(name)) continue
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId)
        val key = "saf:$docUri"
        if (!seenIds.add(key)) continue

        val mime = FileCategorizer.inferMimeType(name, rawMime)
        val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
        val modified = if (modCol >= 0) cursor.getLong(modCol).takeIf { it > 0L } ?: System.currentTimeMillis()
        else System.currentTimeMillis()
        val flags = if (flagsCol >= 0) cursor.getInt(flagsCol) else 0

        out.add(
          ManagedFileItem(
            id = key,
            name = name,
            extension = FileCategorizer.extractExtension(name),
            mimeType = mime,
            sizeBytes = size,
            createdAtMillis = null,
            modifiedAtMillis = modified,
            storageLocation = locationPrefix,
            category = FileCategorizer.categorize(name, mime),
            source = FileSource.SAF_FOLDER,
            localFile = null,
            contentUri = docUri,
            parentUri = treeUri,
            canRename = (flags and DocumentsContract.Document.FLAG_SUPPORTS_RENAME) != 0,
            canDelete = (flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0,
            canMoveOrCopy = true
          )
        )
      }
    }
  }

  fun getShareableUri(item: ManagedFileItem): Uri? {
    if (item.contentUri != null) return item.contentUri
    val local = item.localFile ?: return null
    if (!local.exists()) return null
    return FileProvider.getUriForFile(context, fileProviderAuthority, local)
  }

  fun buildOpenIntent(item: ManagedFileItem): Intent? {
    val uri = getShareableUri(item) ?: return null
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, item.mimeType)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }

  fun buildShareIntent(items: List<ManagedFileItem>): Intent? {
    if (items.isEmpty()) return null
    val uris = items.mapNotNull { getShareableUri(it) }
    if (uris.isEmpty()) return null

    return if (uris.size == 1) {
      val singleUri = uris.first()
      Intent(Intent.ACTION_SEND).apply {
        type = items.first().mimeType
        putExtra(Intent.EXTRA_STREAM, singleUri)
        clipData = ClipData.newRawUri(items.first().name, singleUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    } else {
      val clip = ClipData.newRawUri(items.first().name, uris.first())
      uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
      Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "*/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        clipData = clip
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    }
  }

  suspend fun renameFile(item: ManagedFileItem, rawNewName: String): FileOperationResult = withContext(Dispatchers.IO) {
    val sanitized = FileMerger.sanitizeFileName(rawNewName.trim())
    if (sanitized.isBlank() || sanitized == item.name) {
      return@withContext FileOperationResult.Error("Please enter a valid different file name")
    }

    try {
      when {
        item.localFile != null -> {
          val parent = item.localFile.parentFile
            ?: return@withContext FileOperationResult.Error("Missing parent directory")
          val dest = File(parent, sanitized)
          if (dest.exists()) {
            return@withContext FileOperationResult.Error("A file named '$sanitized' already exists")
          }
          if (item.localFile.renameTo(dest)) {
            FileOperationResult.Success("Renamed to $sanitized")
          } else {
            FileOperationResult.Error("Could not rename ${item.name}")
          }
        }
        item.source == FileSource.SAF_FOLDER && item.contentUri != null -> {
          val renamed = DocumentsContract.renameDocument(contentResolver, item.contentUri, sanitized)
          if (renamed != null) {
            FileOperationResult.Success("Renamed to $sanitized")
          } else {
            FileOperationResult.Error("Provider could not rename ${item.name}")
          }
        }
        item.source == FileSource.MEDIA_STORE && item.contentUri != null -> {
          val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, sanitized)
          }
          val rows = contentResolver.update(item.contentUri, values, null, null)
          if (rows > 0) {
            FileOperationResult.Success("Renamed to $sanitized")
          } else {
            FileOperationResult.Error("Could not rename MediaStore item")
          }
        }
        else -> FileOperationResult.Error("Rename is not supported for this item")
      }
    } catch (se: SecurityException) {
      FileOperationResult.PermissionRequired("Permission denied to rename ${item.name}. Grant SAF folder access to manage external folders.")
    } catch (e: Exception) {
      FileOperationResult.Error("Rename failed: ${e.localizedMessage ?: "Unknown error"}")
    }
  }

  suspend fun bulkRename(items: List<ManagedFileItem>, rawPrefix: String): FileOperationResult = withContext(Dispatchers.IO) {
    if (items.isEmpty()) return@withContext FileOperationResult.Error("No files selected")
    val prefix = FileMerger.sanitizeFileName(rawPrefix.trim()).substringBeforeLast('.')
    if (prefix.isBlank() || prefix == "downloaded_file") {
      return@withContext FileOperationResult.Error("Enter a valid base prefix for bulk rename")
    }

    val nonRenamable = items.filter { !it.canRename }
    if (nonRenamable.isNotEmpty()) {
      return@withContext FileOperationResult.PermissionRequired("${nonRenamable.size} selected file(s) cannot be renamed without permission")
    }

    var renamedCount = 0
    items.forEachIndexed { index, item ->
      val extSuffix = if (item.extension.isNotEmpty()) ".${item.extension}" else ""
      val targetName = "${prefix}_${index + 1}$extSuffix"
      if (renameFile(item, targetName) is FileOperationResult.Success) {
        renamedCount++
      }
    }

    if (renamedCount == items.size) {
      FileOperationResult.Success("Renamed $renamedCount file(s)")
    } else if (renamedCount > 0) {
      FileOperationResult.Success("Renamed $renamedCount of ${items.size} file(s)")
    } else {
      FileOperationResult.Error("Unable to rename selected files")
    }
  }

  suspend fun deleteFiles(items: List<ManagedFileItem>): FileOperationResult = withContext(Dispatchers.IO) {
    if (items.isEmpty()) return@withContext FileOperationResult.Error("No files selected")
    var deletedCount = 0
    var permissionDeniedCount = 0

    for (item in items) {
      try {
        val deleted = when {
          item.localFile != null -> !item.localFile.exists() || item.localFile.delete()
          item.source == FileSource.SAF_FOLDER && item.contentUri != null ->
            DocumentsContract.deleteDocument(contentResolver, item.contentUri)
          item.contentUri != null ->
            contentResolver.delete(item.contentUri, null, null) > 0
          else -> false
        }
        if (deleted) deletedCount++
      } catch (_: SecurityException) {
        permissionDeniedCount++
      } catch (_: Exception) {
      }
    }

    when {
      deletedCount == items.size -> FileOperationResult.Success("Deleted $deletedCount file(s)")
      permissionDeniedCount > 0 && deletedCount == 0 ->
        FileOperationResult.PermissionRequired("Permission denied to delete selected file(s). Use SAF folder access if external.")
      deletedCount > 0 ->
        FileOperationResult.Success("Deleted $deletedCount of ${items.size} file(s)")
      else -> FileOperationResult.Error("Could not delete selected file(s)")
    }
  }

  suspend fun copyFile(
    item: ManagedFileItem,
    targetLocalDir: File? = null,
    targetSafTreeUri: Uri? = null
  ): FileOperationResult = withContext(Dispatchers.IO) {
    try {
      if (targetLocalDir != null) {
        if (!targetLocalDir.exists()) targetLocalDir.mkdirs()
        val destFile = resolveUniqueLocalFile(targetLocalDir, item.name)
        openItemInputStream(item)?.use { input ->
          FileOutputStream(destFile).use { output ->
            streamCopy(input, output)
          }
        } ?: return@withContext FileOperationResult.Error("Unable to read ${item.name}")
        return@withContext FileOperationResult.Success("Copied to ${destFile.name}")
      }

      if (targetSafTreeUri != null) {
        val parentDocId = DocumentsContract.getTreeDocumentId(targetSafTreeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(targetSafTreeUri, parentDocId)
        val createdUri = DocumentsContract.createDocument(
          contentResolver,
          parentDocUri,
          item.mimeType,
          item.name
        ) ?: return@withContext FileOperationResult.Error("Unable to create file in SAF folder")

        openItemInputStream(item)?.use { input ->
          contentResolver.openOutputStream(createdUri)?.use { output ->
            streamCopy(input, output)
          } ?: return@withContext FileOperationResult.Error("Unable to write to SAF destination")
        } ?: return@withContext FileOperationResult.Error("Unable to read ${item.name}")
        return@withContext FileOperationResult.Success("Copied ${item.name} to selected folder")
      }

      FileOperationResult.Error("No destination folder selected")
    } catch (se: SecurityException) {
      FileOperationResult.PermissionRequired("Write permission denied for destination folder")
    } catch (e: Exception) {
      FileOperationResult.Error("Copy failed: ${e.localizedMessage ?: "Unknown error"}")
    }
  }

  suspend fun moveFile(
    item: ManagedFileItem,
    targetLocalDir: File? = null,
    targetSafTreeUri: Uri? = null
  ): FileOperationResult = withContext(Dispatchers.IO) {
    if (targetLocalDir != null && item.localFile != null) {
      if (item.localFile.parentFile?.absolutePath == targetLocalDir.absolutePath) {
        return@withContext FileOperationResult.Error("${item.name} is already in that folder")
      }
      if (!targetLocalDir.exists()) targetLocalDir.mkdirs()
      val destFile = resolveUniqueLocalFile(targetLocalDir, item.name)
      if (item.localFile.renameTo(destFile)) {
        return@withContext FileOperationResult.Success("Moved ${destFile.name}")
      }
    }

    val copyRes = copyFile(item, targetLocalDir, targetSafTreeUri)
    if (copyRes !is FileOperationResult.Success) {
      return@withContext copyRes
    }

    val deleteRes = deleteFiles(listOf(item))
    return@withContext when (deleteRes) {
      is FileOperationResult.Success -> FileOperationResult.Success("Moved ${item.name}")
      is FileOperationResult.PermissionRequired ->
        FileOperationResult.PermissionRequired("Copied ${item.name}, but original could not be deleted without permission")
      is FileOperationResult.Error ->
        FileOperationResult.Error("Copied ${item.name}, but could not remove original")
    }
  }

  suspend fun createFolder(
    rawFolderName: String,
    parentLocalDir: File? = null,
    parentSafTreeUri: Uri? = null
  ): FileOperationResult = withContext(Dispatchers.IO) {
    val cleanName = FileMerger.sanitizeFileName(rawFolderName.trim())
    if (cleanName.isBlank() || cleanName == "downloaded_file") {
      return@withContext FileOperationResult.Error("Enter a valid folder name")
    }

    try {
      if (parentSafTreeUri != null) {
        val parentDocId = DocumentsContract.getTreeDocumentId(parentSafTreeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(parentSafTreeUri, parentDocId)
        val created = DocumentsContract.createDocument(
          contentResolver,
          parentDocUri,
          DocumentsContract.Document.MIME_TYPE_DIR,
          cleanName
        )
        return@withContext if (created != null) {
          FileOperationResult.Success("Created folder '$cleanName'")
        } else {
          FileOperationResult.Error("Could not create folder in SAF location")
        }
      }

      val targetParent = parentLocalDir ?: getJaasDownloadsDir()
      val newDir = File(targetParent, cleanName)
      if (newDir.exists()) {
        return@withContext FileOperationResult.Error("Folder '$cleanName' already exists")
      }
      if (newDir.mkdirs()) {
        FileOperationResult.Success("Created folder '$cleanName'")
      } else {
        FileOperationResult.Error("Could not create folder '$cleanName'")
      }
    } catch (se: SecurityException) {
      FileOperationResult.PermissionRequired("Permission denied to create folder")
    } catch (e: Exception) {
      FileOperationResult.Error("Create folder failed: ${e.localizedMessage ?: "Unknown error"}")
    }
  }

  suspend fun computeStorageSummary(items: List<ManagedFileItem>): StorageSummary = withContext(Dispatchers.IO) {
    val dir = getJaasDownloadsDir()
    val (total, available, used) = try {
      val stat = StatFs(dir.absolutePath)
      val totalBytes = stat.totalBytes.takeIf { it > 0L }
      val availBytes = stat.availableBytes.takeIf { it >= 0L }
      val usedBytes = if (totalBytes != null && availBytes != null) (totalBytes - availBytes).coerceAtLeast(0L) else null
      Triple(totalBytes, availBytes, usedBytes)
    } catch (_: Throwable) {
      Triple(null, null, null)
    }

    val jaasBytes = items
      .filter { it.source == FileSource.JAAS_DOWNLOADS }
      .sumOf { it.sizeBytes }

    val counts = FileCategory.entries.associateWith { cat ->
      items.count { FileCategorizer.matchesCategory(it, cat) }
    }

    StorageSummary(
      totalStorageBytes = total,
      usedStorageBytes = used,
      availableStorageBytes = available,
      jaasDownloadsBytes = jaasBytes,
      categoryCounts = counts
    )
  }

  suspend fun computeFileSha256(item: ManagedFileItem): String? = withContext(Dispatchers.IO) {
    try {
      openItemInputStream(item)?.use { input ->
        FileCategorizer.computeSha256Streaming(input)
      }
    } catch (_: Throwable) {
      null
    }
  }

  suspend fun findDuplicates(items: List<ManagedFileItem>): List<DuplicateGroup> = withContext(Dispatchers.IO) {
    val sizeCandidates = items
      .filter { it.sizeBytes > 0L }
      .groupBy { it.sizeBytes }
      .filterValues { it.size > 1 }

    val result = mutableListOf<DuplicateGroup>()
    for ((size, group) in sizeCandidates) {
      coroutineContext.ensureActive()
      val byHash = mutableMapOf<String, MutableList<ManagedFileItem>>()
      for (file in group) {
        coroutineContext.ensureActive()
        val hash = computeFileSha256(file) ?: continue
        byHash.getOrPut(hash) { mutableListOf() }.add(file)
      }
      byHash.forEach { (hash, matched) ->
        if (matched.size > 1) {
          result.add(
            DuplicateGroup(
              fileSize = size,
              sha256 = hash,
              files = matched
            )
          )
        }
      }
    }

    result.sortedByDescending { it.fileSize }
  }

  private fun openItemInputStream(item: ManagedFileItem): InputStream? {
    if (item.localFile != null && item.localFile.exists()) {
      return FileInputStream(item.localFile)
    }
    if (item.contentUri != null) {
      return contentResolver.openInputStream(item.contentUri)
    }
    return null
  }

  private fun streamCopy(input: InputStream, output: java.io.OutputStream) {
    val buffer = ByteArray(65536)
    var read: Int
    while (input.read(buffer).also { read = it } != -1) {
      output.write(buffer, 0, read)
    }
    output.flush()
  }

  private fun resolveUniqueLocalFile(dir: File, originalName: String): File {
    val sanitized = FileMerger.sanitizeFileName(originalName)
    var candidate = File(dir, sanitized)
    if (!candidate.exists()) return candidate

    val dotIdx = sanitized.lastIndexOf('.')
    val base = if (dotIdx > 0) sanitized.substring(0, dotIdx) else sanitized
    val ext = if (dotIdx > 0) sanitized.substring(dotIdx) else ""
    var counter = 1
    while (candidate.exists()) {
      candidate = File(dir, "${base}_(${counter})$ext")
      counter++
    }
    return candidate
  }
}
