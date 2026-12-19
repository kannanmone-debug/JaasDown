package com.example.ui.main

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.JaasApplication
import com.example.data.entity.DownloadHistoryEntity
import com.example.data.entity.DownloadSegmentEntity
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.entity.TorrentFileEntity
import com.example.data.model.DownloadStatus
import com.example.data.repository.DownloadRepository
import com.example.data.settings.SettingsValidator
import com.example.service.DownloadCoordinator
import com.example.torrent.ParsedMagnetInfo
import com.example.torrent.ParsedTorrentInfo
import com.example.torrent.TorrentSecurityUtils
import com.example.ui.settings.LocaleHelper
import com.example.files.SafStorageHelper
import com.example.ui.downloads.FileActionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class TorrentTrackerInfo(
  val url: String,
  val status: String,
  val message: String? = null,
  val numFails: Int = 0
)

data class DownloadRuntimeInfo(
  val speedBps: Long = 0L,
  val uploadSpeedBps: Long = 0L,
  val etaSeconds: Long? = null,
  val activeConnections: Int = 1,
  val peerCount: Int = 0,
  val seedCount: Int = 0,
  val isSeeding: Boolean = false,
  val statusMessage: String? = null,
  val availability: Float = -1f,
  val connectionStatus: String = "Idle",
  val trackers: List<TorrentTrackerInfo> = emptyList()
)

data class PendingTorrentPreview(
  val rawBytes: ByteArray,
  val info: ParsedTorrentInfo,
  val defaultDirectory: String
)

data class PendingMagnetPreview(
  val uri: String,
  val info: ParsedMagnetInfo,
  val defaultDirectory: String
)

data class DownloadUiState(
  val allDownloads: List<DownloadTaskEntity> = emptyList(),
  val activeDownloads: List<DownloadTaskEntity> = emptyList(),
  val completedDownloads: List<DownloadTaskEntity> = emptyList(),
  val failedDownloads: List<DownloadTaskEntity> = emptyList(),
  val historyEntries: List<DownloadHistoryEntity> = emptyList(),
  val totalDownloadedBytes: Long = 0L,
  val totalSpeedBps: Long = 0L,
  val totalUploadSpeedBps: Long = 0L,
  val overallActiveProgress: Float = 0f,
  val runtimeInfo: Map<Long, DownloadRuntimeInfo> = emptyMap(),
  val segmentsByTask: Map<Long, List<DownloadSegmentEntity>> = emptyMap(),
  val torrentFilesByTask: Map<Long, List<TorrentFileEntity>> = emptyMap(),
  val isBackgroundServiceActive: Boolean = false,
  val isDarkMode: Boolean = false,
  val languageCode: String = "en",
  val isAddDialogVisible: Boolean = false,
  val pendingDuplicateAdd: Pair<String, String>? = null,
  val pendingCancelConfirmId: Long? = null,
  val pendingTorrentPreview: PendingTorrentPreview? = null,
  val pendingMagnetPreview: PendingMagnetPreview? = null,
  val pendingRenameTask: DownloadTaskEntity? = null,
  val pendingRemoveListId: Long? = null,
  val pendingDeleteFileId: Long? = null,
  val pendingDeleteHistory: DownloadHistoryEntity? = null,
  val settingsStatusMessage: String? = null,
  val defaultDestinationDir: String = "",
  val settings: DownloadSettingsEntity = DownloadSettingsEntity(),
  val selectedTaskIds: Set<Long> = emptySet(),
  val missingFileTaskIds: Set<Long> = emptySet(),
  val pendingLocateTaskId: Long? = null
)

data class DownloadMetrics(
  val all: List<DownloadTaskEntity>,
  val active: List<DownloadTaskEntity>,
  val completed: List<DownloadTaskEntity>,
  val failed: List<DownloadTaskEntity>,
  val totalBytes: Long,
  val history: List<DownloadHistoryEntity>
)

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

private data class DialogExtras(
  val addDialog: Boolean = false,
  val duplicateAdd: Pair<String, String>? = null,
  val cancelConfirmId: Long? = null,
  val settingsStatus: String? = null,
  val torrentPreview: PendingTorrentPreview? = null,
  val magnetPreview: PendingMagnetPreview? = null,
  val renameTask: DownloadTaskEntity? = null,
  val removeListId: Long? = null,
  val deleteFileId: Long? = null,
  val deleteHistory: DownloadHistoryEntity? = null
)

class DownloadViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as JaasApplication
  private val repository: DownloadRepository = app.repository
  private val coordinator: DownloadCoordinator = app.coordinator

  private val _isAddDialogVisible = MutableStateFlow(false)
  private val _pendingDuplicateAdd = MutableStateFlow<Pair<String, String>?>(null)
  private val _pendingCancelConfirmId = MutableStateFlow<Long?>(null)
  private val _settingsStatusMessage = MutableStateFlow<String?>(null)
  private val _pendingTorrentPreview = MutableStateFlow<PendingTorrentPreview?>(null)
  private val _pendingMagnetPreview = MutableStateFlow<PendingMagnetPreview?>(null)
  private val _pendingRenameTask = MutableStateFlow<DownloadTaskEntity?>(null)
  private val _pendingRemoveListId = MutableStateFlow<Long?>(null)
  private val _pendingDeleteFileId = MutableStateFlow<Long?>(null)
  private val _pendingDeleteHistory = MutableStateFlow<DownloadHistoryEntity?>(null)
  private val _selectedTaskIds = MutableStateFlow<Set<Long>>(emptySet())
  private val _missingFileTaskIds = MutableStateFlow<Set<Long>>(emptySet())
  private val _pendingLocateTaskId = MutableStateFlow<Long?>(null)

  init {
    viewModelScope.launch {
      repository.completedDownloads
        .map { list -> list.map { Triple(it.id, it.finalUri, it.fileName) } }
        .distinctUntilChanged()
        .collect {
          verifyAndRepairCompletedDownloads()
        }
    }
  }

  private val dialogExtras = combine(
    combine(_isAddDialogVisible, _pendingDuplicateAdd, _pendingCancelConfirmId, _settingsStatusMessage) { a, b, c, d -> Quad(a, b, c, d) },
    combine(_pendingTorrentPreview, _pendingMagnetPreview, _pendingRenameTask, _pendingRemoveListId) { e, f, g, h -> Quad(e, f, g, h) },
    combine(_pendingDeleteFileId, _pendingDeleteHistory) { i, j -> i to j }
  ) { q1, q2, pair ->
    DialogExtras(
      addDialog = q1.first,
      duplicateAdd = q1.second,
      cancelConfirmId = q1.third,
      settingsStatus = q1.fourth,
      torrentPreview = q2.first,
      magnetPreview = q2.second,
      renameTask = q2.third,
      removeListId = q2.fourth,
      deleteFileId = pair.first,
      deleteHistory = pair.second
    )
  }

  val uiState: StateFlow<DownloadUiState> = combine(
    repository.allDownloads,
    repository.activeDownloads,
    repository.completedDownloads,
    repository.failedDownloads,
    repository.totalDownloadedBytes
  ) { all, active, completed, failed, totalBytes ->
    DownloadMetrics(all, active, completed, failed, totalBytes ?: 0L, emptyList())
  }.combine(repository.downloadHistory) { metrics, history ->
    metrics.copy(history = history)
  }.combine(
    combine(
      repository.settings,
      repository.allSegments,
      repository.allTorrentFiles,
      coordinator.runtimeInfo,
      combine(coordinator.isServiceRunning, dialogExtras) { running, dlg -> running to dlg }
    ) { settings, allSegments, allTorrentFiles, runtimeMap, serviceAndDlg ->
      UiExtras(
        settings = settings ?: DownloadSettingsEntity(),
        segmentsByTask = allSegments.groupBy { it.downloadTaskId },
        torrentFilesByTask = allTorrentFiles.groupBy { it.taskId },
        runtimeMap = runtimeMap,
        serviceActive = serviceAndDlg.first,
        dialogExtras = serviceAndDlg.second
      )
    }
  ) { metrics, extras ->
    val activeDownloadingIds = metrics.active
      .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.INITIALIZING }
      .map { it.id }
      .toSet()
    val totalSpeed = extras.runtimeMap
      .filterKeys { it in activeDownloadingIds }
      .values
      .sumOf { it.speedBps }

    val activeUploadIds = metrics.all
      .filter { it.isTorrent && (it.status == DownloadStatus.DOWNLOADING || it.isSeeding) }
      .map { it.id }
      .toSet()
    val totalUploadSpeed = extras.runtimeMap
      .filterKeys { it in activeUploadIds }
      .values
      .sumOf { it.uploadSpeedBps }

    val activeWithKnownSize = metrics.active.filter { it.fileSize > 0L }
    val overallProgress = if (activeWithKnownSize.isNotEmpty()) {
      val totalActiveSize = activeWithKnownSize.sumOf { it.fileSize }
      val totalActiveDownloaded = activeWithKnownSize.sumOf { it.downloadedBytes }
      if (totalActiveSize > 0L) (totalActiveDownloaded.toFloat() / totalActiveSize.toFloat()).coerceIn(0f, 1f) else 0f
    } else 0f

    DownloadUiState(
      allDownloads = metrics.all,
      activeDownloads = metrics.active,
      completedDownloads = metrics.completed,
      failedDownloads = metrics.failed,
      historyEntries = metrics.history,
      totalDownloadedBytes = metrics.totalBytes,
      totalSpeedBps = totalSpeed,
      totalUploadSpeedBps = totalUploadSpeed,
      overallActiveProgress = overallProgress,
      runtimeInfo = extras.runtimeMap,
      segmentsByTask = extras.segmentsByTask,
      torrentFilesByTask = extras.torrentFilesByTask,
      isBackgroundServiceActive = extras.serviceActive,
      isDarkMode = extras.settings.isDarkMode,
      languageCode = extras.settings.languageCode,
      isAddDialogVisible = extras.dialogExtras.addDialog,
      pendingDuplicateAdd = extras.dialogExtras.duplicateAdd,
      pendingCancelConfirmId = extras.dialogExtras.cancelConfirmId,
      pendingTorrentPreview = extras.dialogExtras.torrentPreview,
      pendingMagnetPreview = extras.dialogExtras.magnetPreview,
      pendingRenameTask = extras.dialogExtras.renameTask,
      pendingRemoveListId = extras.dialogExtras.removeListId,
      pendingDeleteFileId = extras.dialogExtras.deleteFileId,
      pendingDeleteHistory = extras.dialogExtras.deleteHistory,
      settingsStatusMessage = extras.dialogExtras.settingsStatus,
      defaultDestinationDir = app.downloadDirectoryFile.absolutePath,
      settings = extras.settings
    )
  }.combine(_selectedTaskIds) { state, selectedIds ->
    state.copy(selectedTaskIds = selectedIds)
  }.combine(_missingFileTaskIds) { state, missingIds ->
    state.copy(missingFileTaskIds = missingIds)
  }.combine(_pendingLocateTaskId) { state, locateId ->
    state.copy(pendingLocateTaskId = locateId)
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = DownloadUiState()
  )

  private data class UiExtras(
    val settings: DownloadSettingsEntity,
    val segmentsByTask: Map<Long, List<DownloadSegmentEntity>>,
    val torrentFilesByTask: Map<Long, List<TorrentFileEntity>>,
    val runtimeMap: Map<Long, DownloadRuntimeInfo>,
    val serviceActive: Boolean,
    val dialogExtras: DialogExtras
  )

  fun toggleTheme() {
    viewModelScope.launch {
      repository.updateSettingsTransform { it.copy(isDarkMode = !it.isDarkMode) }
    }
  }

  fun setLanguage(languageCode: String) {
    viewModelScope.launch {
      val normalized = LocaleHelper.normalizeLanguageCode(languageCode)
      repository.updateSettingsTransform { it.copy(languageCode = normalized) }
    }
  }

  fun showAddDialog(show: Boolean) {
    _isAddDialogVisible.value = show
  }

  fun addNewDownload(
    url: String,
    fileName: String,
    forceDuplicate: Boolean = false,
    destinationSubfolder: String = "",
    connectionCountOverride: Int? = null,
    startPausedOverride: Boolean? = null,
    wifiOnlyOverride: Boolean? = null,
    perDownloadSpeedLimitOverride: Long? = null
  ) {
    val cleanUrl = url.trim()
    val cleanName = fileName.trim()
    _isAddDialogVisible.value = false
    if (cleanUrl.isBlank()) return

    val targetDir = resolveSubfolderDestination(destinationSubfolder)

    if (TorrentSecurityUtils.isMagnetUri(cleanUrl)) {
      val parsed = TorrentSecurityUtils.parseMagnetUri(cleanUrl) ?: run {
        _settingsStatusMessage.value = "Invalid magnet link"
        return
      }
      viewModelScope.launch {
        val settings = repository.getSettings()
        if (!forceDuplicate && settings.duplicateUrlWarning) {
          val existing = repository.getActiveDownloadByInfoHash(parsed.infoHash)
            ?: repository.getActiveDownloadByUrl(cleanUrl)
          if (existing != null) {
            _pendingDuplicateAdd.value = cleanUrl to (cleanName.ifBlank { parsed.displayName })
            return@launch
          }
        }
        _pendingDuplicateAdd.value = null
        coordinator.enqueueMagnet(cleanUrl, targetDir)
      }
      return
    }

    viewModelScope.launch {
      var settings = repository.getSettings()
      if (wifiOnlyOverride != null || perDownloadSpeedLimitOverride != null) {
        val updated = settings.copy(
          wifiOnly = wifiOnlyOverride ?: settings.wifiOnly,
          perDownloadSpeedLimit = perDownloadSpeedLimitOverride ?: settings.perDownloadSpeedLimit
        )
        if (updated != settings) {
          repository.updateSettings(updated)
          coordinator.onSettingsUpdated()
          settings = updated
        }
      }
      if (!forceDuplicate && settings.duplicateUrlWarning) {
        val existing = repository.getActiveDownloadByUrl(cleanUrl)
        if (existing != null) {
          _pendingDuplicateAdd.value = cleanUrl to cleanName
          return@launch
        }
      }
      _pendingDuplicateAdd.value = null
      coordinator.enqueueDownloadWithOptions(
        url = cleanUrl,
        fileName = cleanName,
        connectionCountOverride = connectionCountOverride,
        startPausedOverride = startPausedOverride
      )
    }
  }

  fun importTorrentFileUri(uri: Uri) {
    _isAddDialogVisible.value = false
    viewModelScope.launch {
      val bytes = withContext(Dispatchers.IO) { readBoundedSafUri(uri) }
      if (bytes == null) {
        _settingsStatusMessage.value = "Invalid or oversized .torrent file"
        return@launch
      }
      val parsed = TorrentSecurityUtils.parseTorrentBytes(bytes)
      if (parsed == null) {
        _settingsStatusMessage.value = "Could not parse .torrent metadata"
        return@launch
      }
      val existing = repository.getActiveDownloadByInfoHash(parsed.infoHash)
      if (existing != null) {
        _settingsStatusMessage.value = "Torrent already active: ${existing.fileName}"
        return@launch
      }
      _pendingTorrentPreview.value = PendingTorrentPreview(
        rawBytes = bytes,
        info = parsed,
        defaultDirectory = app.downloadDirectoryFile.absolutePath
      )
    }
  }

  fun confirmTorrentPreviewDownload(
    selectedFileIndices: Set<Int>,
    destinationSubfolder: String = "",
    customName: String = ""
  ) {
    val preview = _pendingTorrentPreview.value ?: return
    _pendingTorrentPreview.value = null
    val destDir = resolveSubfolderDestination(destinationSubfolder)
    viewModelScope.launch {
      coordinator.enqueueTorrentFromBytes(
        bytes = preview.rawBytes,
        selectedFileIndices = selectedFileIndices,
        destinationDir = destDir,
        customName = customName
      )
    }
  }

  fun dismissTorrentPreview() {
    _pendingTorrentPreview.value = null
  }

  fun previewMagnet(uri: String) {
    val cleanUri = uri.trim()
    val parsed = TorrentSecurityUtils.parseMagnetUri(cleanUri)
    if (parsed == null) {
      _settingsStatusMessage.value = "Invalid magnet link"
      return
    }
    viewModelScope.launch {
      val settings = repository.getSettings()
      if (settings.duplicateUrlWarning) {
        val existing = repository.getActiveDownloadByInfoHash(parsed.infoHash)
          ?: repository.getActiveDownloadByUrl(cleanUri)
        if (existing != null) {
          _pendingDuplicateAdd.value = cleanUri to parsed.displayName
          return@launch
        }
      }
      _pendingMagnetPreview.value = PendingMagnetPreview(
        uri = cleanUri,
        info = parsed,
        defaultDirectory = app.downloadDirectoryFile.absolutePath
      )
    }
  }

  fun confirmMagnetPreviewDownload(
    destinationSubfolder: String = "",
    customName: String = ""
  ) {
    val preview = _pendingMagnetPreview.value ?: return
    _pendingMagnetPreview.value = null
    val destDir = resolveSubfolderDestination(destinationSubfolder)
    viewModelScope.launch {
      coordinator.enqueueMagnet(
        magnetUri = preview.uri,
        customName = customName,
        destinationDir = destDir
      )
    }
  }

  fun dismissMagnetPreview() {
    _pendingMagnetPreview.value = null
  }

  private fun resolveSubfolderDestination(subfolder: String): File {
    val base = app.downloadDirectoryFile
    val cleanSub = subfolder.trim()
    if (cleanSub.isBlank()) return base
    val safePath = TorrentSecurityUtils.sanitizeRelativeTorrentPath(cleanSub)
    val target = File(base, safePath)
    return if (TorrentSecurityUtils.isWithinDirectory(base, safePath)) target else base
  }

  private fun readBoundedSafUri(uri: Uri): ByteArray? {
    return try {
      app.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16384)
        var total = 0
        while (true) {
          val read = input.read(buf)
          if (read <= 0) break
          total += read
          if (total > TorrentSecurityUtils.MAX_TORRENT_FILE_BYTES) {
            return null
          }
          out.write(buf, 0, read)
        }
        out.toByteArray().takeIf { it.isNotEmpty() }
      }
    } catch (_: Throwable) {
      null
    }
  }

  fun confirmDuplicateAdd() {
    val pending = _pendingDuplicateAdd.value ?: return
    _pendingDuplicateAdd.value = null
    if (TorrentSecurityUtils.isMagnetUri(pending.first)) {
      coordinator.enqueueMagnet(pending.first, forceDuplicate = true)
    } else {
      coordinator.enqueueDownload(pending.first, pending.second)
    }
  }

  fun dismissDuplicateAdd() {
    _pendingDuplicateAdd.value = null
  }

  fun pauseResumeDownload(id: Long, currentStatus: DownloadStatus) {
    if (currentStatus == DownloadStatus.DOWNLOADING ||
      currentStatus == DownloadStatus.INITIALIZING ||
      currentStatus == DownloadStatus.RETRYING
    ) {
      coordinator.pauseTask(id)
    } else {
      coordinator.resumeTask(id)
    }
  }

  fun startSeeding(id: Long) {
    coordinator.startSeeding(id)
  }

  fun stopSeeding(id: Long) {
    coordinator.stopSeeding(id)
  }

  fun updateTorrentFilePriority(taskId: Long, fileIndex: Int, priority: Int) {
    coordinator.updateTorrentFilePriority(taskId, fileIndex, priority)
  }

  fun setTorrentDownloadLimit(taskId: Long, limitBps: Int) {
    coordinator.setTorrentDownloadLimit(taskId, limitBps)
  }

  fun setTorrentUploadLimit(taskId: Long, limitBps: Int) {
    coordinator.setTorrentUploadLimit(taskId, limitBps)
  }

  fun setSequentialDownload(taskId: Long, enabled: Boolean) {
    coordinator.setSequentialDownload(taskId, enabled)
  }

  fun forceReannounce(taskId: Long) {
    coordinator.forceReannounce(taskId)
  }

  fun updateTorrentSeedingPolicies(
    taskId: Long,
    stopRatio: Float,
    stopMinutes: Long,
    uploadLimitBps: Int
  ) {
    coordinator.updateSeedingPolicies(taskId, stopRatio, stopMinutes, uploadLimitBps)
  }

  fun verifyTorrentPieces(taskId: Long) {
    coordinator.verifyTorrentPieces(taskId)
  }

  fun requestCancelDownload(id: Long) {
    if (uiState.value.settings.confirmBeforeDelete) {
      _pendingCancelConfirmId.value = id
    } else {
      coordinator.cancelTask(id)
    }
  }

  fun confirmCancelDownload() {
    val id = _pendingCancelConfirmId.value ?: return
    _pendingCancelConfirmId.value = null
    coordinator.cancelTask(id)
  }

  fun dismissCancelConfirm() {
    _pendingCancelConfirmId.value = null
  }

  fun cancelDownload(id: Long) {
    coordinator.cancelTask(id)
  }

  fun deleteDownload(id: Long) {
    coordinator.deleteTask(id)
  }

  fun retryDownload(id: Long) {
    coordinator.retryTask(id)
  }

  fun updateSettings(settings: DownloadSettingsEntity) {
    viewModelScope.launch {
      repository.updateSettings(settings)
      coordinator.onSettingsUpdated()
    }
  }

  fun resetSettings() {
    viewModelScope.launch {
      repository.resetSettings()
      coordinator.onSettingsUpdated()
      _settingsStatusMessage.value = "Settings restored to defaults"
    }
  }

  fun exportSettingsJson(onResult: (String) -> Unit) {
    viewModelScope.launch {
      val json = SettingsValidator.exportToJson(repository.getSettings())
      onResult(json)
    }
  }

  fun importSettingsJson(json: String, onResult: (Boolean) -> Unit = {}) {
    val parsed = SettingsValidator.importFromJson(json)
    if (parsed == null) {
      _settingsStatusMessage.value = "Invalid settings JSON backup"
      onResult(false)
      return
    }
    viewModelScope.launch {
      repository.updateSettings(parsed)
      coordinator.onSettingsUpdated()
      _settingsStatusMessage.value = "Settings imported successfully"
      onResult(true)
    }
  }

  fun setStorageLocation(uri: Uri, displayName: String) {
    viewModelScope.launch {
      SafStorageHelper.takePermission(app, uri)
      val cleanName = displayName.ifBlank { SafStorageHelper.getStorageDisplayName(app, uri.toString()) }
      repository.updateSettingsTransform { current ->
        current.copy(
          storageUri = uri.toString(),
          storageDisplayName = cleanName
        )
      }
      coordinator.onSettingsUpdated()
      _settingsStatusMessage.value = "Storage location updated"
    }
  }

  fun restoreDefaultStorageLocation() {
    viewModelScope.launch {
      repository.updateSettingsTransform { current ->
        current.copy(
          storageUri = "",
          storageDisplayName = ""
        )
      }
      coordinator.onSettingsUpdated()
      _settingsStatusMessage.value = "Storage restored to default app folder"
    }
  }

  fun clearSettingsStatusMessage() {
    _settingsStatusMessage.value = null
  }

  fun refreshCompletedFileAvailability() {
    viewModelScope.launch {
      verifyAndRepairCompletedDownloads()
    }
  }

  suspend fun verifyAndRepairCompletedDownloads() = withContext(Dispatchers.IO) {
    val completedTasks = repository.completedDownloads.first()
    val settings = repository.getSettings()
    val missingIds = LinkedHashSet<Long>()
    for (task in completedTasks) {
      val history = repository.getHistoryForTask(task.id)
      val torrentPaths = if (task.isTorrent) {
        repository.getFilesForTorrent(task.id).filter { it.priority > 0 }.map { it.relativePath }
      } else {
        emptyList()
      }
      when (
        val check = com.example.files.DownloadFileResolver.resolveAndVerifyTask(
          context = app,
          task = task,
          history = history,
          torrentRelativePaths = torrentPaths,
          defaultDownloadDir = app.downloadDirectoryFile,
          defaultStorageTreeUri = settings.storageUri
        )
      ) {
        is com.example.files.AvailabilityCheckResult.Available -> {
          if (check.needsRepair) {
            repairCompletedTaskRecord(task, history, check)
          }
        }
        is com.example.files.AvailabilityCheckResult.Missing -> {
          missingIds.add(task.id)
        }
      }
    }
    _missingFileTaskIds.value = missingIds
  }

  private suspend fun repairCompletedTaskRecord(
    task: DownloadTaskEntity,
    history: DownloadHistoryEntity?,
    available: com.example.files.AvailabilityCheckResult.Available
  ) {
    val target = available.target
    val newFinalUri = target.storageReference
    val newDir = available.repairedDirectory.ifBlank { task.downloadDirectory }
    val newName = target.displayName.ifBlank { task.fileName }
    val newSize = if (target.sizeBytes > 0L) target.sizeBytes else task.fileSize
    val newMime = target.mimeType.ifBlank { task.mimeType }
    if (newFinalUri != task.finalUri || newDir != task.downloadDirectory || newName != task.fileName || newSize != task.fileSize) {
      repository.updateDownload(
        task.copy(
          finalUri = newFinalUri,
          downloadDirectory = newDir,
          fileName = newName,
          fileSize = newSize,
          downloadedBytes = newSize.coerceAtLeast(task.downloadedBytes),
          mimeType = newMime
        )
      )
      if (history != null) {
        repository.updateHistoryForTask(task.id, newName, newFinalUri, newSize)
      }
    }
  }

  fun openFile(context: Context, task: DownloadTaskEntity) {
    viewModelScope.launch {
      val settings = repository.getSettings()
      val history = repository.getHistoryForTask(task.id)
      val torrentPaths = if (task.isTorrent) {
        repository.getFilesForTorrent(task.id).filter { it.priority > 0 }.map { it.relativePath }
      } else emptyList()

      val check = withContext(Dispatchers.IO) {
        com.example.files.DownloadFileResolver.resolveAndVerifyTask(
          context = app,
          task = task,
          history = history,
          torrentRelativePaths = torrentPaths,
          defaultDownloadDir = app.downloadDirectoryFile,
          defaultStorageTreeUri = settings.storageUri
        )
      }

      when (check) {
        is com.example.files.AvailabilityCheckResult.Available -> {
          if (check.needsRepair) {
            withContext(Dispatchers.IO) { repairCompletedTaskRecord(task, history, check) }
          }
          _missingFileTaskIds.update { it - task.id }
          withContext(Dispatchers.Main) {
            FileActionHelper.openResolvedTarget(context, check.target)
          }
        }
        is com.example.files.AvailabilityCheckResult.Missing -> {
          _missingFileTaskIds.update { it + task.id }
          _settingsStatusMessage.value = "File missing: tap Locate File to re-link '${task.fileName}'"
          withContext(Dispatchers.Main) {
            android.widget.Toast.makeText(
              context,
              "File missing on storage. Tap Locate File to re-link.",
              android.widget.Toast.LENGTH_SHORT
            ).show()
          }
        }
      }
    }
  }

  fun shareFile(context: Context, task: DownloadTaskEntity) {
    viewModelScope.launch {
      val settings = repository.getSettings()
      val history = repository.getHistoryForTask(task.id)
      val torrentPaths = if (task.isTorrent) {
        repository.getFilesForTorrent(task.id).filter { it.priority > 0 }.map { it.relativePath }
      } else emptyList()

      val check = withContext(Dispatchers.IO) {
        com.example.files.DownloadFileResolver.resolveAndVerifyTask(
          context = app,
          task = task,
          history = history,
          torrentRelativePaths = torrentPaths,
          defaultDownloadDir = app.downloadDirectoryFile,
          defaultStorageTreeUri = settings.storageUri
        )
      }

      when (check) {
        is com.example.files.AvailabilityCheckResult.Available -> {
          if (check.needsRepair) {
            withContext(Dispatchers.IO) { repairCompletedTaskRecord(task, history, check) }
          }
          _missingFileTaskIds.update { it - task.id }
          withContext(Dispatchers.Main) {
            FileActionHelper.shareResolvedTarget(context, check.target)
          }
        }
        is com.example.files.AvailabilityCheckResult.Missing -> {
          _missingFileTaskIds.update { it + task.id }
          withContext(Dispatchers.Main) {
            android.widget.Toast.makeText(context, "File missing on storage", android.widget.Toast.LENGTH_SHORT).show()
          }
        }
      }
    }
  }

  fun prepareLocateFile(taskId: Long) {
    _pendingLocateTaskId.value = taskId
  }

  fun dismissLocateFile() {
    _pendingLocateTaskId.value = null
  }

  fun onFileLocated(taskId: Long, uri: Uri?) {
    _pendingLocateTaskId.value = null
    if (uri == null) return
    viewModelScope.launch {
      val task = repository.getDownloadById(taskId) ?: return@launch
      withContext(Dispatchers.IO) {
        SafStorageHelper.takePermission(app, uri)
      }
      val verified = withContext(Dispatchers.IO) {
        com.example.files.DownloadFileResolver.verifyContentUri(
          context = app,
          uri = uri,
          fallbackName = task.fileName,
          fallbackMime = task.mimeType,
          expectedSize = 0L,
          strictSizeMatch = false
        )
      }
      if (verified == null) {
        _settingsStatusMessage.value = "Selected file could not be read"
        return@launch
      }
      val finalName = verified.displayName.ifBlank { task.fileName }
      val finalSize = verified.sizeBytes.takeIf { it > 0L } ?: task.fileSize
      val finalUriStr = uri.toString()
      repository.updateDownload(
        task.copy(
          fileName = finalName,
          fileSize = finalSize,
          downloadedBytes = finalSize.coerceAtLeast(task.downloadedBytes),
          mimeType = verified.mimeType.ifBlank { task.mimeType },
          downloadDirectory = finalUriStr,
          finalUri = finalUriStr,
          errorMessage = null
        )
      )
      val existingHistory = repository.getHistoryForTask(task.id)
      if (existingHistory != null) {
        repository.updateHistoryForTask(task.id, finalName, finalUriStr, finalSize)
      }
      _missingFileTaskIds.update { it - task.id }
      _settingsStatusMessage.value = "File linked: $finalName"
    }
  }

  fun promptRenameTask(task: DownloadTaskEntity) {
    _pendingRenameTask.value = task
  }

  fun dismissRenameTask() {
    _pendingRenameTask.value = null
  }

  fun renameTask(taskId: Long, newName: String, onResult: (Boolean, String?) -> Unit) {
    val cleanName = newName.trim()
    if (!FileActionHelper.isValidFilename(cleanName)) {
      onResult(false, "Invalid filename characters")
      return
    }
    viewModelScope.launch {
      val task = repository.getDownloadById(taskId)
      if (task == null) {
        onResult(false, "Task not found")
        return@launch
      }
      if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.INITIALIZING) {
        onResult(false, "Cannot rename an active download")
        return@launch
      }

      val settings = repository.getSettings()
      val history = repository.getHistoryForTask(taskId)
      val torrentPaths = if (task.isTorrent) {
        repository.getFilesForTorrent(taskId).filter { it.priority > 0 }.map { it.relativePath }
      } else emptyList()

      val check = withContext(Dispatchers.IO) {
        com.example.files.DownloadFileResolver.resolveAndVerifyTask(
          context = app,
          task = task,
          history = history,
          torrentRelativePaths = torrentPaths,
          defaultDownloadDir = app.downloadDirectoryFile,
          defaultStorageTreeUri = settings.storageUri
        )
      }

      if (check !is com.example.files.AvailabilityCheckResult.Available) {
        _missingFileTaskIds.update { it + taskId }
        onResult(false, "File missing on storage. Locate the file before renaming.")
        return@launch
      }

      val renameRes = withContext(Dispatchers.IO) {
        com.example.files.DownloadFileResolver.renameResolvedTarget(
          context = app,
          target = check.target,
          requestedName = cleanName,
          conflictPolicy = settings.fileNameConflictPolicy
        )
      }

      when (renameRes) {
        is com.example.files.RenameTargetResult.Success -> {
          val newMime = com.example.files.DownloadFileResolver.inferAccurateMimeType(
            context = app,
            fileName = renameRes.newDisplayName,
            uri = if (renameRes.newFinalUri.startsWith("content://")) Uri.parse(renameRes.newFinalUri) else null,
            fallbackMime = task.mimeType
          )
          repository.updateDownload(
            task.copy(
              fileName = renameRes.newDisplayName,
              finalUri = renameRes.newFinalUri,
              downloadDirectory = renameRes.newDownloadDirectory,
              mimeType = newMime
            )
          )
          if (history != null) {
            repository.updateHistoryForTask(taskId, renameRes.newDisplayName, renameRes.newFinalUri, task.fileSize)
          }
          _pendingRenameTask.value = null
          _missingFileTaskIds.update { it - taskId }
          onResult(true, null)
        }
        is com.example.files.RenameTargetResult.Error -> {
          onResult(false, renameRes.message)
        }
      }
    }
  }

  fun promptRemoveFromList(taskId: Long) {
    _pendingRemoveListId.value = taskId
  }

  fun dismissRemoveFromList() {
    _pendingRemoveListId.value = null
  }

  fun confirmRemoveFromList() {
    val id = _pendingRemoveListId.value ?: return
    _pendingRemoveListId.value = null
    viewModelScope.launch {
      removeTaskFromListKeepingFilesInternal(id)
    }
  }

  private suspend fun removeTaskFromListKeepingFilesInternal(id: Long) {
    val task = repository.getDownloadById(id)
    if (task?.status == DownloadStatus.COMPLETED) {
      coordinator.removeCompletedTaskFromList(id)
    } else {
      coordinator.cancelTask(id)
      repository.deleteTask(id)
    }
    _missingFileTaskIds.update { it - id }
  }

  fun promptDeleteFile(taskId: Long) {
    _pendingDeleteFileId.value = taskId
  }

  fun dismissDeleteFile() {
    _pendingDeleteFileId.value = null
  }

  fun confirmDeleteFile() {
    val id = _pendingDeleteFileId.value ?: return
    _pendingDeleteFileId.value = null
    viewModelScope.launch {
      deleteTaskAndPhysicalFileInternal(id)
    }
  }

  private suspend fun deleteTaskAndPhysicalFileInternal(id: Long) {
    val task = repository.getDownloadById(id) ?: return
    val settings = repository.getSettings()
    val history = repository.getHistoryForTask(id)
    val torrentPaths = if (task.isTorrent) {
      repository.getFilesForTorrent(id).filter { it.priority > 0 }.map { it.relativePath }
    } else emptyList()

    withContext(Dispatchers.IO) {
      val check = com.example.files.DownloadFileResolver.resolveAndVerifyTask(
        context = app,
        task = task,
        history = history,
        torrentRelativePaths = torrentPaths,
        defaultDownloadDir = app.downloadDirectoryFile,
        defaultStorageTreeUri = settings.storageUri
      )
      if (check is com.example.files.AvailabilityCheckResult.Available) {
        com.example.files.DownloadFileResolver.deleteResolvedTarget(app, check.target)
      }
      val segments = repository.getSegmentsForTask(id)
      com.example.files.DownloadFileResolver.cleanupTaskTempArtifacts(task, segments, app.downloadDirectoryFile)
    }
    _missingFileTaskIds.update { it - id }
    coordinator.deleteTask(id, deleteTorrentFiles = true)
  }

  fun toggleTaskSelection(taskId: Long) {
    val current = _selectedTaskIds.value
    _selectedTaskIds.value = if (taskId in current) current - taskId else current + taskId
  }

  fun selectAllTasks(taskIds: List<Long>) {
    _selectedTaskIds.value = taskIds.toSet()
  }

  fun clearTaskSelection() {
    _selectedTaskIds.value = emptySet()
  }

  fun bulkPause(taskIds: List<Long>) {
    clearTaskSelection()
    taskIds.forEach { coordinator.pauseTask(it) }
  }

  fun bulkResume(taskIds: List<Long>) {
    clearTaskSelection()
    taskIds.forEach { coordinator.resumeTask(it) }
  }

  fun bulkCancel(taskIds: List<Long>) {
    clearTaskSelection()
    taskIds.forEach { coordinator.cancelTask(it) }
  }

  fun bulkRetry(taskIds: List<Long>) {
    clearTaskSelection()
    taskIds.forEach { coordinator.retryTask(it) }
  }

  fun bulkRemoveFromList(taskIds: List<Long>) {
    clearTaskSelection()
    viewModelScope.launch {
      taskIds.forEach { id ->
        removeTaskFromListKeepingFilesInternal(id)
      }
    }
  }

  fun bulkDeleteFiles(taskIds: List<Long>) {
    clearTaskSelection()
    viewModelScope.launch {
      taskIds.forEach { id ->
        deleteTaskAndPhysicalFileInternal(id)
      }
    }
  }

  fun promptDeleteHistory(history: DownloadHistoryEntity) {
    _pendingDeleteHistory.value = history
  }

  fun dismissDeleteHistory() {
    _pendingDeleteHistory.value = null
  }

  fun confirmDeleteHistory(deleteFile: Boolean) {
    val history = _pendingDeleteHistory.value ?: return
    _pendingDeleteHistory.value = null
    viewModelScope.launch {
      if (deleteFile) {
        withContext(Dispatchers.IO) {
          val resolved = com.example.files.DownloadFileResolver.resolveHistoryEntry(
            context = app,
            history = history,
            defaultDownloadDir = app.downloadDirectoryFile
          )
          if (resolved != null) {
            com.example.files.DownloadFileResolver.deleteResolvedTarget(app, resolved)
          }
        }
      }
      repository.deleteHistoryById(history.id)
    }
  }

  fun openHistoryFile(context: Context, history: DownloadHistoryEntity) {
    viewModelScope.launch {
      val resolved = withContext(Dispatchers.IO) {
        com.example.files.DownloadFileResolver.resolveHistoryEntry(
          context = app,
          history = history,
          defaultDownloadDir = app.downloadDirectoryFile
        )
      }
      withContext(Dispatchers.Main) {
        if (resolved == null) {
          android.widget.Toast.makeText(context, "File missing on storage", android.widget.Toast.LENGTH_SHORT).show()
        } else {
          FileActionHelper.openResolvedTarget(context, resolved)
        }
      }
    }
  }

  fun shareHistoryFile(context: Context, history: DownloadHistoryEntity) {
    viewModelScope.launch {
      val resolved = withContext(Dispatchers.IO) {
        com.example.files.DownloadFileResolver.resolveHistoryEntry(
          context = app,
          history = history,
          defaultDownloadDir = app.downloadDirectoryFile
        )
      }
      withContext(Dispatchers.Main) {
        if (resolved == null) {
          android.widget.Toast.makeText(context, "File missing on storage", android.widget.Toast.LENGTH_SHORT).show()
        } else {
          FileActionHelper.shareResolvedTarget(context, resolved)
        }
      }
    }
  }
}
