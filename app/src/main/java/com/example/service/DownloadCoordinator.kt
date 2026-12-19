package com.example.service

import android.content.Context
import android.util.Log
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.entity.TorrentFileEntity
import com.example.data.model.DownloadStatus
import com.example.data.repository.DownloadRepository
import com.example.engine.DownloadEngine
import com.example.engine.DownloadResult
import com.example.engine.FileMerger
import com.example.engine.HttpDownloadEngine
import com.example.engine.SegmentManager
import com.example.engine.TransientRequestHeaders
import com.example.files.FileResult
import com.example.files.SafStorageHelper
import com.example.torrent.TorrentEngineManager
import com.example.torrent.TorrentSecurityUtils
import com.example.ui.main.DownloadRuntimeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

class DownloadCoordinator(
  private val context: Context? = null,
  private val repository: DownloadRepository,
  private val downloadEngine: DownloadEngine,
  private val notificationHelper: DownloadNotificationHelper,
  private val networkMonitor: NetworkConnectivityMonitor,
  private val destinationDirProvider: () -> File,
  private val serviceStarter: () -> Boolean,
  private val recoveryScheduler: (wifiOnly: Boolean) -> Unit,
  private val delayedStartScheduler: (delayMinutes: Int, wifiOnly: Boolean) -> Unit = { _, _ -> },
  torrentEngine: TorrentEngineManager? = null,
  private val metadataDirProvider: () -> File = { File(destinationDirProvider().parentFile ?: destinationDirProvider(), "torrent_meta") }
) {
  private val coordinatorJob = SupervisorJob()
  private val scope = CoroutineScope(coordinatorJob + Dispatchers.IO)
  private val activeJobs = ConcurrentHashMap<Long, Job>()
  private val transientHeadersMap = ConcurrentHashMap<Long, TransientRequestHeaders>()
  private val autoRetryAttempts = ConcurrentHashMap<Long, Int>()
  private val waitingForNetworkTaskIds: MutableSet<Long> = Collections.synchronizedSet(mutableSetOf())
  private val scheduleMutex = Mutex()

  @Volatile
  private var attachedTorrentEngine: TorrentEngineManager? = torrentEngine

  private val _runtimeInfo = MutableStateFlow<Map<Long, DownloadRuntimeInfo>>(emptyMap())
  val runtimeInfo: StateFlow<Map<Long, DownloadRuntimeInfo>> = _runtimeInfo.asStateFlow()

  private val _isServiceRunning = MutableStateFlow(false)
  val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

  private val _activeJobCount = MutableStateFlow(0)
  val activeJobCount: StateFlow<Int> = _activeJobCount.asStateFlow()

  init {
    networkMonitor.register()
    observeNetworkChanges()
    scope.launch {
      applySettingsToRuntime(repository.getSettings())
    }
  }

  fun attachTorrentEngine(engine: TorrentEngineManager) {
    attachedTorrentEngine = engine
  }

  fun updateTorrentRuntimeInfo(taskId: Long, info: DownloadRuntimeInfo?) {
    _runtimeInfo.update { current ->
      if (info == null) current - taskId else current + (taskId to info)
    }
  }

  fun onTorrentEngineStateChanged() {
    refreshActiveJobCount()
  }

  private fun refreshActiveJobCount() {
    val httpCount = activeJobs.size
    val torrentCount = attachedTorrentEngine?.activeTorrentCount() ?: 0
    _activeJobCount.value = httpCount + torrentCount
  }

  private suspend fun applySettingsToRuntime(settings: DownloadSettingsEntity) {
    (downloadEngine as? HttpDownloadEngine)?.bandwidthLimiter?.updateLimits(
      globalBps = settings.speedLimit,
      perDownloadBps = settings.perDownloadSpeedLimit
    )
    attachedTorrentEngine?.applyGlobalSettings(settings)
    notificationHelper.notificationsEnabled = settings.notificationsEnabled
    notificationHelper.completionSoundEnabled = settings.completionSoundEnabled
  }

  private fun observeNetworkChanges() {
    scope.launch {
      networkMonitor.networkState.drop(1).collect { netState ->
        val settings = repository.getSettings()
        val allowed = netState.canDownload(
          wifiOnly = settings.wifiOnly,
          mobileDataAllowed = settings.mobileDataAllowed,
          pauseOnMetered = settings.pauseOnMeteredNetwork
        )
        if (!allowed) {
          handleNetworkUnavailable(settings.wifiOnly, netState, settings.mobileDataAllowed, settings.pauseOnMeteredNetwork)
        } else {
          handleNetworkRecovered(
            settings.autoRetry && settings.autoResumeOnNetworkRecovery,
            settings.wifiOnly
          )
        }
      }
    }
  }

  internal suspend fun handleNetworkUnavailable(
    wifiOnly: Boolean,
    netState: NetworkState,
    mobileDataAllowed: Boolean = true,
    pauseOnMetered: Boolean = false
  ) {
    val activeIds = activeJobs.keys().toList()
    val hasActiveTorrents = attachedTorrentEngine?.hasActiveTorrents() == true
    if (activeIds.isEmpty() && !hasActiveTorrents) return

    val reason = when {
      wifiOnly && netState.isInternetAvailable && !netState.isWifiConnected -> "Waiting for Wi-Fi connection"
      !mobileDataAllowed && netState.isInternetAvailable && !netState.isWifiConnected -> "Mobile data downloads disabled"
      pauseOnMetered && netState.isInternetAvailable && netState.isMetered -> "Paused on metered network"
      else -> "Waiting for internet connection"
    }

    for (taskId in activeIds) {
      waitingForNetworkTaskIds.add(taskId)
      activeJobs[taskId]?.cancel()
      activeJobs.remove(taskId)
      val task = repository.getDownloadById(taskId)
      if (task != null) {
        repository.updateDownload(
          task.copy(
            status = DownloadStatus.PAUSED,
            isPaused = true,
            errorMessage = reason
          )
        )
        notificationHelper.notifyTaskPaused(task, reason)
      }
      _runtimeInfo.update { current ->
        current + (taskId to DownloadRuntimeInfo(speedBps = 0L, activeConnections = 0, statusMessage = reason))
      }
    }
    attachedTorrentEngine?.pauseAllForNetworkConstraint(reason)
    refreshActiveJobCount()
    recoveryScheduler(wifiOnly)
  }

  internal suspend fun handleNetworkRecovered(autoRetry: Boolean, wifiOnly: Boolean) {
    if (!autoRetry) return
    attachedTorrentEngine?.resumeNetworkPaused()
    if (waitingForNetworkTaskIds.isNotEmpty()) {
      val toResume = waitingForNetworkTaskIds.toList()
      waitingForNetworkTaskIds.clear()

      for (taskId in toResume) {
        val task = repository.getDownloadById(taskId)
        if (task != null && task.status == DownloadStatus.PAUSED && !task.isTorrent) {
          repository.updateDownload(
            task.copy(
              status = DownloadStatus.QUEUED,
              isPaused = false,
              errorMessage = null
            )
          )
        }
      }
      ensureServiceOrSchedule(prioritizeTaskId = toResume.firstOrNull())
    }
    refreshActiveJobCount()
  }

  fun setServiceRunning(running: Boolean) {
    _isServiceRunning.value = running
  }

  fun enqueueDownload(url: String, fileName: String) {
    enqueueDownload(url = url, fileName = fileName, mimeType = "", transientHeaders = null)
  }

  fun enqueueDownload(
    url: String,
    fileName: String,
    mimeType: String,
    transientHeaders: TransientRequestHeaders?
  ) {
    enqueueDownloadWithOptions(
      url = url,
      fileName = fileName,
      mimeType = mimeType,
      transientHeaders = transientHeaders
    )
  }

  fun enqueueDownloadWithOptions(
    url: String,
    fileName: String,
    mimeType: String = "",
    transientHeaders: TransientRequestHeaders? = null,
    connectionCountOverride: Int? = null,
    startPausedOverride: Boolean? = null
  ) {
    val cleanUrl = url.trim()
    if (TorrentSecurityUtils.isMagnetUri(cleanUrl)) {
      enqueueMagnet(cleanUrl)
      return
    }
    scope.launch {
      val settings = repository.getSettings()
      applySettingsToRuntime(settings)
      val startPaused = startPausedOverride ?: (
        !settings.autoQueueDownloads ||
          (settings.schedulerEnabled && settings.scheduledStartDelayMinutes > 0)
        )
      val connCount = connectionCountOverride?.let { DownloadRepository.sanitizeConnectionCount(it) }
        ?: settings.defaultConnectionCount
      val id = repository.addDownload(
        url = cleanUrl,
        fileName = fileName.trim(),
        mimeType = mimeType.trim(),
        connectionCount = connCount,
        priority = settings.defaultPriority,
        initialPaused = startPaused
      )
      if (transientHeaders != null) {
        transientHeadersMap[id] = transientHeaders
      }
      if (startPausedOverride != true && settings.schedulerEnabled && settings.scheduledStartDelayMinutes > 0) {
        val task = repository.getDownloadById(id)
        if (task != null) {
          val msg = "Scheduled to start in ~${settings.scheduledStartDelayMinutes} min"
          repository.updateDownload(task.copy(status = DownloadStatus.PAUSED, isPaused = true, errorMessage = msg))
          notificationHelper.notifyTaskPaused(task, msg)
        }
        delayedStartScheduler(settings.scheduledStartDelayMinutes, settings.wifiOnly)
        return@launch
      }
      if (startPaused) {
        return@launch
      }
      val task = repository.getDownloadById(id)
      if (task != null && task.status == DownloadStatus.PAUSED) {
        repository.updateDownload(task.copy(status = DownloadStatus.QUEUED, isPaused = false, errorMessage = null))
      }
      ensureServiceOrSchedule(prioritizeTaskId = id)
    }
  }

  fun enqueueTorrentFromBytes(
    bytes: ByteArray,
    selectedFileIndices: Set<Int>? = null,
    destinationDir: File = destinationDirProvider(),
    customName: String = "",
    forceDuplicate: Boolean = false
  ) {
    scope.launch {
      val parsed = TorrentSecurityUtils.parseTorrentBytes(bytes)
      if (parsed == null) {
        Log.w(TAG, "Rejected invalid or oversized .torrent payload")
        return@launch
      }
      if (!forceDuplicate) {
        val existing = repository.getActiveDownloadByInfoHash(parsed.infoHash)
        if (existing != null) {
          Log.i(TAG, "Duplicate torrent infoHash=${parsed.infoHash}, reusing task ${existing.id}")
          return@launch
        }
      }

      val settings = repository.getSettings()
      applySettingsToRuntime(settings)
      val metaDir = metadataDirProvider()
      if (!metaDir.exists()) metaDir.mkdirs()
      val torrentSourceFile = File(metaDir, "${parsed.infoHash}.torrent")
      torrentSourceFile.writeBytes(bytes)

      val nameToUse = customName.trim().ifBlank { parsed.name }
      val shouldPauseInitially = !settings.autoQueueDownloads
      val selectedTotal = if (selectedFileIndices != null) {
        parsed.files.filter { it.fileIndex in selectedFileIndices }.sumOf { it.sizeBytes }
      } else {
        parsed.totalSize
      }

      val taskId = repository.addTorrentDownload(
        urlOrMagnet = "torrent://${parsed.infoHash}",
        fileName = nameToUse,
        infoHash = parsed.infoHash,
        taskType = DownloadTaskEntity.TYPE_TORRENT_FILE,
        fileSize = selectedTotal.coerceAtLeast(0L),
        downloadDirectory = destinationDir.absolutePath,
        torrentSourcePath = torrentSourceFile.absolutePath,
        fastResumePath = File(metaDir, "task_${parsed.infoHash}.resume").absolutePath,
        autoSeedEnabled = settings.torrentAutoSeed,
        stopRatio = settings.torrentDefaultStopRatio,
        stopSeedingMinutes = settings.torrentDefaultStopMinutes,
        uploadLimitBps = settings.torrentUploadLimitBps,
        priority = settings.defaultPriority,
        initialPaused = shouldPauseInitially
      )

      val fileEntities = parsed.files.map { f ->
        val prio = if (selectedFileIndices == null || f.fileIndex in selectedFileIndices) 4 else 0
        TorrentFileEntity(
          taskId = taskId,
          fileIndex = f.fileIndex,
          relativePath = TorrentSecurityUtils.sanitizeRelativeTorrentPath(f.relativePath),
          sizeBytes = f.sizeBytes,
          priority = prio
        )
      }
      repository.replaceTorrentFiles(taskId, fileEntities)

      if (!shouldPauseInitially) {
        ensureServiceOrSchedule(prioritizeTaskId = taskId)
      }
    }
  }

  fun enqueueMagnet(
    magnetUri: String,
    destinationDir: File = destinationDirProvider(),
    customName: String = "",
    forceDuplicate: Boolean = false
  ) {
    val parsed = TorrentSecurityUtils.parseMagnetUri(magnetUri) ?: return
    scope.launch {
      if (!forceDuplicate) {
        val existing = repository.getActiveDownloadByInfoHash(parsed.infoHash)
          ?: repository.getActiveDownloadByUrl(parsed.uri)
        if (existing != null) {
          Log.i(TAG, "Duplicate magnet infoHash=${parsed.infoHash}, reusing task ${existing.id}")
          return@launch
        }
      }

      val settings = repository.getSettings()
      applySettingsToRuntime(settings)
      val metaDir = metadataDirProvider()
      if (!metaDir.exists()) metaDir.mkdirs()

      val nameToUse = customName.trim().ifBlank { parsed.displayName }
      val shouldPauseInitially = !settings.autoQueueDownloads
      val taskId = repository.addTorrentDownload(
        urlOrMagnet = parsed.uri,
        fileName = nameToUse,
        infoHash = parsed.infoHash,
        taskType = DownloadTaskEntity.TYPE_MAGNET,
        fileSize = 0L,
        downloadDirectory = destinationDir.absolutePath,
        torrentSourcePath = File(metaDir, "${parsed.infoHash}.torrent").absolutePath,
        fastResumePath = File(metaDir, "task_${parsed.infoHash}.resume").absolutePath,
        autoSeedEnabled = settings.torrentAutoSeed,
        stopRatio = settings.torrentDefaultStopRatio,
        stopSeedingMinutes = settings.torrentDefaultStopMinutes,
        uploadLimitBps = settings.torrentUploadLimitBps,
        priority = settings.defaultPriority,
        initialPaused = shouldPauseInitially
      )
      if (!shouldPauseInitially) {
        ensureServiceOrSchedule(prioritizeTaskId = taskId)
      }
    }
  }

  fun startSeeding(taskId: Long) {
    scope.launch {
      val task = repository.getDownloadById(taskId) ?: return@launch
      if (!task.isTorrent) return@launch
      ensureServiceOrSchedule(prioritizeTaskId = null)
      attachedTorrentEngine?.startSeeding(taskId)
      refreshActiveJobCount()
    }
  }

  fun stopSeeding(taskId: Long) {
    scope.launch {
      attachedTorrentEngine?.stopSeeding(taskId)
      refreshActiveJobCount()
    }
  }

  fun updateTorrentFilePriority(taskId: Long, fileIndex: Int, priority: Int) {
    scope.launch {
      attachedTorrentEngine?.updateFilePriority(taskId, fileIndex, priority)
        ?: repository.updateTorrentFilePriority(taskId, fileIndex, priority)
    }
  }

  fun setTorrentDownloadLimit(taskId: Long, limitBps: Int) {
    scope.launch {
      attachedTorrentEngine?.setTorrentDownloadLimit(taskId, limitBps)
    }
  }

  fun setTorrentUploadLimit(taskId: Long, limitBps: Int) {
    scope.launch {
      attachedTorrentEngine?.setTorrentUploadLimit(taskId, limitBps)
    }
  }

  fun setSequentialDownload(taskId: Long, enabled: Boolean) {
    scope.launch {
      attachedTorrentEngine?.setSequentialDownload(taskId, enabled)
    }
  }

  fun forceReannounce(taskId: Long) {
    scope.launch {
      attachedTorrentEngine?.forceReannounce(taskId)
    }
  }

  fun updateSeedingPolicies(taskId: Long, stopRatio: Float, stopMinutes: Long, uploadLimitBps: Int) {
    scope.launch {
      attachedTorrentEngine?.updateSeedingPolicies(taskId, stopRatio, stopMinutes, uploadLimitBps)
        ?: repository.getDownloadById(taskId)?.let { t ->
          repository.updateDownload(
            t.copy(
              stopRatio = stopRatio.coerceIn(0f, 100f),
              stopSeedingMinutes = stopMinutes.coerceIn(0L, 43_200L),
              uploadLimitBps = uploadLimitBps.coerceAtLeast(0)
            )
          )
        }
    }
  }

  fun verifyTorrentPieces(taskId: Long) {
    scope.launch {
      attachedTorrentEngine?.verifyPieces(taskId)
    }
  }

  fun pauseTask(taskId: Long) {
    scope.launch {
      if (taskId <= 0L) return@launch
      waitingForNetworkTaskIds.remove(taskId)
      val task = repository.getDownloadById(taskId)
      if (task == null || task.status == DownloadStatus.CANCELLED) {
        notificationHelper.cancelTaskNotification(taskId)
        return@launch
      }
      if (task.isTorrent) {
        if (attachedTorrentEngine != null) {
          attachedTorrentEngine?.pauseTorrent(taskId)
        } else {
          val nextStatus = if (task.status == DownloadStatus.COMPLETED) DownloadStatus.COMPLETED else DownloadStatus.PAUSED
          repository.updateDownload(task.copy(status = nextStatus, isPaused = true, isSeeding = false))
        }
        refreshActiveJobCount()
        scheduleQueuedDownloads()
        return@launch
      }
      if (task.status == DownloadStatus.COMPLETED) {
        notificationHelper.cancelTaskNotification(taskId)
        return@launch
      }
      activeJobs[taskId]?.cancel()
      activeJobs.remove(taskId)
      refreshActiveJobCount()
      repository.pauseTask(taskId)
      val updated = repository.getDownloadById(taskId) ?: task
      notificationHelper.notifyTaskPaused(updated)
      _runtimeInfo.update { current ->
        current + (taskId to DownloadRuntimeInfo(speedBps = 0L, activeConnections = 0))
      }
      scheduleQueuedDownloads()
    }
  }

  fun resumeTask(taskId: Long) {
    scope.launch {
      if (taskId <= 0L) return@launch
      if (activeJobs.containsKey(taskId)) return@launch
      val task = repository.getDownloadById(taskId)
      if (task == null || task.status == DownloadStatus.CANCELLED) {
        notificationHelper.cancelTaskNotification(taskId)
        return@launch
      }
      waitingForNetworkTaskIds.remove(taskId)
      if (task.isTorrent) {
        if (task.status == DownloadStatus.COMPLETED) {
          startSeeding(taskId)
        } else {
          repository.updateDownload(task.copy(status = DownloadStatus.QUEUED, isPaused = false, errorMessage = null))
          ensureServiceOrSchedule(prioritizeTaskId = taskId)
        }
        return@launch
      }
      if (task.status == DownloadStatus.COMPLETED) {
        notificationHelper.cancelTaskNotification(taskId)
        return@launch
      }
      repository.updateDownload(task.copy(status = DownloadStatus.QUEUED, isPaused = false, errorMessage = null))
      ensureServiceOrSchedule(prioritizeTaskId = taskId)
    }
  }

  fun retryTask(taskId: Long) {
    scope.launch {
      if (taskId <= 0L) return@launch
      if (activeJobs.containsKey(taskId)) return@launch
      val task = repository.getDownloadById(taskId) ?: return@launch
      waitingForNetworkTaskIds.remove(taskId)
      repository.updateDownload(task.copy(status = DownloadStatus.RETRYING, isPaused = false, errorMessage = null))
      ensureServiceOrSchedule(prioritizeTaskId = taskId)
    }
  }

  fun cancelTask(taskId: Long) {
    scope.launch {
      if (taskId <= 0L) return@launch
      waitingForNetworkTaskIds.remove(taskId)
      transientHeadersMap.remove(taskId)
      autoRetryAttempts.remove(taskId)
      (downloadEngine as? HttpDownloadEngine)?.bandwidthLimiter?.clearTask(taskId)
      activeJobs[taskId]?.cancel()
      activeJobs.remove(taskId)
      attachedTorrentEngine?.removeTorrent(taskId, deleteFiles = false)
      refreshActiveJobCount()
      cleanupTaskTempFiles(taskId)
      repository.cancelTask(taskId)
      notificationHelper.cancelTaskNotification(taskId)
      _runtimeInfo.update { it - taskId }
      scheduleQueuedDownloads()
    }
  }

  fun deleteTask(taskId: Long, deleteTorrentFiles: Boolean = false) {
    scope.launch {
      waitingForNetworkTaskIds.remove(taskId)
      transientHeadersMap.remove(taskId)
      autoRetryAttempts.remove(taskId)
      (downloadEngine as? HttpDownloadEngine)?.bandwidthLimiter?.clearTask(taskId)
      activeJobs[taskId]?.cancel()
      activeJobs.remove(taskId)
      attachedTorrentEngine?.removeTorrent(taskId, deleteFiles = deleteTorrentFiles)
      refreshActiveJobCount()
      cleanupTaskTempFiles(taskId)
      repository.deleteTask(taskId)
      notificationHelper.cancelTaskNotification(taskId)
      _runtimeInfo.update { it - taskId }
      scheduleQueuedDownloads()
    }
  }

  fun removeCompletedTaskFromList(taskId: Long) {
    scope.launch {
      waitingForNetworkTaskIds.remove(taskId)
      transientHeadersMap.remove(taskId)
      autoRetryAttempts.remove(taskId)
      attachedTorrentEngine?.removeTorrent(taskId, deleteFiles = false)
      refreshActiveJobCount()
      repository.deleteTask(taskId)
      notificationHelper.cancelTaskNotification(taskId)
      _runtimeInfo.update { it - taskId }
    }
  }

  fun pauseAll() {
    scope.launch {
      val ids = activeJobs.keys().toList()
      for (id in ids) {
        waitingForNetworkTaskIds.remove(id)
        activeJobs[id]?.cancel()
        activeJobs.remove(id)
        repository.pauseTask(id)
        repository.getDownloadById(id)?.let { notificationHelper.notifyTaskPaused(it) }
      }
      attachedTorrentEngine?.pauseAllForNetworkConstraint("Paused all downloads")
      refreshActiveJobCount()
      _runtimeInfo.update { map ->
        map.mapValues { (_, info) -> info.copy(speedBps = 0L, uploadSpeedBps = 0L, activeConnections = 0) }
      }
    }
  }

  fun handleServiceTimeout() {
    scope.launch {
      val settings = repository.getSettings()
      val ids = activeJobs.keys().toList()
      for (id in ids) {
        waitingForNetworkTaskIds.add(id)
        activeJobs[id]?.cancel()
        activeJobs.remove(id)
        val task = repository.getDownloadById(id)
        if (task != null) {
          val reason = "Paused due to system background time limit"
          repository.updateDownload(task.copy(status = DownloadStatus.PAUSED, isPaused = true, errorMessage = reason))
          notificationHelper.notifyTaskPaused(task, reason)
        }
      }
      val pausedTorrents = attachedTorrentEngine?.pauseAllForNetworkConstraint(
        "Paused due to system background time limit"
      ) ?: 0
      refreshActiveJobCount()
      if (ids.isNotEmpty() || pausedTorrents > 0) {
        recoveryScheduler(settings.wifiOnly)
      }
    }
  }

  fun onSettingsUpdated() {
    scope.launch {
      val settings = repository.getSettings()
      applySettingsToRuntime(settings)
      val netState = networkMonitor.networkState.value
      val canRun = netState.canDownload(
        wifiOnly = settings.wifiOnly,
        mobileDataAllowed = settings.mobileDataAllowed,
        pauseOnMetered = settings.pauseOnMeteredNetwork
      )
      if (!canRun && (activeJobs.isNotEmpty() || attachedTorrentEngine?.hasActiveTorrents() == true)) {
        handleNetworkUnavailable(settings.wifiOnly, netState, settings.mobileDataAllowed, settings.pauseOnMeteredNetwork)
      } else {
        scheduleQueuedDownloads()
      }
    }
  }

  fun recoverInterruptedOnStartup(autoResume: Boolean = false) {
    scope.launch {
      recoverInterruptedInternal(autoResume)
    }
  }

  suspend fun recoverInterruptedInternal(autoResume: Boolean) {
    val interrupted = repository.getInterruptedDownloads()
    val settings = repository.getSettings()
    val netState = networkMonitor.networkState.value
    val canRunNow = netState.canDownload(
      wifiOnly = settings.wifiOnly,
      mobileDataAllowed = settings.mobileDataAllowed,
      pauseOnMetered = settings.pauseOnMeteredNetwork
    )

    val recoverableIds = mutableListOf<Long>()
    for (task in interrupted) {
      if (activeJobs.containsKey(task.id)) continue
      if (task.isTorrent) {
        val wasSeeding = task.status == DownloadStatus.COMPLETED && task.isSeeding
        if (autoResume && settings.autoRetry && canRunNow) {
          if (wasSeeding) {
            attachedTorrentEngine?.startSeeding(task.id)
          } else {
            repository.updateDownload(task.copy(status = DownloadStatus.QUEUED, isPaused = false))
            recoverableIds.add(task.id)
          }
        } else {
          repository.updateDownload(
            task.copy(
              status = if (wasSeeding) DownloadStatus.COMPLETED else DownloadStatus.PAUSED,
              isPaused = !wasSeeding,
              isSeeding = false
            )
          )
          attachedTorrentEngine?.startOrResumeTorrent(task, startPaused = true)
          if (!canRunNow && settings.autoRetry) {
            waitingForNetworkTaskIds.add(task.id)
          }
        }
        continue
      }

      val segments = repository.getSegmentsForTask(task.id)
      val savedBytes = if (segments.isNotEmpty()) {
        val reconciled = SegmentManager.reconcileSegmentsWithDisk(segments)
        repository.replaceSegmentsForTask(task.id, reconciled)
        reconciled.sumOf { it.downloadedBytes }
      } else {
        task.downloadedBytes
      }

      if (autoResume && settings.autoRetry && canRunNow) {
        repository.updateDownload(
          task.copy(
            status = DownloadStatus.QUEUED,
            isPaused = false,
            downloadedBytes = savedBytes
          )
        )
        recoverableIds.add(task.id)
      } else {
        repository.updateDownload(
          task.copy(
            status = DownloadStatus.PAUSED,
            isPaused = true,
            downloadedBytes = savedBytes
          )
        )
        if (!canRunNow && settings.autoRetry) {
          waitingForNetworkTaskIds.add(task.id)
        }
      }
    }

    if (recoverableIds.isNotEmpty()) {
      ensureServiceOrSchedule(prioritizeTaskId = recoverableIds.firstOrNull())
    } else if (!canRunNow && waitingForNetworkTaskIds.isNotEmpty()) {
      recoveryScheduler(settings.wifiOnly)
    }
  }

  private fun ensureServiceOrSchedule(prioritizeTaskId: Long? = null) {
    val started = try {
      serviceStarter()
    } catch (e: Exception) {
      Log.w(TAG, "Unable to start foreground service directly: ${e.message}")
      false
    }
    if (!started) {
      scope.launch {
        val settings = repository.getSettings()
        recoveryScheduler(settings.wifiOnly)
      }
    }
    scheduleQueuedDownloads(prioritizeTaskId)
  }

  fun scheduleQueuedDownloads(prioritizeTaskId: Long? = null) {
    scope.launch {
      scheduleMutex.withLock {
        val settings = repository.getSettings()
        applySettingsToRuntime(settings)
        val netState = networkMonitor.networkState.value
        if (!netState.canDownload(settings.wifiOnly, settings.mobileDataAllowed, settings.pauseOnMeteredNetwork)) {
          val reason = when {
            settings.wifiOnly && !netState.isWifiConnected -> "Waiting for Wi-Fi connection"
            !settings.mobileDataAllowed && !netState.isWifiConnected -> "Mobile data downloads disabled"
            settings.pauseOnMeteredNetwork && netState.isMetered -> "Paused on metered network"
            else -> "Waiting for internet connection"
          }
          if (prioritizeTaskId != null) {
            val task = repository.getDownloadById(prioritizeTaskId)
            if (task != null && task.status != DownloadStatus.COMPLETED && task.status != DownloadStatus.CANCELLED) {
              waitingForNetworkTaskIds.add(prioritizeTaskId)
              repository.updateDownload(task.copy(status = DownloadStatus.PAUSED, isPaused = true, errorMessage = reason))
              notificationHelper.notifyTaskPaused(task, reason)
            }
          }
          recoveryScheduler(settings.wifiOnly)
          return@withLock
        }

        val maxSlots = settings.maxSimultaneousDownloads.coerceIn(1, 10)
        val currentTotalActive = activeJobs.size + (attachedTorrentEngine?.activeTorrentCount() ?: 0)
        if (currentTotalActive >= maxSlots) return@withLock

        if (prioritizeTaskId != null && !activeJobs.containsKey(prioritizeTaskId)) {
          val target = repository.getDownloadById(prioritizeTaskId)
          if (target != null && (target.status == DownloadStatus.QUEUED || target.status == DownloadStatus.RETRYING)) {
            launchTaskExecution(target)
          }
        }

        val candidates = repository.getPendingTasksOrdered()
          .filter { !activeJobs.containsKey(it.id) }
        for (task in candidates) {
          val totalActive = activeJobs.size + (attachedTorrentEngine?.activeTorrentCount() ?: 0)
          if (totalActive >= maxSlots) break
          launchTaskExecution(task)
        }
      }
    }
  }

  private fun launchTaskExecution(initialTask: DownloadTaskEntity) {
    if (initialTask.isTorrent) {
      scope.launch {
        attachedTorrentEngine?.startOrResumeTorrent(initialTask, startPaused = false)
        refreshActiveJobCount()
      }
      return
    }

    val taskId = initialTask.id
    if (activeJobs.containsKey(taskId)) return

    val job = scope.launch {
      try {
        val task = repository.getDownloadById(taskId) ?: return@launch
        repository.updateDownload(
          task.copy(
            status = DownloadStatus.DOWNLOADING,
            isPaused = false,
            errorMessage = null
          )
        )

        val destinationDir = destinationDirProvider()
        val headers = transientHeadersMap[taskId]
        val result = downloadEngine.downloadWithSegments(task, destinationDir, repository, headers) { progress ->
          _runtimeInfo.update { current ->
            current + (
              taskId to DownloadRuntimeInfo(
                speedBps = progress.speedBps,
                etaSeconds = progress.etaSeconds,
                activeConnections = progress.activeConnections,
                statusMessage = progress.statusMessage
              )
            )
          }

          val currentTaskSnapshot = task.copy(
            fileSize = if (progress.totalBytes > 0L) progress.totalBytes else task.fileSize,
            downloadedBytes = progress.downloadedBytes
          )
          notificationHelper.notifyTaskProgress(currentTaskSnapshot, progress.speedBps, progress.etaSeconds)
          updateSummaryNotification(force = false)
        }

        when (result) {
          is DownloadResult.Success -> {
            transientHeadersMap.remove(taskId)
            autoRetryAttempts.remove(taskId)
            (downloadEngine as? HttpDownloadEngine)?.bandwidthLimiter?.clearTask(taskId)

            val settings = repository.getSettings()
            val ctx = context
            val stagedFile = File(result.filePath)
            var finalPath = result.filePath
            var finalName = result.history.fileName
            var finalSize = result.fileSize
            var finalDir = stagedFile.parent.orEmpty()

            if (ctx != null && settings.storageUri.isNotBlank() && SafStorageHelper.hasPersistedPermission(ctx, settings.storageUri)) {
              val pub = SafStorageHelper.publishFile(ctx, stagedFile, settings.storageUri, result.history.fileName, settings.fileNameConflictPolicy)
              if (pub is FileResult.Success &&
                com.example.files.DownloadFileResolver.verifyTargetExists(ctx, pub.uriString, expectedSize = result.fileSize)
              ) {
                stagedFile.delete()
                finalPath = pub.uriString
                finalName = pub.fileName
                finalSize = pub.sizeBytes.takeIf { it > 0L } ?: result.fileSize
                finalDir = settings.storageUri
              }
            }

            val isVerified = com.example.files.DownloadFileResolver.verifyTargetExists(ctx, finalPath, expectedSize = finalSize)
            if (!isVerified) {
              val failedTask = (repository.getDownloadById(taskId) ?: task).copy(
                status = DownloadStatus.FAILED,
                errorMessage = "Final file verification failed: file missing or unreadable"
              )
              repository.updateDownload(failedTask)
              notificationHelper.notifyTaskFailed(failedTask, failedTask.errorMessage ?: "Verification failed")
              _runtimeInfo.update { it - taskId }
            } else {
              val updatedHistory = result.history.copy(
                fileName = finalName,
                fileSize = finalSize,
                filePath = finalPath
              )
              repository.completeDownload(taskId, updatedHistory, downloadDirectory = finalDir)
              _runtimeInfo.update { it - taskId }
              val completedTask = repository.getDownloadById(taskId) ?: task.copy(fileName = finalName, finalUri = finalPath)
              val currentSettings = repository.getSettings()
              if (currentSettings.completionAction != "NONE") {
                notificationHelper.notifyTaskCompleted(completedTask, finalPath, finalSize)
              }
            }
          }
          is DownloadResult.Paused -> {
            val latest = repository.getDownloadById(taskId)
            if (latest != null && latest.status != DownloadStatus.CANCELLED) {
              val statusMessage = latest.errorMessage ?: if (!latest.supportsResume) {
                "Resume unavailable: server does not support byte ranges"
              } else null
              val pausedTask = latest.copy(
                status = DownloadStatus.PAUSED,
                isPaused = true,
                downloadedBytes = result.downloadedBytes,
                errorMessage = statusMessage
              )
              repository.updateDownload(pausedTask)
              notificationHelper.notifyTaskPaused(pausedTask, statusMessage)
            }
            _runtimeInfo.update { current ->
              current + (taskId to DownloadRuntimeInfo(speedBps = 0L, activeConnections = 0))
            }
          }
          is DownloadResult.Error -> {
            val latest = repository.getDownloadById(taskId)
            val settings = repository.getSettings()
            val retryAttempt = autoRetryAttempts[taskId] ?: 0
            val netCanRun = networkMonitor.networkState.value.canDownload(
              settings.wifiOnly,
              settings.mobileDataAllowed,
              settings.pauseOnMeteredNetwork
            )

            if (latest != null && latest.status != DownloadStatus.CANCELLED) {
              if (result.recoverable && settings.autoRetry && netCanRun && retryAttempt < 2) {
                autoRetryAttempts[taskId] = retryAttempt + 1
                val waitSec = settings.retryInterval.coerceIn(2, 300)
                val retryingTask = latest.copy(
                  status = DownloadStatus.RETRYING,
                  errorMessage = "Retrying in ${waitSec}s (attempt ${retryAttempt + 1}/2)"
                )
                repository.updateDownload(retryingTask)
                _runtimeInfo.update { it - taskId }
                scope.launch {
                  delay(waitSec * 1000L)
                  val check = repository.getDownloadById(taskId)
                  if (check != null && check.status == DownloadStatus.RETRYING) {
                    scheduleQueuedDownloads(prioritizeTaskId = taskId)
                  }
                }
              } else {
                autoRetryAttempts.remove(taskId)
                (downloadEngine as? HttpDownloadEngine)?.bandwidthLimiter?.clearTask(taskId)
                val failedTask = latest.copy(
                  status = DownloadStatus.FAILED,
                  errorMessage = result.message
                )
                repository.updateDownload(failedTask)
                notificationHelper.notifyTaskFailed(failedTask, result.message)

                if (result.recoverable && settings.autoRetry && !netCanRun) {
                  waitingForNetworkTaskIds.add(taskId)
                  recoveryScheduler(settings.wifiOnly)
                }
                _runtimeInfo.update { it - taskId }
              }
            } else {
              _runtimeInfo.update { it - taskId }
            }
          }
          is DownloadResult.Cancelled -> {
            transientHeadersMap.remove(taskId)
            autoRetryAttempts.remove(taskId)
            (downloadEngine as? HttpDownloadEngine)?.bandwidthLimiter?.clearTask(taskId)
            cleanupTaskTempFiles(taskId)
            repository.cancelTask(taskId)
            notificationHelper.cancelTaskNotification(taskId)
            _runtimeInfo.update { it - taskId }
          }
        }
      } finally {
        activeJobs.remove(taskId)
        refreshActiveJobCount()
        updateSummaryNotification(force = true)
        scheduleQueuedDownloads()
      }
    }
    activeJobs[taskId] = job
    refreshActiveJobCount()
  }

  private suspend fun updateSummaryNotification(force: Boolean) {
    val activeCount = activeJobs.size + (attachedTorrentEngine?.activeTorrentCount() ?: 0)
    if (activeCount <= 0) return

    val totalSpeed = _runtimeInfo.value.values.sumOf { it.speedBps }

    val activeTasks = repository.activeDownloads.first()
      .filter { it.status == DownloadStatus.DOWNLOADING && it.fileSize > 0L }
    val percent = if (activeTasks.isNotEmpty()) {
      val totalSize = activeTasks.sumOf { it.fileSize }
      val totalDown = activeTasks.sumOf { it.downloadedBytes }
      if (totalSize > 0L) ((totalDown * 100L) / totalSize).toInt().coerceIn(0, 100) else 0
    } else 0

    notificationHelper.notifySummaryUpdate(activeCount, totalSpeed, percent, force)
  }

  fun hasActiveDownloads(): Boolean =
    activeJobs.isNotEmpty() || (attachedTorrentEngine?.hasActiveTorrents() == true)

  private suspend fun cleanupTaskTempFiles(taskId: Long) {
    try {
      val segments = repository.getSegmentsForTask(taskId)
      segments.forEach { seg ->
        File(seg.temporaryFilePath).takeIf { it.exists() }?.delete()
      }
      val task = repository.getDownloadById(taskId)
      if (task != null) {
        val dir = destinationDirProvider()
        val sanitized = FileMerger.sanitizeFileName(task.fileName)
        File(dir, "${sanitized}_${task.id}.tmp").takeIf { it.exists() }?.delete()
      }
    } catch (_: Exception) {
    }
  }

  fun shutdown() {
    networkMonitor.unregister()
    activeJobs.values.forEach { it.cancel() }
    activeJobs.clear()
    transientHeadersMap.clear()
    coordinatorJob.cancelChildren()
    attachedTorrentEngine?.shutdown()
    _activeJobCount.value = 0
  }

  companion object {
    private const val TAG = "DownloadCoordinator"
  }
}
