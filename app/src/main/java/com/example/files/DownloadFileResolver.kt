package com.example.files

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.data.entity.DownloadHistoryEntity
import com.example.data.entity.DownloadSegmentEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.engine.FileMerger
import java.io.File
import java.util.Locale

sealed class ResolvedDownloadTarget {
  abstract val displayName: String
  abstract val sizeBytes: Long
  abstract val mimeType: String
  abstract val storageReference: String

  data class LocalFile(
    val file: File,
    override val displayName: String,
    override val sizeBytes: Long,
    override val mimeType: String
  ) : ResolvedDownloadTarget() {
    override val storageReference: String
      get() = file.absolutePath
  }

  data class ContentUri(
    val uri: Uri,
    override val displayName: String,
    override val sizeBytes: Long,
    override val mimeType: String,
    val isMediaStore: Boolean
  ) : ResolvedDownloadTarget() {
    override val storageReference: String
      get() = uri.toString()
  }
}

sealed class AvailabilityCheckResult {
  data class Available(
    val target: ResolvedDownloadTarget,
    val needsRepair: Boolean = false,
    val repairedDirectory: String = ""
  ) : AvailabilityCheckResult()

  data class Missing(val reason: String) : AvailabilityCheckResult()
}

sealed class RenameTargetResult {
  data class Success(
    val newDisplayName: String,
    val newFinalUri: String,
    val newDownloadDirectory: String
  ) : RenameTargetResult()

  data class Error(val message: String) : RenameTargetResult()
}

object DownloadFileResolver {

  fun isTemporaryArtifactName(name: String): Boolean {
    val lower = name.trim().lowercase(Locale.ROOT)
    return lower.endsWith(".tmp") ||
      lower.endsWith(".part") ||
      lower.endsWith(".crdownload") ||
      lower.contains(".merging_")
  }

  fun isValidNonTempLocalFile(
    file: File,
    expectedSize: Long = 0L,
    strictSizeMatch: Boolean = false
  ): Boolean {
    if (!file.exists() || !file.isFile || !file.canRead()) return false
    if (isTemporaryArtifactName(file.name)) return false
    val actualSize = file.length()
    if (actualSize <= 0L) return false
    if (strictSizeMatch && expectedSize > 0L && actualSize != expectedSize) return false
    return true
  }

  fun verifyTargetExists(
    context: Context?,
    pathOrUri: String,
    expectedSize: Long = 0L,
    strictSizeMatch: Boolean = false
  ): Boolean {
    if (pathOrUri.isBlank()) return false
    return if (pathOrUri.startsWith("content://")) {
      if (context == null) return false
      verifyContentUri(
        context = context,
        uri = Uri.parse(pathOrUri),
        fallbackName = "",
        fallbackMime = "",
        expectedSize = expectedSize,
        strictSizeMatch = strictSizeMatch
      ) != null
    } else {
      isValidNonTempLocalFile(File(pathOrUri), expectedSize = expectedSize, strictSizeMatch = strictSizeMatch)
    }
  }

