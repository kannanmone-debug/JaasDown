package com.example.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.JaasApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var idleCheckJob: Job? = null
  private lateinit var coordinator: DownloadCoordinator
  private lateinit var notificationHelper: DownloadNotificationHelper

  override fun onCreate() {
    super.onCreate()
    val app = application as JaasApplication
    coordinator = app.coordinator
    notificationHelper = app.notificationHelper
    notificationHelper.createNotificationChannels()
    observeActiveCount()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    promoteToForeground()
    coordinator.setServiceRunning(true)

    val taskId = intent?.getLongExtra(DownloadNotificationHelper.EXTRA_TASK_ID, -1L) ?: -1L
    when (intent?.action) {
      DownloadNotificationHelper.ACTION_START_SERVICE -> {
        coordinator.scheduleQueuedDownloads()
      }
      DownloadNotificationHelper.ACTION_PAUSE -> {
        if (taskId > 0L) coordinator.pauseTask(taskId)
      }
      DownloadNotificationHelper.ACTION_RESUME -> {
        if (taskId > 0L) coordinator.resumeTask(taskId)
      }
      DownloadNotificationHelper.ACTION_CANCEL -> {
        if (taskId > 0L) coordinator.cancelTask(taskId)
      }
      DownloadNotificationHelper.ACTION_RETRY -> {
        if (taskId > 0L) coordinator.retryTask(taskId)
      }
      DownloadNotificationHelper.ACTION_PAUSE_ALL -> {
        coordinator.pauseAll()
      }
      null -> {
        // System restarted sticky service after process termination
        coordinator.recoverInterruptedOnStartup(autoResume = true)
      }
    }

    scheduleIdleStopCheck()
    return START_STICKY
  }

  private fun promoteToForeground() {
    val activeCount = coordinator.activeJobCount.value.coerceAtLeast(1)
    val notification = notificationHelper.buildForegroundSummaryNotification(
      activeCount = activeCount,
      totalSpeedBps = 0L,
      overallProgressPercent = 0
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ServiceCompat.startForeground(
        this,
        DownloadNotificationHelper.SUMMARY_NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
      )
    } else {
      startForeground(DownloadNotificationHelper.SUMMARY_NOTIFICATION_ID, notification)
    }
  }

  private fun observeActiveCount() {
    serviceScope.launch {
      coordinator.activeJobCount.collect { count ->
        if (count == 0) {
          scheduleIdleStopCheck()
        } else {
          idleCheckJob?.cancel()
        }
      }
    }
  }

  private fun scheduleIdleStopCheck() {
    idleCheckJob?.cancel()
    idleCheckJob = serviceScope.launch {
      delay(1500L)
      if (!coordinator.hasActiveDownloads()) {
        stopForegroundAndSelf()
      }
    }
  }

  private fun stopForegroundAndSelf() {
    coordinator.setServiceRunning(false)
    notificationHelper.cancelSummaryNotification()
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onTimeout(startId: Int, fgsType: Int) {
    Log.w(TAG, "Android 15+ ForegroundService timeout reached (type=$fgsType); pausing safely")
    coordinator.handleServiceTimeout()
    coordinator.setServiceRunning(false)
    notificationHelper.cancelSummaryNotification()
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    stopSelf(startId)
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onDestroy() {
    coordinator.setServiceRunning(false)
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val TAG = "DownloadFgService"

    fun startServiceSafely(context: Context): Boolean {
      val intent = Intent(context, DownloadForegroundService::class.java).apply {
        action = DownloadNotificationHelper.ACTION_START_SERVICE
      }
      return try {
        ContextCompat.startForegroundService(context, intent)
        true
      } catch (e: Exception) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
          Log.w(TAG, "ForegroundServiceStartNotAllowedException: ${e.message}")
        } else {
          Log.w(TAG, "Failed to start foreground service: ${e.message}")
        }
        false
      }
    }
  }
}
