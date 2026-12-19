package com.example.data.repository

import com.example.data.dao.DownloadDao
import com.example.data.dao.TorrentDao
import com.example.data.entity.DownloadHistoryEntity
import com.example.data.entity.DownloadSegmentEntity
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.entity.TorrentFileEntity
import com.example.data.model.DownloadStatus
import com.example.data.settings.SettingsValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DownloadRepository(
  private val dao: DownloadDao,
  private val torrentDao: TorrentDao? = null
) {

  private val settingsMutex = Mutex()

  val allDownloads: Flow<List<DownloadTaskEntity>> = dao.observeAllDownloads()
  val activeDownloads: Flow<List<DownloadTaskEntity>> = dao.observeActiveDownloads()
  val completedDownloads: Flow<List<DownloadTaskEntity>> = dao.observeCompletedDownloads()
  val downloadHistory: Flow<List<DownloadHistoryEntity>> = dao.observeHistory()
  val failedDownloads: Flow<List<DownloadTaskEntity>> = dao.observeFailedDownloads()
  val totalDownloadedBytes: Flow<Long?> = dao.observeTotalDownloadedBytes()
  val allSegments: Flow<List<DownloadSegmentEntity>> = dao.observeAllSegments()
  val allTorrentFiles: Flow<List<TorrentFileEntity>> =
    torrentDao?.observeAllTorrentFiles() ?: flowOf(emptyList())
  val settings: Flow<DownloadSettingsEntity?> = dao.observeSettings()

  suspend fun addDownload(
    url: String,
    fileName: String,
    mimeType: String = "",
    connectionCount: Int = 4,
    priority: Int = 0,
    initialPaused: Boolean = false
  ): Long {
    val existingActive = dao.getActiveDownloadByUrl(url)
    if (existingActive != null) {
      return existingActive.id
    }
    val validConnections = sanitizeConnectionCount(connectionCount)
    val task = DownloadTaskEntity(
      url = url,
      fileName = fileName.ifBlank { url.substringAfterLast('/').ifBlank { "Download_File" } },
      mimeType = mimeType,
      status = if (initialPaused) DownloadStatus.PAUSED else DownloadStatus.QUEUED,
      isPaused = initialPaused,
      priority = priority.coerceIn(-1, 1),
      connectionCount = validConnections
    )
    return dao.insertDownload(task)
  }

  suspend fun addTorrentDownload(
    urlOrMagnet: String,
    fileName: String,
    infoHash: String,
    taskType: String,
    fileSize: Long,
    downloadDirectory: String,
    torrentSourcePath: String,
    fastResumePath: String,
    autoSeedEnabled: Boolean,
    stopRatio: Float,
    stopSeedingMinutes: Long,
    uploadLimitBps: Int,
    priority: Int = 0,
    initialPaused: Boolean = false
  ): Long {
    val cleanHash = infoHash.lowercase().trim()
    if (cleanHash.isNotEmpty()) {
      dao.getActiveDownloadByInfoHash(cleanHash)?.let { return it.id }
    }
    dao.getActiveDownloadByUrl(urlOrMagnet)?.let { return it.id }

    val task = DownloadTaskEntity(
      url = urlOrMagnet,
      fileName = fileName.ifBlank { if (cleanHash.isNotEmpty()) "Torrent_${cleanHash.take(8)}" else "Torrent_Download" },
      mimeType = "application/x-bittorrent",
      fileSize = fileSize.coerceAtLeast(0L),
      status = if (initialPaused) DownloadStatus.PAUSED else DownloadStatus.QUEUED,
      downloadDirectory = downloadDirectory,
      supportsResume = true,
      supportsMultiConnection = true,
      connectionCount = 1,
      priority = priority.coerceIn(-1, 1),
      isPaused = initialPaused,
      taskType = taskType,
      infoHash = cleanHash,
      torrentSourcePath = torrentSourcePath,
      fastResumePath = fastResumePath,
      autoSeedEnabled = autoSeedEnabled,
      stopRatio = stopRatio.coerceAtLeast(0f),
      stopSeedingMinutes = stopSeedingMinutes.coerceAtLeast(0L),
      uploadLimitBps = uploadLimitBps.coerceAtLeast(0)
    )
    return dao.insertDownload(task)
  }

  suspend fun getDownloadById(id: Long): DownloadTaskEntity? = dao.getDownloadById(id)

  fun observeDownloadById(id: Long): Flow<DownloadTaskEntity?> = dao.observeDownloadById(id)

  suspend fun getDownloadByUrl(url: String): DownloadTaskEntity? = dao.getDownloadByUrl(url)

  suspend fun getActiveDownloadByUrl(url: String): DownloadTaskEntity? =
    dao.getActiveDownloadByUrl(url)

  suspend fun getActiveDownloadByInfoHash(infoHash: String): DownloadTaskEntity? =
    if (infoHash.isBlank()) null else dao.getActiveDownloadByInfoHash(infoHash.lowercase().trim())

  suspend fun getActiveSeedingTorrents(): List<DownloadTaskEntity> =
    dao.getActiveSeedingTorrents()

  suspend fun updateDownload(task: DownloadTaskEntity) {
    dao.updateDownload(task.copy(updatedAt = System.currentTimeMillis()))
  }

  suspend fun pauseTask(id: Long) {
    dao.updateStatusAndPaused(id, DownloadStatus.PAUSED, true, System.currentTimeMillis())
  }

  suspend fun resumeTask(id: Long) {
    dao.updateStatusAndPaused(id, DownloadStatus.DOWNLOADING, false, System.currentTimeMillis())
  }

  suspend fun cancelTask(id: Long) {
    dao.updateStatusAndPaused(id, DownloadStatus.CANCELLED, false, System.currentTimeMillis())
    dao.deleteSegmentsForTask(id)
    torrentDao?.deleteFilesForTask(id)
  }

  suspend fun retryTask(id: Long) {
    dao.updateStatusAndPaused(id, DownloadStatus.RETRYING, false, System.currentTimeMillis())
  }

  suspend fun deleteTask(id: Long) {
    dao.deleteSegmentsForTask(id)
    torrentDao?.deleteFilesForTask(id)
    dao.deleteDownloadById(id)
  }

  suspend fun updateProgress(id: Long, status: DownloadStatus, downloadedBytes: Long) {
    dao.updateProgress(id, status, downloadedBytes, System.currentTimeMillis())
  }

  suspend fun getSegmentsForTask(taskId: Long): List<DownloadSegmentEntity> =
    dao.getSegmentsForTask(taskId)

  fun observeSegmentsForTask(taskId: Long): Flow<List<DownloadSegmentEntity>> =
    dao.observeSegmentsForTask(taskId)

  suspend fun replaceSegmentsForTask(taskId: Long, segments: List<DownloadSegmentEntity>) {
    dao.replaceSegmentsForTask(taskId, segments)
  }

  suspend fun updateSegmentProgress(segmentId: Long, downloadedBytes: Long, status: String) {
    dao.updateSegmentProgress(segmentId, downloadedBytes, status)
  }

  // Torrent per-file metadata & priorities
  suspend fun getFilesForTorrent(taskId: Long): List<TorrentFileEntity> =
    torrentDao?.getFilesForTask(taskId).orEmpty()

  fun observeFilesForTorrent(taskId: Long): Flow<List<TorrentFileEntity>> =
    torrentDao?.observeFilesForTask(taskId) ?: flowOf(emptyList())

  suspend fun replaceTorrentFiles(taskId: Long, files: List<TorrentFileEntity>) {
    torrentDao?.replaceFilesForTask(taskId, files)
  }

  suspend fun updateTorrentFilePriority(taskId: Long, fileIndex: Int, priority: Int) {
    torrentDao?.updateFilePriority(taskId, fileIndex, priority.coerceIn(0, 7))
  }

  suspend fun updateTorrentFileProgress(taskId: Long, fileIndex: Int, downloadedBytes: Long) {
    torrentDao?.updateFileProgress(taskId, fileIndex, downloadedBytes.coerceAtLeast(0L))
  }

  suspend fun completeDownload(
    taskId: Long,
    history: DownloadHistoryEntity,
    downloadDirectory: String? = null
  ) {
    dao.completeDownloadTransaction(taskId, history, System.currentTimeMillis(), downloadDirectory)
  }

  suspend fun getHistoryForTask(taskId: Long): DownloadHistoryEntity? =
    dao.getHistoryForTask(taskId)

  suspend fun updateHistoryForTask(taskId: Long, fileName: String, filePath: String, fileSize: Long) {
    dao.updateHistoryForTask(taskId, fileName, filePath, fileSize)
  }

  suspend fun deleteHistoryById(historyId: Long) {
    dao.deleteHistoryById(historyId)
  }

  suspend fun getInterruptedDownloads(): List<DownloadTaskEntity> =
    dao.getInterruptedDownloads()

  suspend fun getPendingTasksOrdered(): List<DownloadTaskEntity> =
    dao.getPendingTasksOrdered()

  suspend fun getSettings(): DownloadSettingsEntity =
    SettingsValidator.validate(dao.getSettings() ?: DownloadSettingsEntity())

  suspend fun updateSettings(settings: DownloadSettingsEntity) {
    settingsMutex.withLock {
      dao.saveSettings(SettingsValidator.validate(settings))
    }
  }

  suspend fun updateSettingsTransform(
    transform: (DownloadSettingsEntity) -> DownloadSettingsEntity
  ): DownloadSettingsEntity {
    return settingsMutex.withLock {
      val current = SettingsValidator.validate(dao.getSettings() ?: DownloadSettingsEntity())
      val updated = SettingsValidator.validate(transform(current))
      dao.saveSettings(updated)
      updated
    }
  }

  suspend fun resetSettings(): DownloadSettingsEntity {
    return settingsMutex.withLock {
      val defaults = DownloadSettingsEntity()
      dao.saveSettings(defaults)
      defaults
    }
  }

  fun searchDownloads(query: String): Flow<List<DownloadTaskEntity>> =
    dao.searchDownloads(query)

  companion object {
    val ALLOWED_CONNECTION_COUNTS = listOf(1, 2, 4, 8, 16, 32)

    fun sanitizeConnectionCount(count: Int): Int {
      return ALLOWED_CONNECTION_COUNTS.minByOrNull { kotlin.math.abs(it - count) } ?: 4
    }
  }
}