  fun verifyContentUri(
    context: Context,
    uri: Uri,
    fallbackName: String = "",
    fallbackMime: String = "",
    expectedSize: Long = 0L,
    strictSizeMatch: Boolean = false
  ): ResolvedDownloadTarget.ContentUri? {
    if (uri.scheme != "content") return null
    val resolver = context.contentResolver
    val isMediaStore = uri.authority == MediaStore.AUTHORITY || uri.toString().startsWith("content://media/")

    // If this is a SAF tree root without an individual document segment, it's a folder rather than a file
    if (isTreeRootOnlyUri(context, uri)) return null

    var queriedName = ""
    var queriedSize = -1L
    var queriedMime = ""

    try {
      resolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
        null,
        null,
        null
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
          if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
            queriedName = cursor.getString(nameIdx).orEmpty()
          }
          if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
            queriedSize = cursor.getLong(sizeIdx)
          }
        }
      }
    } catch (_: SecurityException) {
      return null
    } catch (_: Throwable) {
    }

    try {
      queriedMime = resolver.getType(uri).orEmpty()
    } catch (_: SecurityException) {
      return null
    } catch (_: Throwable) {
    }

    if (queriedMime == DocumentsContract.Document.MIME_TYPE_DIR) {
      return null
    }

    val docFile = if (!isMediaStore) {
      try {
        DocumentFile.fromSingleUri(context, uri)
      } catch (_: Throwable) {
        null
      }
    } else null

    if (docFile != null) {
      try {
        if (!docFile.exists() || docFile.isDirectory) {
          return null
        }
        if (queriedName.isBlank()) queriedName = docFile.name.orEmpty()
        if (queriedSize <= 0L) queriedSize = docFile.length()
      } catch (_: SecurityException) {
        return null
      } catch (_: Throwable) {
      }
    }

    // Confirm actual stream / AssetFileDescriptor readability
    var fdLength = -1L
    val isReadable = try {
      resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
        fdLength = afd.length
        true
      } ?: false
    } catch (_: SecurityException) {
      return null
    } catch (_: Throwable) {
      try {
        resolver.openInputStream(uri)?.use { stream ->
          fdLength = stream.available().toLong()
          true
        } ?: false
      } catch (_: SecurityException) {
        return null
      } catch (_: Throwable) {
        false
      }
    }

    if (!isReadable) return null

    val resolvedName = queriedName.ifBlank { fallbackName }.ifBlank { uri.lastPathSegment.orEmpty().substringAfterLast('/') }
    if (isTemporaryArtifactName(resolvedName)) return null

    val resolvedSize = when {
      queriedSize > 0L -> queriedSize
      fdLength > 0L -> fdLength
      else -> 0L
    }

    if (strictSizeMatch && expectedSize > 0L && resolvedSize > 0L && resolvedSize != expectedSize) {
      return null
    }

    val resolvedMime = inferAccurateMimeType(context, resolvedName, uri, queriedMime.ifBlank { fallbackMime })
    return ResolvedDownloadTarget.ContentUri(
      uri = uri,
      displayName = resolvedName,
      sizeBytes = resolvedSize,
      mimeType = resolvedMime,
      isMediaStore = isMediaStore
    )
  }

  fun resolveAndVerifyTask(
    context: Context,
    task: DownloadTaskEntity,
    history: DownloadHistoryEntity? = null,
    torrentRelativePaths: List<String> = emptyList(),
    defaultDownloadDir: File,
    defaultStorageTreeUri: String = ""
  ): AvailabilityCheckResult {
    // 1. Authoritative finalUri stored on the task
    if (task.finalUri.isNotBlank()) {
      resolveDirectPathOrUri(
        context = context,
        pathOrUri = task.finalUri,
        expectedName = task.fileName,
        fallbackMime = task.mimeType,
        expectedSize = task.fileSize,
        torrentRelativePaths = torrentRelativePaths
      )?.let { resolved ->
        return AvailabilityCheckResult.Available(
          target = resolved,
          needsRepair = resolved.storageReference != task.finalUri,
          repairedDirectory = computeDirectoryForTarget(resolved)
        )
      }
    }

    // 2. Linked history entry
    if (history != null && history.filePath.isNotBlank()) {
      resolveDirectPathOrUri(
        context = context,
        pathOrUri = history.filePath,
        expectedName = history.fileName.ifBlank { task.fileName },
        fallbackMime = task.mimeType,
        expectedSize = task.fileSize.takeIf { it > 0L } ?: history.fileSize,
        torrentRelativePaths = torrentRelativePaths
      )?.let { resolved ->
        return AvailabilityCheckResult.Available(
          target = resolved,
          needsRepair = true,
          repairedDirectory = computeDirectoryForTarget(resolved)
        )
      }
    }

    // 3. Recorded task.downloadDirectory (could be local directory, SAF document/tree URI, or blank)
    val candidateDirs = linkedSetOf<File>()
    if (task.downloadDirectory.startsWith("content://")) {
      resolveInContentTreeOrDoc(
        context = context,
        uriString = task.downloadDirectory,
        expectedName = task.fileName,
        fallbackMime = task.mimeType,
        expectedSize = task.fileSize
      )?.let { resolved ->
        return AvailabilityCheckResult.Available(
          target = resolved,
          needsRepair = true,
          repairedDirectory = task.downloadDirectory
        )
      }
    } else if (task.downloadDirectory.isNotBlank()) {
      candidateDirs.add(File(task.downloadDirectory))
    }
    candidateDirs.add(defaultDownloadDir)

    for (dir in candidateDirs) {
      findInLocalDirectory(dir, task, torrentRelativePaths)?.let { localTarget ->
        return AvailabilityCheckResult.Available(
          target = localTarget,
          needsRepair = true,
          repairedDirectory = localTarget.file.parent ?: dir.absolutePath
        )
      }
    }

    // 4. Configured or persisted SAF trees (verify without guessing or faking)
    val treeUrisToProbe = linkedSetOf<String>()
    if (defaultStorageTreeUri.isNotBlank()) {
      treeUrisToProbe.add(defaultStorageTreeUri)
    }
    try {
      context.contentResolver.persistedUriPermissions
        .filter { it.isReadPermission }
        .forEach { treeUrisToProbe.add(it.uri.toString()) }
    } catch (_: Throwable) {
    }

    for (treeUri in treeUrisToProbe) {
      resolveInContentTreeOrDoc(
        context = context,
        uriString = treeUri,
        expectedName = task.fileName,
        fallbackMime = task.mimeType,
        expectedSize = task.fileSize
      )?.let { resolved ->
        return AvailabilityCheckResult.Available(
          target = resolved,
          needsRepair = true,
          repairedDirectory = treeUri
        )
      }
    }

    // 5. MediaStore collections (strict name + size match where available)
    searchMediaStore(context, task.fileName, task.mimeType, task.fileSize)?.let { msTarget ->
      return AvailabilityCheckResult.Available(
        target = msTarget,
        needsRepair = true,
        repairedDirectory = msTarget.uri.toString()
      )
    }

    return AvailabilityCheckResult.Missing("File does not exist or could not be accessed in storage")
  }

  fun resolveHistoryEntry(
    context: Context,
    history: DownloadHistoryEntity,
    defaultDownloadDir: File
  ): ResolvedDownloadTarget? {
    resolveDirectPathOrUri(
      context = context,
      pathOrUri = history.filePath,
      expectedName = history.fileName,
      fallbackMime = "",
      expectedSize = history.fileSize
    )?.let { return it }

    val dummyTask = DownloadTaskEntity(
      id = history.downloadTaskId,
      url = "",
      fileName = history.fileName,
      fileSize = history.fileSize
    )
    return findInLocalDirectory(defaultDownloadDir, dummyTask, emptyList())
      ?: searchMediaStore(context, history.fileName, "", history.fileSize)
  }

  private fun resolveDirectPathOrUri(
    context: Context,
    pathOrUri: String,
    expectedName: String,
    fallbackMime: String,
    expectedSize: Long,
    torrentRelativePaths: List<String> = emptyList()
  ): ResolvedDownloadTarget? {
    if (pathOrUri.isBlank()) return null
    if (pathOrUri.startsWith("content://")) {
      return verifyContentUri(
        context = context,
        uri = Uri.parse(pathOrUri),
        fallbackName = expectedName,
        fallbackMime = fallbackMime,
        expectedSize = expectedSize,
        strictSizeMatch = false
      )
    }

    val directFile = File(pathOrUri)
    if (isValidNonTempLocalFile(directFile, expectedSize, strictSizeMatch = false)) {
      return ResolvedDownloadTarget.LocalFile(
        file = directFile,
        displayName = directFile.name,
        sizeBytes = directFile.length(),
        mimeType = inferAccurateMimeType(context, directFile.name, null, fallbackMime)
      )
    }

    // Multi-file torrent completed folder: resolve primary file inside directory
    if (directFile.exists() && directFile.isDirectory) {
      findBestFileInTorrentDirectory(context, directFile, expectedName, fallbackMime, torrentRelativePaths)?.let {
        return it
      }
    }
    return null
  }

  private fun findInLocalDirectory(
    dir: File,
    task: DownloadTaskEntity,
    torrentRelativePaths: List<String>
  ): ResolvedDownloadTarget.LocalFile? {
    if (!dir.exists() || !dir.isDirectory) return null

    // A. Explicit torrent relative paths from torrent_files
    for (relPath in torrentRelativePaths) {
      val f = File(dir, relPath)
      if (isValidNonTempLocalFile(f, expectedSize = 0L, strictSizeMatch = false)) {
        return ResolvedDownloadTarget.LocalFile(
          file = f,
          displayName = f.name,
          sizeBytes = f.length(),
          mimeType = FileCategorizer.inferMimeType(f.name, "")
        )
      }
    }

    // B. Exact fileName and sanitized fileName + collision-renamed stems
    val sanitized = FileMerger.sanitizeFileName(task.fileName)
    val candidates = linkedSetOf(task.fileName, sanitized)
    for (candidateName in candidates) {
      if (candidateName.isBlank()) continue
      val f = File(dir, candidateName)
      if (isValidNonTempLocalFile(f, expectedSize = 0L, strictSizeMatch = false)) {
        return ResolvedDownloadTarget.LocalFile(
          file = f,
          displayName = f.name,
          sizeBytes = f.length(),
          mimeType = FileCategorizer.inferMimeType(f.name, task.mimeType)
        )
      }
      if (f.exists() && f.isDirectory) {
        findBestFileInDirectory(f, task.fileName, task.mimeType, task.fileSize)?.let { return it }
      }
    }

    // C. Search shallow local directory tree (depth <= 2) for exact size + matching stem/extension
    // Only match if fileSize > 0 and either sanitized name matches OR size + extension matches
    val files = mutableListOf<File>()
    collectNonTempFiles(dir, depth = 0, maxDepth = 2, out = files)

    val expectedExt = FileCategorizer.extractExtension(task.fileName)
    val expectedStemPrefix = FileMerger.sanitizeFileName(task.fileName)
      .substringBeforeLast('.')
      .lowercase(Locale.ROOT)
      .take(16)

    // 1) Normalized name match (ignoring punctuation/whitespace differences between raw & sanitized torrent names)
    val normalizedExpected = normalizeNameForMatch(task.fileName)
    if (normalizedExpected.isNotBlank()) {
      files.firstOrNull { candidate ->
        normalizeNameForMatch(candidate.name) == normalizedExpected &&
          (task.fileSize <= 0L || candidate.length() == task.fileSize)
      }?.let { matched ->
        return ResolvedDownloadTarget.LocalFile(
          file = matched,
          displayName = matched.name,
          sizeBytes = matched.length(),
          mimeType = FileCategorizer.inferMimeType(matched.name, task.mimeType)
        )
      }
    }

    // 2) Exact recorded fileSize match with matching extension or stem prefix (e.g. 3.19 GB collision rename)
    if (task.fileSize > 0L) {
      files.firstOrNull { candidate ->
        if (candidate.length() != task.fileSize) return@firstOrNull false
        val candExt = FileCategorizer.extractExtension(candidate.name)
        val candNorm = normalizeNameForMatch(candidate.name)
        (expectedExt.isNotEmpty() && candExt == expectedExt) ||
          (expectedStemPrefix.length >= 4 && candNorm.contains(normalizeNameForMatch(expectedStemPrefix)))
      }?.let { matched ->
        return ResolvedDownloadTarget.LocalFile(
          file = matched,
          displayName = matched.name,
          sizeBytes = matched.length(),
          mimeType = FileCategorizer.inferMimeType(matched.name, task.mimeType)
        )
      }
    }

    return null
  }

  private fun findBestFileInTorrentDirectory(
    context: Context,
    dir: File,
    expectedName: String,
    fallbackMime: String,
    torrentRelativePaths: List<String>
  ): ResolvedDownloadTarget.LocalFile? {
    for (rel in torrentRelativePaths) {
      val candidate = File(dir, rel.substringAfter('/'))
      if (isValidNonTempLocalFile(candidate)) {
        return ResolvedDownloadTarget.LocalFile(
          file = candidate,
          displayName = candidate.name,
          sizeBytes = candidate.length(),
          mimeType = inferAccurateMimeType(context, candidate.name, null, fallbackMime)
        )
      }
    }
    return findBestFileInDirectory(dir, expectedName, fallbackMime, 0L)
  }

  private fun findBestFileInDirectory(
    dir: File,
    expectedName: String,
    fallbackMime: String,
    expectedSize: Long
  ): ResolvedDownloadTarget.LocalFile? {
    val files = mutableListOf<File>()
    collectNonTempFiles(dir, depth = 0, maxDepth = 3, out = files)
    if (files.isEmpty()) return null

    val chosen = files.firstOrNull {
      expectedSize > 0L && it.length() == expectedSize
    } ?: files.maxByOrNull { it.length() } ?: return null

    return ResolvedDownloadTarget.LocalFile(
      file = chosen,
      displayName = chosen.name,
      sizeBytes = chosen.length(),
      mimeType = FileCategorizer.inferMimeType(chosen.name, fallbackMime)
    )
  }

  private fun collectNonTempFiles(dir: File, depth: Int, maxDepth: Int, out: MutableList<File>) {
    if (depth > maxDepth || !dir.exists() || !dir.isDirectory) return
    val children = dir.listFiles() ?: return
    for (child in children) {
      if (child.isDirectory) {
        if (!child.name.startsWith(".")) {
          collectNonTempFiles(child, depth + 1, maxDepth, out)
        }
      } else if (isValidNonTempLocalFile(child)) {
        out.add(child)
      }
    }
  }

  private fun resolveInContentTreeOrDoc(
    context: Context,
    uriString: String,
    expectedName: String,
    fallbackMime: String,
    expectedSize: Long
  ): ResolvedDownloadTarget.ContentUri? {
    if (!uriString.startsWith("content://")) return null
    val uri = Uri.parse(uriString)
    val isTree = isTreeRootOnlyUri(context, uri)
    if (!isTree) {
      return verifyContentUri(context, uri, expectedName, fallbackMime, expectedSize, strictSizeMatch = false)
    }

    val rootDoc = DocumentFile.fromTreeUri(context, uri) ?: return null
    if (!rootDoc.exists() || !rootDoc.isDirectory) return null

    val directCandidates = linkedSetOf(expectedName, FileMerger.sanitizeFileName(expectedName))
    for (name in directCandidates) {
      if (name.isBlank()) continue
      val found = rootDoc.findFile(name)
      if (found != null && found.exists() && found.isFile) {
        verifyContentUri(context, found.uri, found.name ?: name, fallbackMime, expectedSize, strictSizeMatch = false)?.let {
          return it
        }
      }
    }

    // Check immediate SAF documents when looking for renamed/collided match with exact expectedSize
    if (expectedSize > 0L) {
      val normExpected = normalizeNameForMatch(expectedName)
      val ext = FileCategorizer.extractExtension(expectedName)
      val children = try {
        rootDoc.listFiles()
      } catch (_: Throwable) {
        emptyArray()
      }
      for (child in children) {
        if (child.isDirectory) continue
        val cname = child.name ?: continue
        if (isTemporaryArtifactName(cname)) continue
        if (child.length() == expectedSize &&
          (normalizeNameForMatch(cname) == normExpected || (ext.isNotEmpty() && FileCategorizer.extractExtension(cname) == ext))
        ) {
          verifyContentUri(context, child.uri, cname, fallbackMime, expectedSize, strictSizeMatch = true)?.let {
            return it
          }
        }
      }
    }
    return null
  }

  private fun searchMediaStore(
    context: Context,
    fileName: String,
    fallbackMime: String,
    expectedSize: Long
  ): ResolvedDownloadTarget.ContentUri? {
    if (fileName.isBlank()) return null
    val collections = mutableListOf<Uri>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      collections.add(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
    }
    collections.add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
    collections.add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
    collections.add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)

    val normExpected = normalizeNameForMatch(fileName)
    val projection = arrayOf(
      MediaStore.MediaColumns._ID,
      MediaStore.MediaColumns.DISPLAY_NAME,
      MediaStore.MediaColumns.MIME_TYPE,
      MediaStore.MediaColumns.SIZE
    )

    for (collection in collections) {
      try {
        context.contentResolver.query(
          collection,
          projection,
          null,
          null,
          "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        )?.use { cursor ->
          val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
          val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
          val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
          val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
          var scanned = 0
          while (cursor.moveToNext() && scanned < 250) {
            scanned++
            if (idCol < 0 || nameCol < 0) continue
            val name = cursor.getString(nameCol) ?: continue
            if (isTemporaryArtifactName(name)) continue
            val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
            val nameMatches = name.equals(fileName, ignoreCase = true) ||
              normalizeNameForMatch(name) == normExpected
            val sizeMatches = expectedSize <= 0L || size == expectedSize
            if (nameMatches && sizeMatches) {
              val itemUri = ContentUris.withAppendedId(collection, cursor.getLong(idCol))
              val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
              verifyContentUri(
                context = context,
                uri = itemUri,
                fallbackName = name,
                fallbackMime = rawMime ?: fallbackMime,
                expectedSize = expectedSize,
                strictSizeMatch = false
              )?.let { return it }
            }
          }
        }
      } catch (_: SecurityException) {
      } catch (_: Throwable) {
      }
    }
    return null
  }

  fun buildShareableUri(context: Context, target: ResolvedDownloadTarget): Uri? {
    return when (target) {
      is ResolvedDownloadTarget.ContentUri -> target.uri
      is ResolvedDownloadTarget.LocalFile -> {
        if (!target.file.exists() || !target.file.isFile) return null
        try {
          FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target.file)
        } catch (_: Throwable) {
          null
        }
      }
    }
  }

  fun inferAccurateMimeType(
    context: Context,
    fileName: String,
    uri: Uri?,
    fallbackMime: String?
  ): String {
    val resolverMime = if (uri != null && uri.scheme == "content") {
      try {
        context.contentResolver.getType(uri)
      } catch (_: Throwable) {
        null
      }
    } else null

    val candidate = listOf(resolverMime, fallbackMime)
      .firstOrNull { !it.isNullOrBlank() && it != "*/*" && !it.equals("application/octet-stream", ignoreCase = true) }

    if (!candidate.isNullOrBlank()) return candidate.substringBefore(';').trim()

    val inferred = FileCategorizer.inferMimeType(fileName, fallbackMime)
    if (inferred != "application/octet-stream") return inferred

    val ext = FileCategorizer.extractExtension(fileName)
    return when (ext) {
      "avi" -> "video/x-msvideo"
      "mov" -> "video/quicktime"
      "m4v" -> "video/x-m4v"
      "ts" -> "video/mp2t"
      "flv" -> "video/x-flv"
      "torrent" -> "application/x-bittorrent"
      "iso" -> "application/x-iso9660-image"
      "tar" -> "application/x-tar"
      "gz" -> "application/gzip"
      else -> "*/*"
    }
  }

  fun renameResolvedTarget(
    context: Context,
    target: ResolvedDownloadTarget,
    requestedName: String,
    conflictPolicy: String = "RENAME"
  ): RenameTargetResult {
    val sanitizedInput = sanitizePreservingSpaces(requestedName)
    if (sanitizedInput.isBlank()) {
      return RenameTargetResult.Error("Invalid filename")
    }
    val oldExt = target.displayName.substringAfterLast('.', "")
    val newExt = sanitizedInput.substringAfterLast('.', "")
    val finalName = if (newExt.isEmpty() && oldExt.isNotEmpty() && target.displayName.contains('.')) {
      "$sanitizedInput.$oldExt"
    } else {
      sanitizedInput
    }

    return when (target) {
      is ResolvedDownloadTarget.LocalFile -> {
        val parentDir = target.file.parentFile
          ?: return RenameTargetResult.Error("Missing parent directory")
        val destFile = resolveLocalRenameDestination(parentDir, target.file, finalName, conflictPolicy)
          ?: return RenameTargetResult.Error("A file with that name already exists")

        if (target.file.absolutePath == destFile.absolutePath) {
          return RenameTargetResult.Success(destFile.name, destFile.absolutePath, parentDir.absolutePath)
        }
        val renamed = try {
          if (destFile.exists() && conflictPolicy.equals("OVERWRITE", ignoreCase = true)) {
            destFile.delete()
          }
          target.file.renameTo(destFile)
        } catch (e: Exception) {
          return RenameTargetResult.Error(e.message ?: "Rename failed")
        }
        if (!renamed || !destFile.exists()) {
          RenameTargetResult.Error("Could not rename file on disk")
        } else {
          RenameTargetResult.Success(destFile.name, destFile.absolutePath, parentDir.absolutePath)
        }
      }
      is ResolvedDownloadTarget.ContentUri -> {
        try {
          if (target.isMediaStore) {
            val values = ContentValues().apply {
              put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
            }
            val updated = context.contentResolver.update(target.uri, values, null, null)
            if (updated > 0) {
              RenameTargetResult.Success(finalName, target.uri.toString(), target.uri.toString())
            } else {
              RenameTargetResult.Error("MediaStore denied rename for this file")
            }
          } else {
            val newUri = DocumentsContract.renameDocument(context.contentResolver, target.uri, finalName)
            if (newUri != null) {
              RenameTargetResult.Success(finalName, newUri.toString(), newUri.toString())
            } else {
              RenameTargetResult.Error("Storage provider could not rename file")
            }
          }
        } catch (se: SecurityException) {
          RenameTargetResult.Error("Storage permission denied for renaming this file")
        } catch (e: Exception) {
          RenameTargetResult.Error(e.message ?: "Rename failed")
        }
      }
    }
  }

  fun deleteResolvedTarget(
    context: Context,
    target: ResolvedDownloadTarget
  ): Boolean {
    return when (target) {
      is ResolvedDownloadTarget.LocalFile -> {
        try {
          !target.file.exists() || target.file.delete()
        } catch (_: Throwable) {
          false
        }
      }
      is ResolvedDownloadTarget.ContentUri -> {
        try {
          if (target.isMediaStore) {
            context.contentResolver.delete(target.uri, null, null) > 0
          } else {
            DocumentsContract.deleteDocument(context.contentResolver, target.uri) ||
              (DocumentFile.fromSingleUri(context, target.uri)?.delete() == true)
          }
        } catch (_: Throwable) {
          false
        }
      }
    }
  }

  fun cleanupTaskTempArtifacts(
    task: DownloadTaskEntity,
    segments: List<DownloadSegmentEntity>,
    defaultDownloadDir: File
  ) {
    segments.forEach { seg ->
      try {
        File(seg.temporaryFilePath).takeIf { it.exists() }?.delete()
      } catch (_: Throwable) {
      }
    }
    val candidateDirs = linkedSetOf(defaultDownloadDir)
    if (task.downloadDirectory.isNotBlank() && !task.downloadDirectory.startsWith("content://")) {
      candidateDirs.add(File(task.downloadDirectory))
    }
    val sanitized = FileMerger.sanitizeFileName(task.fileName)
    for (dir in candidateDirs) {
      try {
        File(dir, "${sanitized}_${task.id}.tmp").takeIf { it.exists() }?.delete()
        File(dir, "${task.fileName}_${task.id}.tmp").takeIf { it.exists() }?.delete()
      } catch (_: Throwable) {
      }
    }
  }

  private fun computeDirectoryForTarget(target: ResolvedDownloadTarget): String {
    return when (target) {
      is ResolvedDownloadTarget.LocalFile -> target.file.parent.orEmpty()
      is ResolvedDownloadTarget.ContentUri -> target.uri.toString()
    }
  }

  private fun resolveLocalRenameDestination(
    dir: File,
    currentFile: File,
    desiredName: String,
    conflictPolicy: String
  ): File? {
    val clean = sanitizePreservingSpaces(desiredName)
    val baseTarget = File(dir, clean)
    if (!baseTarget.exists() || baseTarget.absolutePath == currentFile.absolutePath) {
      return baseTarget
    }
    return when (conflictPolicy.uppercase(Locale.ROOT)) {
      "OVERWRITE" -> baseTarget
      "SKIP" -> null
      else -> {
        val dotIndex = clean.lastIndexOf('.')
        val stem = if (dotIndex > 0) clean.substring(0, dotIndex) else clean
        val ext = if (dotIndex > 0) clean.substring(dotIndex) else ""
        for (i in 1..999) {
          val candidate = File(dir, "$stem ($i)$ext")
          if (!candidate.exists()) return candidate
        }
        File(dir, "${stem}_${System.currentTimeMillis()}$ext")
      }
    }
  }

  private fun sanitizePreservingSpaces(rawName: String): String {
    val leaf = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
    val cleaned = leaf.replace(Regex("[/:*?\"<>|]"), "_").trim()
    return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "" else cleaned
  }

  private fun isTreeRootOnlyUri(context: Context, uri: Uri): Boolean {
    return try {
      if (!DocumentsContract.isTreeUri(uri)) return false
      val segs = uri.pathSegments.orEmpty()
      val hasDocumentSegment = (segs.size >= 2 && segs[0] == "document") ||
        (segs.size >= 4 && segs[0] == "tree" && segs[2] == "document")
      !hasDocumentSegment && !DocumentsContract.isDocumentUri(context, uri)
    } catch (_: Throwable) {
      false
    }
  }

  private fun normalizeNameForMatch(name: String): String {
    return name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
  }
}
