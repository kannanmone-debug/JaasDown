package com.example.ui.downloads

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.example.data.entity.DownloadHistoryEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.files.AvailabilityCheckResult
import com.example.files.DownloadFileResolver
import com.example.files.ResolvedDownloadTarget
import java.io.File

object FileActionHelper {

  fun buildOpenIntent(context: Context, target: ResolvedDownloadTarget): Intent? {
    val uri = DownloadFileResolver.buildShareableUri(context, target) ?: return null
    val mimeType = DownloadFileResolver.inferAccurateMimeType(
      context = context,
      fileName = target.displayName,
      uri = uri,
      fallbackMime = target.mimeType
    )
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, mimeType)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      if (context !is Activity) {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }
  }

  fun buildShareIntent(context: Context, target: ResolvedDownloadTarget): Intent? {
    val uri = DownloadFileResolver.buildShareableUri(context, target) ?: return null
    val mimeType = DownloadFileResolver.inferAccurateMimeType(
      context = context,
      fileName = target.displayName,
      uri = uri,
      fallbackMime = target.mimeType
    )
    return Intent(Intent.ACTION_SEND).apply {
      type = mimeType
      putExtra(Intent.EXTRA_STREAM, uri)
      clipData = ClipData.newRawUri(target.displayName, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      if (context !is Activity) {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }
  }

  fun openResolvedTarget(context: Context, target: ResolvedDownloadTarget): Boolean {
    val viewIntent = buildOpenIntent(context, target)
    if (viewIntent == null) {
      Toast.makeText(context, "File could not be accessed on storage", Toast.LENGTH_SHORT).show()
      return false
    }
    return try {
      val chooser = Intent.createChooser(viewIntent, "Open with").apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      }
      context.startActivity(chooser)
      true
    } catch (_: ActivityNotFoundException) {
      Toast.makeText(context, "No app installed to open ${target.displayName}", Toast.LENGTH_SHORT).show()
      false
    } catch (e: Exception) {
      Toast.makeText(
        context,
        "Could not open file: ${e.localizedMessage ?: "Permission or viewer error"}",
        Toast.LENGTH_SHORT
      ).show()
      false
    }
  }

  fun shareResolvedTarget(context: Context, target: ResolvedDownloadTarget): Boolean {
    val shareIntent = buildShareIntent(context, target)
    if (shareIntent == null) {
      Toast.makeText(context, "File does not exist for sharing", Toast.LENGTH_SHORT).show()
      return false
    }
    return try {
      val chooser = Intent.createChooser(shareIntent, "Share file").apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      }
      context.startActivity(chooser)
      true
    } catch (e: Exception) {
      Toast.makeText(context, "Could not share file: ${e.localizedMessage ?: "Error"}", Toast.LENGTH_SHORT).show()
      false
    }
  }

  fun openFile(
    context: Context,
    task: DownloadTaskEntity,
    defaultDownloadDir: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "Downloads"),
    history: DownloadHistoryEntity? = null,
    torrentPaths: List<String> = emptyList(),
    defaultStorageTreeUri: String = ""
  ) {
    when (
      val res = DownloadFileResolver.resolveAndVerifyTask(
        context = context,
        task = task,
        history = history,
        torrentRelativePaths = torrentPaths,
        defaultDownloadDir = defaultDownloadDir,
        defaultStorageTreeUri = defaultStorageTreeUri
      )
    ) {
      is AvailabilityCheckResult.Available -> openResolvedTarget(context, res.target)
      is AvailabilityCheckResult.Missing -> {
        Toast.makeText(context, "File missing on storage. Tap Locate File to re-link.", Toast.LENGTH_SHORT).show()
      }
    }
  }

  fun shareFile(
    context: Context,
    task: DownloadTaskEntity,
    defaultDownloadDir: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "Downloads"),
    history: DownloadHistoryEntity? = null,
    torrentPaths: List<String> = emptyList(),
    defaultStorageTreeUri: String = ""
  ) {
    when (
      val res = DownloadFileResolver.resolveAndVerifyTask(
        context = context,
        task = task,
        history = history,
        torrentRelativePaths = torrentPaths,
        defaultDownloadDir = defaultDownloadDir,
        defaultStorageTreeUri = defaultStorageTreeUri
      )
    ) {
      is AvailabilityCheckResult.Available -> shareResolvedTarget(context, res.target)
      is AvailabilityCheckResult.Missing -> {
        Toast.makeText(context, "File missing on storage", Toast.LENGTH_SHORT).show()
      }
    }
  }

  fun openHistoryFile(
    context: Context,
    history: DownloadHistoryEntity,
    defaultDownloadDir: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "Downloads")
  ) {
    val target = DownloadFileResolver.resolveHistoryEntry(context, history, defaultDownloadDir)
    if (target == null) {
      Toast.makeText(context, "File missing on storage", Toast.LENGTH_SHORT).show()
      return
    }
    openResolvedTarget(context, target)
  }

  fun shareHistoryFile(
    context: Context,
    history: DownloadHistoryEntity,
    defaultDownloadDir: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "Downloads")
  ) {
    val target = DownloadFileResolver.resolveHistoryEntry(context, history, defaultDownloadDir)
    if (target == null) {
      Toast.makeText(context, "File does not exist for sharing", Toast.LENGTH_SHORT).show()
      return
    }
    shareResolvedTarget(context, target)
  }

  fun isValidFilename(name: String): Boolean {
    if (name.isBlank()) return false
    val invalidChars = listOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')
    return name.none { it in invalidChars }
  }
}
