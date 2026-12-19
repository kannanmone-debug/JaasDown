package com.example.torrent

import android.content.Context
import android.util.Log
import com.example.data.entity.DownloadHistoryEntity
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.entity.TorrentFileEntity
import com.example.data.model.DownloadStatus
import com.example.data.repository.DownloadRepository
import com.example.files.FileResult
import com.example.files.SafStorageHelper
import com.example.ui.main.DownloadRuntimeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.AlertListener
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TcpEndpoint
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus
import org.libtorrent4j.Vectors
import org.libtorrent4j.alerts.AddTorrentAlert
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.MetadataReceivedAlert
import org.libtorrent4j.alerts.SaveResumeDataAlert
import org.libtorrent4j.alerts.TorrentErrorAlert
import org.libtorrent4j.alerts.TorrentFinishedAlert
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.libtorrent
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class TorrentEngineManager(
  private val context: Context? = null,
  private val repository: DownloadRepository,
  private val metadataDir: File,
  private val defaultDownloadDirProvider: () -> File,
  private val onRuntimeUpdate: (taskId: Long, info: DownloadRuntimeInfo?) -> Unit = { _, _ -> },
  private val onCompletedNotification: (task: DownloadTaskEntity, savePath: String, size: Long) -> Unit = { _, _, _ -> },
  private val onPausedNotification: (task: DownloadTaskEntity, reason: String?) -> Unit = { _, _ -> },
  private val onFailedNotification: (task: DownloadTaskEntity, error: String) -> Unit = { _, _ -> },
  private val onActiveStateChanged: (activeCount: Int) -> Unit = {},
  private val listenInterfacesOverride: String? = null,
  private val enableDhtOverride: Boolean? = null
) {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val sessionManager by lazy { SessionManager() }
  private val sessionLock = Any()
  private val isStarted = AtomicBoolean(false)
  private val isShuttingDown = AtomicBoolean(false)

  // Map Room taskId <-> torrent infoHash (lowercase 40 hex)
  private val taskHashMap = ConcurrentHashMap<Long, String>()
  private val hashTaskMap = ConcurrentHashMap<String, Long>()
  private val handleMap = ConcurrentHashMap<Long, TorrentHandle>()
  private val completionRecorded = ConcurrentHashMap<Long, Boolean>()
  private val networkPausedTaskIds = ConcurrentHashMap.newKeySet<Long>()
  private val lastResumeSaveMs = ConcurrentHashMap<Long, Long>()
  private val perTorrentDlLimits = ConcurrentHashMap<Long, Int>()

  private var monitorJob: Job? = null

  private val alertListener = object : AlertListener {
    override fun types(): IntArray = intArrayOf(
      AlertType.ADD_TORRENT.swig(),
      AlertType.METADATA_RECEIVED.swig(),
      AlertType.TORRENT_FINISHED.swig(),
      AlertType.SAVE_RESUME_DATA.swig(),
      AlertType.TORRENT_ERROR.swig(),
      AlertType.STATE_CHANGED.swig()
    )

    override fun alert(alert: Alert<*>) {
      when (alert.type()) {
        AlertType.ADD_TORRENT -> {
          val a = alert as? AddTorrentAlert ?: return
          val handle = a.handle()
          val hash = handle.infoHash().toHex().lowercase(Locale.ROOT)
          val taskId = hashTaskMap[hash] ?: return
          handleMap[taskId] = handle
          if (a.error().isError) {
            val msg = a.error().message
            scope.launch { markTaskFailed(taskId, "Torrent error: $msg") }
          } else {
            scope.launch {
              applyTaskLimitsAndPriorities(taskId, handle)
              syncTorrentFilesIfAvailable(taskId, handle)
            }
          }
        }
        AlertType.METADATA_RECEIVED -> {
          val a = alert as? MetadataReceivedAlert ?: return
          val handle = a.handle()
          val hash = handle.infoHash().toHex().lowercase(Locale.ROOT)
          val taskId = hashTaskMap[hash] ?: return
          handleMap[taskId] = handle
          scope.launch {
            handleMetadataReceived(taskId, hash, handle)
          }
        }
        AlertType.TORRENT_FINISHED -> {
          val a = alert as? TorrentFinishedAlert ?: return
          val handle = a.handle()
          val hash = handle.infoHash().toHex().lowercase(Locale.ROOT)
          val taskId = hashTaskMap[hash] ?: return
          scope.launch {
            handleTorrentFinished(taskId, handle)
          }
        }
        AlertType.SAVE_RESUME_DATA -> {
          val a = alert as? SaveResumeDataAlert ?: return
          val handle = a.handle()
          val hash = handle.infoHash().toHex().lowercase(Locale.ROOT)
          val taskId = hashTaskMap[hash] ?: return
          persistResumeData(taskId, hash, a.params())
        }
        AlertType.TORRENT_ERROR -> {
          val a = alert as? TorrentErrorAlert ?: return
          val handle = a.handle()
          val hash = handle.infoHash().toHex().lowercase(Locale.ROOT)
          val taskId = hashTaskMap[hash] ?: return
          val msg = a.error().message
          if (msg.isNotBlank()) {
            scope.launch { markTaskFailed(taskId, msg) }
          }
        }
        else -> {}
      }
    }
  }

  private suspend fun ensureSessionStarted(): Boolean = withContext(Dispatchers.IO) {
    if (isShuttingDown.get()) return@withContext false
    if (isStarted.get() && sessionManager.isRunning) return@withContext true

    val settings = repository.getSettings()
    synchronized(sessionLock) {
      if (isStarted.get() && sessionManager.isRunning) return@synchronized true
      if (!metadataDir.exists()) metadataDir.mkdirs()

      val pack = buildSettingsPack(settings)
      val stateFile = File(metadataDir, "session.state")
      val params = if (stateFile.exists() && stateFile.length() > 0L) {
        try {
          SessionParams(stateFile.readBytes()).apply { setSettings(pack) }
        } catch (_: Throwable) {
          SessionParams(pack)
        }
      } else {
        SessionParams(pack)
      }

      sessionManager.addListener(alertListener)
      sessionManager.start(params)
      isStarted.set(true)
      startMonitorLoop()
      true
    }
  }

  private fun buildSettingsPack(settings: DownloadSettingsEntity): SettingsPack {
    return SettingsPack().apply {
      downloadRateLimit(settings.torrentDownloadLimitBps.coerceAtLeast(0))
      uploadRateLimit(settings.torrentUploadLimitBps.coerceAtLeast(0))
      isEnableDht = enableDhtOverride ?: settings.torrentDhtEnabled
      isEnableLsd = true
      // UPnP and NAT-PMP enabled by default in libtorrent
      activeDownloads(settings.maxSimultaneousDownloads.coerceIn(1, 10))
      activeSeeds(8)
      activeLimit(20)
      connectionsLimit(200)
      if (!listenInterfacesOverride.isNullOrBlank()) {
        listenInterfaces(listenInterfacesOverride)
      }
    }
  }

  suspend fun applyGlobalSettings(settings: DownloadSettingsEntity) {
    if (!isStarted.get() || !sessionManager.isRunning) return
    withContext(Dispatchers.IO) {
      val pack = buildSettingsPack(settings)
      sessionManager.applySettings(pack)
    }
  }

  fun getListenPort(): Int {
    if (!isStarted.get() || !sessionManager.isRunning) return 0
    val endpoints = sessionManager.listenEndpoints()
    for (ep in endpoints) {
      val port = ep.substringAfterLast(':').toIntOrNull()
      if (port != null && port > 0) return port
    }
    return 0
  }

  fun hasActiveTorrents(): Boolean {
    return handleMap.values.any { handle ->
      handle.isValid && !isHandlePaused(handle)
    }
  }

  fun activeTorrentCount(): Int {
    return handleMap.values.count { handle ->
      handle.isValid && !isHandlePaused(handle)
    }
  }

  suspend fun startOrResumeTorrent(
    task: DownloadTaskEntity,
    peers: List<TcpEndpoint> = emptyList(),
    startPaused: Boolean = false
  ): Boolean {
    if (!task.isTorrent) return false
    if (!ensureSessionStarted()) return false

    val saveDir = resolveSaveDir(task)
    if (!saveDir.exists()) saveDir.mkdirs()

    val hash = task.infoHash.lowercase(Locale.ROOT).trim()
    if (hash.isNotEmpty()) {
      taskHashMap[task.id] = hash
      hashTaskMap[hash] = task.id
    }

    val existingHandle = handleMap[task.id] ?: hash.takeIf { it.isNotEmpty() }?.let { findHandleByHex(it) }
    if (existingHandle != null && existingHandle.isValid) {
      handleMap[task.id] = existingHandle
      if (!startPaused) {
        existingHandle.unsetFlags(TorrentFlags.PAUSED)
        existingHandle.setFlags(TorrentFlags.AUTO_MANAGED)
        existingHandle.resume()
        if (peers.isNotEmpty()) {
          peers.forEach { ep -> existingHandle.swig().connect_peer(ep.swig()) }
        }
      }
      onActiveStateChanged(activeTorrentCount())
      return true
    }

    return withContext(Dispatchers.IO) {
      try {
        val resumeFile = resolveResumeFile(task)
        val torrentFile = resolveTorrentSourceFile(task)

        // Check if fast-resume has valid saved info dict + piece state
        if (resumeFile.exists() && resumeFile.length() > 0L && torrentFile != null && torrentFile.exists()) {
          val ti = TorrentInfo(torrentFile)
          val savedFiles = repository.getFilesForTorrent(task.id)
          val priorities = buildPriorityArray(ti.numFiles(), savedFiles)
          val flags = buildInitialFlags(startPaused)
          sessionManager.download(ti, saveDir, resumeFile, priorities, peers, flags)
          locateAndAttachHandle(task.id, ti.infoHash().toHex().lowercase(Locale.ROOT))
        } else if (torrentFile != null && torrentFile.exists()) {
          val ti = TorrentInfo(torrentFile)
          val savedFiles = repository.getFilesForTorrent(task.id)
          val priorities = buildPriorityArray(ti.numFiles(), savedFiles)
          val flags = buildInitialFlags(startPaused)
          sessionManager.download(ti, saveDir, null, priorities, peers, flags)
          val resolvedHash = ti.infoHash().toHex().lowercase(Locale.ROOT)
          taskHashMap[task.id] = resolvedHash
          hashTaskMap[resolvedHash] = task.id
          locateAndAttachHandle(task.id, resolvedHash)
        } else if (TorrentSecurityUtils.isMagnetUri(task.url)) {
          val flags = buildInitialFlags(startPaused)
          sessionManager.download(task.url, saveDir, flags)
          if (hash.isNotEmpty()) {
            locateAndAttachHandle(task.id, hash)
            if (peers.isNotEmpty()) {
              handleMap[task.id]?.let { h ->
                peers.forEach { ep -> h.swig().connect_peer(ep.swig()) }
              }
            }
          }
        } else if (resumeFile.exists() && resumeFile.length() > 0L) {
          val loaded = addFromResumeBuffer(resumeFile.readBytes(), saveDir, startPaused)
          if (!loaded) {
            markTaskFailed(task.id, "Missing torrent source or invalid resume data")
            return@withContext false
          }
          if (hash.isNotEmpty()) locateAndAttachHandle(task.id, hash)
        } else {
          markTaskFailed(task.id, "Missing .torrent source file")
          return@withContext false
        }

        if (!startPaused) {
          val status = if (task.status == DownloadStatus.COMPLETED && task.isSeeding) {
            DownloadStatus.COMPLETED
          } else {
            DownloadStatus.DOWNLOADING
          }
          repository.updateDownload(task.copy(status = status, isPaused = false, errorMessage = null))
        }
        onActiveStateChanged(activeTorrentCount())
        true
      } catch (e: Throwable) {
        Log.e(TAG, "Failed to start torrent ${task.id}", e)
        markTaskFailed(task.id, "Torrent start error: ${e.message ?: "Unknown"}")
        false
      }
    }
  }

  private fun addFromResumeBuffer(bytes: ByteArray, saveDir: File, startPaused: Boolean): Boolean {
    return try {
      val ec = error_code()
      val bv = Vectors.bytes2byte_vector(bytes)
      val atpSwig = libtorrent.read_resume_data_ex(bv, ec)
      if (ec.value() != 0) return false
      val atp = AddTorrentParams(atpSwig)
      atp.savePath = saveDir.absolutePath
      atp.flags = buildInitialFlags(startPaused)
      sessionManager.swig().async_add_torrent(atp.swig())
      true
    } catch (_: Throwable) {
      false
    }
  }

  private fun locateAndAttachHandle(taskId: Long, hexHash: String) {
    val handle = findHandleByHex(hexHash)
    if (handle != null && handle.isValid) {
      handleMap[taskId] = handle
      if (handle.status().hasMetadata()) {
        scope.launch {
          applyTaskLimitsAndPriorities(taskId, handle)
          syncTorrentFilesIfAvailable(taskId, handle)
        }
      }
    }
  }

  private fun findHandleByHex(hexHash: String): TorrentHandle? {
    return try {
      val clean = hexHash.lowercase(Locale.ROOT).trim()
      if (clean.length != 40) return null
      val handle = sessionManager.find(Sha1Hash.parseHex(clean))
      if (handle != null && handle.isValid) handle else null
    } catch (_: Throwable) {
      null
    }
  }

  private fun buildInitialFlags(startPaused: Boolean): torrent_flags_t {
    var flags = TorrentFlags.NEED_SAVE_RESUME.or_(TorrentFlags.UPDATE_SUBSCRIBE)
    flags = if (startPaused) {
      flags.or_(TorrentFlags.PAUSED)
    } else {
      flags.or_(TorrentFlags.AUTO_MANAGED)
    }
    return flags
  }

  private fun buildPriorityArray(numFiles: Int, stored: List<TorrentFileEntity>): Array<Priority> {
    if (numFiles <= 0) return emptyArray()
    val byIndex = stored.associateBy { it.fileIndex }
    return Array(numFiles) { idx ->
      val p = byIndex[idx]?.priority ?: 4
      Priority.fromSwig(p.coerceIn(0, 7))
    }
  }

  suspend fun connectPeer(taskId: Long, host: String, port: Int): Boolean {
    if (port <= 0) return false
    val handle = handleMap[taskId] ?: taskHashMap[taskId]?.let { findHandleByHex(it) } ?: return false
    if (!handle.isValid) return false
    handleMap[taskId] = handle
    return withContext(Dispatchers.IO) {
      try {
        handle.swig().connect_peer(TcpEndpoint(host, port).swig())
        true
      } catch (_: Throwable) {
        false
      }
    }
  }

  suspend fun pauseTorrent(taskId: Long, reason: String? = null) {
    networkPausedTaskIds.remove(taskId)
    val handle = handleMap[taskId]
    if (handle != null && handle.isValid) {
      withContext(Dispatchers.IO) {
        handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
        handle.pause()
        if (handle.needSaveResumeData()) {
          handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT)
        }
      }
    }
    val task = repository.getDownloadById(taskId) ?: return
    val nextStatus = if (task.status == DownloadStatus.COMPLETED) DownloadStatus.COMPLETED else DownloadStatus.PAUSED
    val updated = task.copy(
      status = nextStatus,
      isPaused = true,
      isSeeding = false,
      errorMessage = reason
    )
    repository.updateDownload(updated)
    onRuntimeUpdate(
      taskId,
      DownloadRuntimeInfo(
        speedBps = 0L,
        uploadSpeedBps = 0L,
        isSeeding = false,
        statusMessage = reason ?: if (nextStatus == DownloadStatus.COMPLETED) "Seeding stopped" else "Paused"
      )
    )
    onPausedNotification(updated, reason)
    onActiveStateChanged(activeTorrentCount())
  }

  suspend fun resumeTorrent(taskId: Long, peers: List<TcpEndpoint> = emptyList()): Boolean {
    networkPausedTaskIds.remove(taskId)
    val task = repository.getDownloadById(taskId) ?: return false
    return startOrResumeTorrent(task, peers = peers, startPaused = false)
  }

  suspend fun startSeeding(taskId: Long): Boolean {
    val task = repository.getDownloadById(taskId) ?: return false
    if (!task.isTorrent) return false
    val updated = task.copy(
      isSeeding = true,
      autoSeedEnabled = true,
      isPaused = false,
      errorMessage = null
    )
    repository.updateDownload(updated)
    return startOrResumeTorrent(updated, startPaused = false)
  }

  suspend fun stopSeeding(taskId: Long, reason: String? = null) {
    val handle = handleMap[taskId]
    if (handle != null && handle.isValid) {
      withContext(Dispatchers.IO) {
        handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
        handle.pause()
        if (handle.needSaveResumeData()) {
          handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT)
        }
      }
    }
    val task = repository.getDownloadById(taskId) ?: return
    repository.updateDownload(
      task.copy(
        isSeeding = false,
        isPaused = task.status != DownloadStatus.COMPLETED,
        errorMessage = reason
      )
    )
    onRuntimeUpdate(
      taskId,
      DownloadRuntimeInfo(
        speedBps = 0L,
        uploadSpeedBps = 0L,
        isSeeding = false,
        statusMessage = reason ?: "Seeding stopped"
      )
    )
    onActiveStateChanged(activeTorrentCount())
  }

  suspend fun updateSeedingPolicies(
    taskId: Long,
    stopRatio: Float,
    stopMinutes: Long,
    uploadLimitBps: Int
  ) {
    val task = repository.getDownloadById(taskId) ?: return
    val cleanRatio = stopRatio.coerceIn(0f, 100f)
    val cleanMins = stopMinutes.coerceIn(0L, 43_200L)
    val cleanLimit = uploadLimitBps.coerceAtLeast(0)
    repository.updateDownload(
      task.copy(
        stopRatio = cleanRatio,
        stopSeedingMinutes = cleanMins,
        uploadLimitBps = cleanLimit
      )
    )
    handleMap[taskId]?.takeIf { it.isValid }?.setUploadLimit(cleanLimit)
  }

  suspend fun updateFilePriority(taskId: Long, fileIndex: Int, priority: Int) {
    val cleanPriority = priority.coerceIn(0, 7)
    repository.updateTorrentFilePriority(taskId, fileIndex, cleanPriority)
    val handle = handleMap[taskId]
    if (handle != null && handle.isValid && handle.status().hasMetadata()) {
      withContext(Dispatchers.IO) {
        val stored = repository.getFilesForTorrent(taskId)
        val ti = handle.torrentFile()
        if (ti != null && ti.isValid) {
          handle.prioritizeFiles(buildPriorityArray(ti.numFiles(), stored))
        } else {
          handle.filePriority(fileIndex, Priority.fromSwig(cleanPriority))
        }
      }
    }
  }

  suspend fun setTorrentDownloadLimit(taskId: Long, limitBps: Int) {
    val cleanLimit = limitBps.coerceAtLeast(0)
    perTorrentDlLimits[taskId] = cleanLimit
    handleMap[taskId]?.takeIf { it.isValid }?.setDownloadLimit(cleanLimit)
  }

  suspend fun setTorrentUploadLimit(taskId: Long, limitBps: Int) {
    val task = repository.getDownloadById(taskId)
    if (task != null) {
      val cleanLimit = limitBps.coerceAtLeast(0)
      repository.updateDownload(task.copy(uploadLimitBps = cleanLimit))
      handleMap[taskId]?.takeIf { it.isValid }?.setUploadLimit(cleanLimit)
    }
  }

  suspend fun setSequentialDownload(taskId: Long, enabled: Boolean) {
    val handle = handleMap[taskId] ?: return
    if (!handle.isValid) return
    withContext(Dispatchers.IO) {
      if (enabled) {
        handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
      } else {
        handle.unsetFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
      }
    }
  }

  suspend fun forceReannounce(taskId: Long): Boolean {
    val handle = handleMap[taskId] ?: return false
    if (!handle.isValid) return false
    return withContext(Dispatchers.IO) {
      try {
        handle.forceReannounce()
        true
      } catch (_: Throwable) {
        false
      }
    }
  }

  suspend fun verifyPieces(taskId: Long): Boolean {
    val handle = handleMap[taskId] ?: return false
    if (!handle.isValid) return false
    withContext(Dispatchers.IO) {
      handle.forceRecheck()
    }
    return true
  }

  suspend fun removeTorrent(taskId: Long, deleteFiles: Boolean = false) {
    networkPausedTaskIds.remove(taskId)
    val handle = handleMap.remove(taskId)
    val hash = taskHashMap.remove(taskId)
    if (hash != null) hashTaskMap.remove(hash)
    completionRecorded.remove(taskId)
    lastResumeSaveMs.remove(taskId)
    perTorrentDlLimits.remove(taskId)

    if (handle != null && handle.isValid && isStarted.get() && sessionManager.isRunning) {
      withContext(Dispatchers.IO) {
        if (deleteFiles) {
          sessionManager.remove(handle, SessionHandle.DELETE_FILES)
        } else {
          sessionManager.remove(handle)
        }
      }
    }
    if (!metadataDir.exists()) return
    if (hash != null) {
      File(metadataDir, "${hash}.resume").takeIf { it.exists() }?.delete()
      File(metadataDir, "task_${taskId}.resume").takeIf { it.exists() }?.delete()
    }
    onRuntimeUpdate(taskId, null)
    onActiveStateChanged(activeTorrentCount())
  }

  suspend fun pauseAllForNetworkConstraint(reason: String): Int {
    var count = 0
    val ids = handleMap.keys().toList()
    for (taskId in ids) {
      val handle = handleMap[taskId] ?: continue
      if (handle.isValid && !isHandlePaused(handle)) {
        networkPausedTaskIds.add(taskId)
        pauseTorrent(taskId, reason)
        count++
      }
    }
    return count
  }

  suspend fun resumeNetworkPaused() {
    val toResume = networkPausedTaskIds.toList()
    networkPausedTaskIds.clear()
    for (taskId in toResume) {
      val task = repository.getDownloadById(taskId)
      if (task != null && task.status != DownloadStatus.CANCELLED) {
        startOrResumeTorrent(task, startPaused = false)
      }
    }
  }

  private suspend fun applyTaskLimitsAndPriorities(taskId: Long, handle: TorrentHandle) {
    val task = repository.getDownloadById(taskId) ?: return
    if (task.uploadLimitBps > 0) {
      handle.setUploadLimit(task.uploadLimitBps)
    }
    perTorrentDlLimits[taskId]?.let { dlLimit ->
      if (dlLimit > 0) {
        handle.setDownloadLimit(dlLimit)
      }
    }
    val ti = handle.torrentFile()
    if (ti != null && ti.isValid) {
      val files = repository.getFilesForTorrent(taskId)
      if (files.isNotEmpty()) {
        handle.prioritizeFiles(buildPriorityArray(ti.numFiles(), files))
      }
    }
  }

  private suspend fun handleMetadataReceived(taskId: Long, hash: String, handle: TorrentHandle) {
    val task = repository.getDownloadById(taskId) ?: return
    val ti = handle.torrentFile() ?: return
    if (!ti.isValid) return

    if (!metadataDir.exists()) metadataDir.mkdirs()
    val torrentDest = File(metadataDir, "${hash}.torrent")
    try {
      val params = AddTorrentParams()
      params.setTorrentInfo(ti)
      val bv = libtorrent.write_torrent_file_buf_ex(params.swig())
      val bytes = Vectors.byte_vector2bytes(bv)
      if (bytes.isNotEmpty()) {
        torrentDest.writeBytes(bytes)
      }
    } catch (e: Throwable) {
      Log.w(TAG, "Could not persist magnet metadata file for $hash: ${e.message}")
    }

    val safeName = TorrentSecurityUtils.sanitizeLeafName(ti.name().ifBlank { task.fileName })
    repository.updateDownload(
      task.copy(
        fileName = safeName,
        fileSize = ti.totalSize().coerceAtLeast(0L),
        infoHash = hash,
        torrentSourcePath = if (torrentDest.exists()) torrentDest.absolutePath else task.torrentSourcePath
      )
    )
    syncTorrentFilesIfAvailable(taskId, handle)
    if (handle.needSaveResumeData()) {
      handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT)
    }
  }

  private suspend fun syncTorrentFilesIfAvailable(taskId: Long, handle: TorrentHandle) {
    val ti = handle.torrentFile() ?: return
    if (!ti.isValid) return
    val existing = repository.getFilesForTorrent(taskId)
    val existingPriorities = existing.associateBy { it.fileIndex }
    val fs = ti.files()
    val progress = try {
      handle.fileProgress()
    } catch (_: Throwable) {
      LongArray(fs.numFiles())
    }
    val items = (0 until fs.numFiles()).map { idx ->
      TorrentFileEntity(
        taskId = taskId,
        fileIndex = idx,
        relativePath = TorrentSecurityUtils.sanitizeRelativeTorrentPath(fs.filePath(idx)),
        sizeBytes = fs.fileSize(idx).coerceAtLeast(0L),
        downloadedBytes = progress.getOrElse(idx) { 0L }.coerceAtLeast(0L),
        priority = existingPriorities[idx]?.priority ?: 4
      )
    }
    repository.replaceTorrentFiles(taskId, items)
  }

  private suspend fun handleTorrentFinished(taskId: Long, handle: TorrentHandle) {
    val task = repository.getDownloadById(taskId) ?: return
    if (completionRecorded.putIfAbsent(taskId, true) == null) {
      val status = handle.status()
      val saveDir = resolveSaveDir(task)
      val actualOutputFile = resolveActualCompletedTorrentFile(taskId, task, handle, saveDir)

      if (actualOutputFile == null || !com.example.files.DownloadFileResolver.isValidNonTempLocalFile(actualOutputFile)) {
        completionRecorded.remove(taskId)
        markTaskFailed(taskId, "Torrent completed but output file could not be verified on disk")
        return
      }

      val actualSize = actualOutputFile.length().coerceAtLeast(status.totalWanted().coerceAtLeast(task.fileSize))
      val actualName = actualOutputFile.name
      val settings = repository.getSettings()
      val ctx = context

      var finalPath = actualOutputFile.absolutePath
      var finalName = actualName
      var finalSize = actualSize
      var finalDir = actualOutputFile.parent ?: saveDir.absolutePath

      if (ctx != null && settings.storageUri.isNotBlank() && SafStorageHelper.hasPersistedPermission(ctx, settings.storageUri)) {
        val pub = SafStorageHelper.publishFile(ctx, actualOutputFile, settings.storageUri, actualName, settings.fileNameConflictPolicy)
        if (pub is FileResult.Success &&
          com.example.files.DownloadFileResolver.verifyTargetExists(ctx, pub.uriString, expectedSize = actualSize)
        ) {
          finalPath = pub.uriString
          finalName = pub.fileName
          finalSize = pub.sizeBytes.takeIf { it > 0L } ?: actualSize
          finalDir = settings.storageUri
          // Preserve local seeding source if autoSeedEnabled is true; delete staged copy only when not seeding
          if (!task.autoSeedEnabled) {
            try { actualOutputFile.delete() } catch (_: Throwable) {}
          }
        }
      }

      if (!com.example.files.DownloadFileResolver.verifyTargetExists(ctx, finalPath, expectedSize = finalSize)) {
        completionRecorded.remove(taskId)
        markTaskFailed(taskId, "Completed file verification failed")
        return
      }

      val history = DownloadHistoryEntity(
        downloadTaskId = taskId,
        fileName = finalName,
        fileSize = finalSize,
        filePath = finalPath,
        downloadDuration = (System.currentTimeMillis() - task.createdAt).coerceAtLeast(0L)
      )
      repository.completeDownload(taskId, history, downloadDirectory = finalDir)
      onCompletedNotification(task.copy(fileName = finalName, fileSize = finalSize, finalUri = finalPath), finalPath, finalSize)
    }

    if (handle.needSaveResumeData()) {
      handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT)
    }

    val latest = repository.getDownloadById(taskId) ?: return
    if (latest.status == DownloadStatus.COMPLETED) {
      if (latest.autoSeedEnabled) {
        repository.updateDownload(latest.copy(status = DownloadStatus.COMPLETED, isSeeding = true, isPaused = false))
      } else {
        stopSeeding(taskId, "Download complete (auto-seed disabled)")
      }
    }
  }

  private suspend fun resolveActualCompletedTorrentFile(
    taskId: Long,
    task: DownloadTaskEntity,
    handle: TorrentHandle,
    saveDir: File
  ): File? {
    val candidates = mutableListOf<File>()
    val ti = try {
      handle.torrentFile()?.takeIf { it.isValid }
    } catch (_: Throwable) {
      null
    }
    if (ti != null) {
      val fs = ti.files()
      val storedByIdx = repository.getFilesForTorrent(taskId).associateBy { it.fileIndex }
      val selectedFiles = (0 until fs.numFiles())
        .filter { idx -> (storedByIdx[idx]?.priority ?: 4) > 0 }
        .map { idx -> File(saveDir, fs.filePath(idx)) to fs.fileSize(idx) }
        .sortedByDescending { it.second }
      candidates.addAll(selectedFiles.map { it.first })
    }

    repository.getFilesForTorrent(taskId)
      .filter { it.priority > 0 }
      .sortedByDescending { it.sizeBytes }
      .forEach { tf ->
        candidates.add(File(saveDir, tf.relativePath))
      }

    val rawStatusName = try {
      handle.status().name()
    } catch (_: Throwable) {
      ""
    }
    if (rawStatusName.isNotBlank()) {
      val f = File(saveDir, rawStatusName)
      if (f.isDirectory) {
        f.walkTopDown().filter { it.isFile && !com.example.files.DownloadFileResolver.isTemporaryArtifactName(it.name) }
          .maxByOrNull { it.length() }
          ?.let { candidates.add(it) }
      } else {
        candidates.add(f)
      }
      candidates.add(File(saveDir, TorrentSecurityUtils.sanitizeLeafName(rawStatusName)))
    }
    if (task.fileName.isNotBlank()) {
      candidates.add(File(saveDir, task.fileName))
    }

    return candidates.firstOrNull { com.example.files.DownloadFileResolver.isValidNonTempLocalFile(it) }
  }

  private suspend fun markTaskFailed(taskId: Long, message: String) {
    val task = repository.getDownloadById(taskId) ?: return
    if (task.status == DownloadStatus.CANCELLED) return
    val failed = task.copy(status = DownloadStatus.FAILED, isSeeding = false, errorMessage = message)
    repository.updateDownload(failed)
    onRuntimeUpdate(taskId, null)
    onFailedNotification(failed, message)
    onActiveStateChanged(activeTorrentCount())
  }

  private fun persistResumeData(taskId: Long, hash: String, params: AddTorrentParams) {
    try {
      if (!metadataDir.exists()) metadataDir.mkdirs()
      val bytes = AddTorrentParams.writeResumeDataBuf(params)
      val target = File(metadataDir, "task_${taskId}.resume")
      val tmp = File(metadataDir, "task_${taskId}.resume.tmp")
      tmp.writeBytes(bytes)
      if (!tmp.renameTo(target)) {
        target.writeBytes(bytes)
        tmp.delete()
      }
      scope.launch {
        repository.getDownloadById(taskId)?.let { current ->
          if (current.fastResumePath != target.absolutePath || current.infoHash != hash) {
            repository.updateDownload(current.copy(fastResumePath = target.absolutePath, infoHash = hash))
          }
        }
      }
    } catch (e: Throwable) {
      Log.w(TAG, "Failed writing resume data for task $taskId: ${e.message}")
    }
  }

  private fun startMonitorLoop() {
    if (monitorJob?.isActive == true) return
    monitorJob = scope.launch {
      while (isActive && !isShuttingDown.get()) {
        delay(500L)
        if (!isStarted.get() || !sessionManager.isRunning) continue

        val entries = handleMap.entries.toList()
        var activeCount = 0
        for ((taskId, handle) in entries) {
          if (!handle.isValid) continue
          val st = handle.status()
          val paused = isHandlePaused(handle)
          if (!paused) activeCount++

          val task = repository.getDownloadById(taskId) ?: continue
          if (task.status == DownloadStatus.CANCELLED) continue

          val dlRate = st.downloadPayloadRate().toLong().coerceAtLeast(0L)
          val ulRate = st.uploadPayloadRate().toLong().coerceAtLeast(0L)
          val totalWanted = st.totalWanted().coerceAtLeast(task.fileSize)
          val totalWantedDone = st.totalWantedDone().coerceAtLeast(0L)
          val totalUploaded = maxOf(task.uploadBytes, st.allTimeUpload().coerceAtLeast(st.totalUpload()))
          val seedingSecs = maxOf(task.seedingDurationSeconds, st.seedingDuration().coerceAtLeast(0L))
          val seedingNow = !paused && (st.isSeeding || st.state() == TorrentStatus.State.SEEDING)
          val peers = st.numPeers().coerceAtLeast(0)
          val seeds = st.numSeeds().coerceAtLeast(0)
          val eta = if (!seedingNow && dlRate > 0L && totalWanted > totalWantedDone) {
            (totalWanted - totalWantedDone) / dlRate
          } else null

          // Check piece verification / state message
          val stateMsg = when {
            paused -> task.errorMessage ?: "Paused"
            st.state() == TorrentStatus.State.DOWNLOADING_METADATA -> "Fetching magnet metadata ($peers peers)"
            st.state() == TorrentStatus.State.CHECKING_FILES -> "Verifying pieces..."
            seedingNow -> "Seeding • Peers: $peers • Ratio: ${"%.2f".format(if (totalWanted > 0) totalUploaded.toFloat() / totalWanted else 0f)}"
            peers == 0 -> "Waiting for peers..."
            else -> null
          }

          val swarmAvailability = try {
            st.swig().distributed_copies
          } catch (_: Throwable) {
            -1f
          }
          val connStatus = when {
            paused -> "Paused"
            st.state() == TorrentStatus.State.CHECKING_FILES -> "Checking files"
            st.state() == TorrentStatus.State.DOWNLOADING_METADATA -> "Fetching metadata"
            st.state() == TorrentStatus.State.DOWNLOADING -> "Downloading"
            st.state() == TorrentStatus.State.FINISHED -> "Finished"
            st.state() == TorrentStatus.State.SEEDING -> "Seeding"
            st.state() == TorrentStatus.State.CHECKING_RESUME_DATA -> "Checking resume data"
            else -> st.state().name
          }
          val trackers = try {
            handle.trackers().map { entry ->
              val ep = entry.endpoints().firstOrNull()
              val infoV1 = ep?.infohashV1()
              val status = when {
                infoV1?.updating() == true -> "Updating"
                infoV1?.isWorking() == true -> "Working"
                (infoV1?.fails() ?: 0) > 0 -> "Error"
                else -> "Inactive"
              }
              val msg = infoV1?.message().orEmpty().ifBlank { null }
              com.example.ui.main.TorrentTrackerInfo(
                url = entry.url(),
                status = status,
                message = msg,
                numFails = infoV1?.fails()?.toInt() ?: 0
              )
            }
          } catch (_: Throwable) {
            emptyList()
          }

          onRuntimeUpdate(
            taskId,
            DownloadRuntimeInfo(
              speedBps = dlRate,
              uploadSpeedBps = ulRate,
              etaSeconds = eta,
              activeConnections = peers,
              seedCount = seeds,
              peerCount = peers,
              isSeeding = seedingNow,
              statusMessage = stateMsg,
              availability = swarmAvailability,
              connectionStatus = connStatus,
              trackers = trackers
            )
          )

          if (st.isFinished && st.totalWanted() > 0L && task.status != DownloadStatus.COMPLETED && completionRecorded[taskId] == null) {
            scope.launch { handleTorrentFinished(taskId, handle) }
          }

          val nextStatus = when {
            task.status == DownloadStatus.COMPLETED -> DownloadStatus.COMPLETED
            paused -> DownloadStatus.PAUSED
            else -> DownloadStatus.DOWNLOADING
          }

          val resolvedName = if (task.status == DownloadStatus.COMPLETED) {
            task.fileName
          } else {
            st.name().takeIf { it.isNotBlank() }?.let {
              TorrentSecurityUtils.sanitizeLeafName(it)
            } ?: task.fileName
          }

          repository.updateDownload(
            task.copy(
              fileName = resolvedName,
              fileSize = totalWanted,
              downloadedBytes = if (nextStatus == DownloadStatus.COMPLETED) task.fileSize.coerceAtLeast(totalWanted) else totalWantedDone,
              status = nextStatus,
              isPaused = paused && nextStatus != DownloadStatus.COMPLETED,
              uploadBytes = totalUploaded,
              seedingDurationSeconds = seedingSecs,
              isSeeding = seedingNow,
              errorMessage = if (paused) task.errorMessage else null
            )
          )

          // Update individual file progress
          val fileProg = try {
            handle.fileProgress()
          } catch (_: Throwable) {
            null
          }
          if (fileProg != null && fileProg.isNotEmpty()) {
            fileProg.forEachIndexed { index, bytes ->
              repository.updateTorrentFileProgress(taskId, index, bytes)
            }
          }

          // Enforce seeding stop conditions using actual uploaded bytes & seeding duration
          if (seedingNow) {
            val currentRatio = if (totalWanted > 0L) totalUploaded.toFloat() / totalWanted.toFloat() else 0f
            if (task.stopRatio > 0f && currentRatio >= task.stopRatio) {
              stopSeeding(taskId, "Seeding stopped: target ratio ${"%.2f".format(task.stopRatio)} reached")
              continue
            }
            if (task.stopSeedingMinutes > 0L && seedingSecs >= task.stopSeedingMinutes * 60L) {
              stopSeeding(taskId, "Seeding stopped: ${task.stopSeedingMinutes}m limit reached")
              continue
            }
          }

          val now = System.currentTimeMillis()
          val lastSave = lastResumeSaveMs[taskId] ?: 0L
          if (now - lastSave >= 15_000L && handle.needSaveResumeData()) {
            lastResumeSaveMs[taskId] = now
            handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT)
          }
        }
        onActiveStateChanged(activeCount)
      }
    }
  }

  private fun isHandlePaused(handle: TorrentHandle): Boolean {
    return try {
      val flags = handle.getFlags()
      flags.and_(TorrentFlags.PAUSED).non_zero()
    } catch (_: Throwable) {
      false
    }
  }

  private fun resolveSaveDir(task: DownloadTaskEntity): File {
    return if (task.downloadDirectory.isNotBlank()) {
      File(task.downloadDirectory)
    } else {
      defaultDownloadDirProvider()
    }
  }

  private fun resolveResumeFile(task: DownloadTaskEntity): File {
    if (task.fastResumePath.isNotBlank()) return File(task.fastResumePath)
    return File(metadataDir, "task_${task.id}.resume")
  }

  private fun resolveTorrentSourceFile(task: DownloadTaskEntity): File? {
    if (task.torrentSourcePath.isNotBlank()) {
      val f = File(task.torrentSourcePath)
      if (f.exists()) return f
    }
    val hash = task.infoHash.lowercase(Locale.ROOT).trim()
    if (hash.isNotEmpty()) {
      val byHash = File(metadataDir, "${hash}.torrent")
      if (byHash.exists()) return byHash
    }
    return null
  }

  fun shutdown() {
    isShuttingDown.set(true)
    monitorJob?.cancel()
    try {
      if (isStarted.get() && sessionManager.isRunning) {
        handleMap.forEach { (taskId, handle) ->
          if (handle.isValid && handle.needSaveResumeData()) {
            try {
              handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT)
            } catch (_: Throwable) {
            }
          }
        }
        Thread.sleep(250L)
        if (!metadataDir.exists()) metadataDir.mkdirs()
        val stateBytes = sessionManager.saveState()
        if (stateBytes != null && stateBytes.isNotEmpty()) {
          File(metadataDir, "session.state").writeBytes(stateBytes)
        }
        sessionManager.removeListener(alertListener)
        sessionManager.stop()
      }
    } catch (e: Throwable) {
      Log.w(TAG, "Torrent session shutdown warning: ${e.message}")
    } finally {
      isStarted.set(false)
      handleMap.clear()
      taskHashMap.clear()
      hashTaskMap.clear()
      perTorrentDlLimits.clear()
    }
  }

  companion object {
    private const val TAG = "TorrentEngineMgr"
  }
}
