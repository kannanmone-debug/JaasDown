package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.MainActivity
import com.example.R
import com.example.data.entity.DownloadTaskEntity
import com.example.ui.dashboard.formatBytes
import com.example.ui.dashboard.formatEta
import com.example.ui.dashboard.formatSpeed
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class DownloadNotificationHelper(private val context: Context) {

  private val notificationManager =
    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

  private val lastTaskNotifyTimes = ConcurrentHashMap<Long, Long>()
  @Volatile
  private var lastSummaryNotifyTime: Long = 0L
  @Volatile
  var notificationsEnabled: Boolean = true
  @Volatile
  var completionSoundEnabled: Boolean = true

  fun createNotificationChannels() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val activeChannel = NotificationChannel(
        CHANNEL_ACTIVE_DOWNLOADS,
        "Active Downloads",
        NotificationManager.IMPORTANCE_LOW
      ).apply {
        description = "Shows ongoing file download progress"
        setShowBadge(false)
      }

      val statusChannel = NotificationChannel(
        CHANNEL_DOWNLOAD_STATUS,
        "Download Status",
        NotificationManager.IMPORTANCE_DEFAULT
      ).apply {
        description = "Notifications for completed, paused, and failed downloads"
      }

      notificationManager.createNotificationChannel(activeChannel)
      notificationManager.createNotificationChannel(statusChannel)
    }
  }

  fun canPostNotifications(): Boolean {
    if (!notificationsEnabled) return false
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
      ) == PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
  }

  fun taskNotificationId(taskId: Long): Int {
    return BASE_TASK_NOTIFICATION_ID + (taskId % 100_000L).toInt()
  }

  fun buildForegroundSummaryNotification(
    activeCount: Int,
    totalSpeedBps: Long,
    overallProgressPercent: Int
  ): Notification {
    val openAppIntent = createOpenAppPendingIntent()
    val pauseAllIntent = createServiceActionPendingIntent(ACTION_PAUSE_ALL, -1L)

    val title = if (activeCount <= 1) {
      "Downloading 1 file"
    } else {
      "Downloading $activeCount files"
    }
    val contentText = if (totalSpeedBps > 0L) {
      "$overallProgressPercent% • ${formatSpeed(totalSpeedBps)}"
    } else {
      "Preparing active downloads..."
    }

    return NotificationCompat.Builder(context, CHANNEL_ACTIVE_DOWNLOADS)
      .setSmallIcon(R.drawable.ic_download)
      .setContentTitle(title)
      .setContentText(contentText)
      .setContentIntent(openAppIntent)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setGroup(GROUP_KEY_DOWNLOADS)
      .setGroupSummary(true)
      .setProgress(100, overallProgressPercent.coerceIn(0, 100), overallProgressPercent <= 0)
      .addAction(R.drawable.ic_pause, "Pause All", pauseAllIntent)
      .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
      .build()
  }

  fun notifySummaryUpdate(
    activeCount: Int,
    totalSpeedBps: Long,
    overallProgressPercent: Int,
    force: Boolean = false
  ) {
    val now = System.currentTimeMillis()
    if (!force && now - lastSummaryNotifyTime < NOTIFY_THROTTLE_MS) return
    lastSummaryNotifyTime = now
    if (!canPostNotifications()) return

    val notification = buildForegroundSummaryNotification(activeCount, totalSpeedBps, overallProgressPercent)
    notifySafely(SUMMARY_NOTIFICATION_ID, notification)
  }

  fun notifyTaskProgress(
    task: DownloadTaskEntity,
    speedBps: Long,
    etaSeconds: Long?,
    force: Boolean = false
  ) {
    val now = System.currentTimeMillis()
    val prev = lastTaskNotifyTimes[task.id] ?: 0L
    if (!force && now - prev < NOTIFY_THROTTLE_MS) return
    lastTaskNotifyTimes[task.id] = now
    if (!canPostNotifications()) return

    val percent = if (task.fileSize > 0L) {
      ((task.downloadedBytes * 100L) / task.fileSize).toInt().coerceIn(0, 100)
    } else 0

    val etaPart = if (etaSeconds != null && etaSeconds > 0L) " • ${formatEta(etaSeconds)} left" else ""
    val speedPart = if (speedBps > 0L) formatSpeed(speedBps) else "Connecting..."
    val sizePart = if (task.fileSize > 0L) "${formatBytes(task.downloadedBytes)} / ${formatBytes(task.fileSize)}" else formatBytes(task.downloadedBytes)

    val pauseIntent = createServiceActionPendingIntent(ACTION_PAUSE, task.id)
    val cancelIntent = createServiceActionPendingIntent(ACTION_CANCEL, task.id)

    val notification = NotificationCompat.Builder(context, CHANNEL_ACTIVE_DOWNLOADS)
      .setSmallIcon(R.drawable.ic_download)
      .setContentTitle(task.fileName)
      .setContentText("$percent% • $speedPart$etaPart")
      .setSubText(sizePart)
      .setContentIntent(createOpenAppPendingIntent())
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setGroup(GROUP_KEY_DOWNLOADS)
      .setProgress(100, percent, task.fileSize <= 0L)
      .addAction(R.drawable.ic_pause, "Pause", pauseIntent)
      .addAction(R.drawable.ic_cancel, "Cancel", cancelIntent)
      .build()

    notifySafely(taskNotificationId(task.id), notification)
  }

  fun notifyTaskPaused(task: DownloadTaskEntity, reason: String? = null) {
    lastTaskNotifyTimes.remove(task.id)
    if (!canPostNotifications()) return

    val percent = if (task.fileSize > 0L) {
      ((task.downloadedBytes * 100L) / task.fileSize).toInt().coerceIn(0, 100)
    } else 0

    val resumeIntent = createServiceActionPendingIntent(ACTION_RESUME, task.id)
    val cancelIntent = createServiceActionPendingIntent(ACTION_CANCEL, task.id)

    val text = reason ?: "Paused at $percent% (${formatBytes(task.downloadedBytes)})"

    val notification = NotificationCompat.Builder(context, CHANNEL_ACTIVE_DOWNLOADS)
      .setSmallIcon(R.drawable.ic_pause)
      .setContentTitle(task.fileName)
      .setContentText(text)
      .setContentIntent(createOpenAppPendingIntent())
      .setOngoing(false)
      .setOnlyAlertOnce(true)
      .setGroup(GROUP_KEY_DOWNLOADS)
      .setProgress(100, percent, false)
      .addAction(R.drawable.ic_play, "Resume", resumeIntent)
      .addAction(R.drawable.ic_cancel, "Cancel", cancelIntent)
      .build()

    notifySafely(taskNotificationId(task.id), notification)
  }

  fun notifyTaskCompleted(task: DownloadTaskEntity, filePath: String, fileSize: Long) {
    lastTaskNotifyTimes.remove(task.id)
    if (!canPostNotifications()) return

    val openDownloadIntent = createOpenFilePendingIntent(task.id, filePath, task.mimeType)

    val notification = NotificationCompat.Builder(context, CHANNEL_DOWNLOAD_STATUS)
      .setSmallIcon(R.drawable.ic_check)
      .setContentTitle("Download complete")
      .setContentText("${task.fileName} (${formatBytes(fileSize)})")
      .setContentIntent(openDownloadIntent)
      .setAutoCancel(true)
      .setSilent(!completionSoundEnabled)
      .setGroup(GROUP_KEY_DOWNLOADS)
      .addAction(R.drawable.ic_download, "Open Download", openDownloadIntent)
      .build()

    notifySafely(taskNotificationId(task.id), notification)
  }

  fun notifyTaskFailed(task: DownloadTaskEntity, errorMessage: String) {
    lastTaskNotifyTimes.remove(task.id)
    if (!canPostNotifications()) return

    val retryIntent = createServiceActionPendingIntent(ACTION_RETRY, task.id)
    val cancelIntent = createServiceActionPendingIntent(ACTION_CANCEL, task.id)

    val notification = NotificationCompat.Builder(context, CHANNEL_DOWNLOAD_STATUS)
      .setSmallIcon(R.drawable.ic_error)
      .setContentTitle("Download failed: ${task.fileName}")
      .setContentText(errorMessage)
      .setStyle(NotificationCompat.BigTextStyle().bigText(errorMessage))
      .setContentIntent(createOpenAppPendingIntent())
      .setAutoCancel(true)
      .setGroup(GROUP_KEY_DOWNLOADS)
      .addAction(R.drawable.ic_play, "Retry", retryIntent)
      .addAction(R.drawable.ic_cancel, "Cancel", cancelIntent)
      .build()

    notifySafely(taskNotificationId(task.id), notification)
  }

  fun cancelTaskNotification(taskId: Long) {
    lastTaskNotifyTimes.remove(taskId)
    NotificationManagerCompat.from(context).cancel(taskNotificationId(taskId))
  }

  fun cancelSummaryNotification() {
    NotificationManagerCompat.from(context).cancel(SUMMARY_NOTIFICATION_ID)
  }

  fun createServiceActionPendingIntent(action: String, taskId: Long): PendingIntent {
    val intent = Intent(context, DownloadForegroundService::class.java).apply {
      this.action = action
      putExtra(EXTRA_TASK_ID, taskId)
    }
    val requestCode = (action.hashCode() * 31) + taskId.toInt()
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      PendingIntent.getForegroundService(context, requestCode, intent, flags)
    } else {
      PendingIntent.getService(context, requestCode, intent, flags)
    }
  }

  fun createOpenAppPendingIntent(): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return PendingIntent.getActivity(
      context,
      OPEN_APP_REQUEST_CODE,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
  }

  fun createOpenFilePendingIntent(taskId: Long, filePath: String, mimeType: String): PendingIntent {
    val openIntent = try {
      val uri = if (filePath.startsWith("content://")) {
        android.net.Uri.parse(filePath)
      } else {
        val file = File(filePath)
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      }
      val resolvedName = if (filePath.startsWith("content://")) "" else File(filePath).name
      val resolvedMime = com.example.files.DownloadFileResolver.inferAccurateMimeType(
        context = context,
        fileName = resolvedName,
        uri = uri,
        fallbackMime = mimeType
      )
      Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, resolvedMime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    } catch (_: Exception) {
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    }

    return PendingIntent.getActivity(
      context,
      OPEN_FILE_REQUEST_CODE_BASE + (taskId % 10_000L).toInt(),
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
  }

  private fun notifySafely(id: Int, notification: Notification) {
    try {
      NotificationManagerCompat.from(context).notify(id, notification)
    } catch (_: SecurityException) {
      // Permission revoked concurrently on API 33+
    }
  }

  companion object {
    const val CHANNEL_ACTIVE_DOWNLOADS = "jaas_active_downloads"
    const val CHANNEL_DOWNLOAD_STATUS = "jaas_download_status"
    const val GROUP_KEY_DOWNLOADS = "com.jaas.downloadpro.DOWNLOADS"

    const val SUMMARY_NOTIFICATION_ID = 1001
    const val BASE_TASK_NOTIFICATION_ID = 2000
    private const val OPEN_APP_REQUEST_CODE = 101
    private const val OPEN_FILE_REQUEST_CODE_BASE = 50000
    private const val NOTIFY_THROTTLE_MS = 750L

    const val ACTION_START_SERVICE = "com.jaas.downloadpro.action.START_SERVICE"
    const val ACTION_PAUSE = "com.jaas.downloadpro.action.PAUSE"
    const val ACTION_RESUME = "com.jaas.downloadpro.action.RESUME"
    const val ACTION_CANCEL = "com.jaas.downloadpro.action.CANCEL"
    const val ACTION_RETRY = "com.jaas.downloadpro.action.RETRY"
    const val ACTION_PAUSE_ALL = "com.jaas.downloadpro.action.PAUSE_ALL"
    const val EXTRA_TASK_ID = "extra_task_id"
  }
}
