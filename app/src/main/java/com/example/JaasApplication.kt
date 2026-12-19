package com.example

import android.app.Application
import com.example.data.database.AppDatabase
import com.example.data.repository.BrowserHistoryRepository
import com.example.data.repository.DownloadRepository
import com.example.data.repository.DownloadScheduleRepository
import com.example.engine.HttpDownloadEngine
import com.example.files.FileDiscoveryManager
import com.example.service.DownloadCoordinator
import com.example.service.DownloadForegroundService
import com.example.service.DownloadNotificationHelper
import com.example.service.DownloadRecoveryWorker
import com.example.service.NetworkConnectivityMonitor
import com.example.torrent.TorrentEngineManager
import java.io.File

class JaasApplication : Application() {

  val database: AppDatabase by lazy { AppDatabase.getDatabase(this) }
  val repository: DownloadRepository by lazy {
    DownloadRepository(database.downloadDao(), database.torrentDao())
  }
  val browserHistoryRepository: BrowserHistoryRepository by lazy {
    BrowserHistoryRepository(database.browserHistoryDao())
  }
  val scheduleRepository: DownloadScheduleRepository by lazy {
    DownloadScheduleRepository(database.downloadScheduleDao())
  }
  val notificationHelper: DownloadNotificationHelper by lazy { DownloadNotificationHelper(this) }
  val networkMonitor: NetworkConnectivityMonitor by lazy { NetworkConnectivityMonitor(this) }
  val downloadDirectoryFile: File
    get() = File(getExternalFilesDir(null) ?: filesDir, "Downloads")
  val torrentMetadataDir: File
    get() = File(filesDir, "torrent_metadata")
  val fileDiscoveryManager: FileDiscoveryManager by lazy {
    FileDiscoveryManager(
      context = this,
      jaasDownloadsDirProvider = { downloadDirectoryFile }
    )
  }

  val torrentEngine: TorrentEngineManager by lazy {
    TorrentEngineManager(
      context = this,
      repository = repository,
      metadataDir = torrentMetadataDir,
      defaultDownloadDirProvider = { downloadDirectoryFile },
      onRuntimeUpdate = { taskId, info ->
        coordinator.updateTorrentRuntimeInfo(taskId, info)
      },
      onCompletedNotification = { task, path, size ->
        notificationHelper.notifyTaskCompleted(task, path, size)
      },
      onPausedNotification = { task, reason ->
        notificationHelper.notifyTaskPaused(task, reason)
      },
      onFailedNotification = { task, error ->
        notificationHelper.notifyTaskFailed(task, error)
      },
      onActiveStateChanged = { _ ->
        coordinator.onTorrentEngineStateChanged()
      }
    )
  }

  val coordinator: DownloadCoordinator by lazy {
    DownloadCoordinator(
      context = this,
      repository = repository,
      downloadEngine = HttpDownloadEngine(),
      notificationHelper = notificationHelper,
      networkMonitor = networkMonitor,
      destinationDirProvider = {
        File(getExternalFilesDir(null) ?: filesDir, "Downloads")
      },
      serviceStarter = {
        DownloadForegroundService.startServiceSafely(this)
      },
      recoveryScheduler = { wifiOnly ->
        DownloadRecoveryWorker.scheduleRecovery(this, wifiOnly)
      },
      delayedStartScheduler = { delayMinutes, wifiOnly ->
        DownloadRecoveryWorker.scheduleDelayedStart(this, delayMinutes, wifiOnly)
      },
      metadataDirProvider = { torrentMetadataDir }
    ).also { coord ->
      coord.attachTorrentEngine(torrentEngine)
    }
  }

  override fun onCreate() {
    super.onCreate()
    notificationHelper.createNotificationChannels()
    // Ensure torrent engine attaches lazily once coordinator initializes
    coordinator.attachTorrentEngine(torrentEngine)
    coordinator.recoverInterruptedOnStartup(autoResume = false)
  }

  override fun onTerminate() {
    coordinator.shutdown()
    super.onTerminate()
  }
}
