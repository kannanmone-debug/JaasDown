package com.example.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.entity.DownloadHistoryEntity
import com.example.data.entity.DownloadSegmentEntity
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

  @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC")
  fun observeAllDownloads(): Flow<List<DownloadTaskEntity>>

  @Query("SELECT * FROM download_tasks WHERE status IN ('QUEUED', 'INITIALIZING', 'DOWNLOADING', 'PAUSED', 'RETRYING') ORDER BY createdAt DESC")
  fun observeActiveDownloads(): Flow<List<DownloadTaskEntity>>

  @Query("SELECT * FROM download_tasks WHERE status = 'COMPLETED' ORDER BY updatedAt DESC")
  fun observeCompletedDownloads(): Flow<List<DownloadTaskEntity>>

  @Query("SELECT * FROM download_tasks WHERE status = 'FAILED' ORDER BY updatedAt DESC")
  fun observeFailedDownloads(): Flow<List<DownloadTaskEntity>>

  @Query("SELECT * FROM download_tasks WHERE fileName LIKE '%' || :query || '%' OR url LIKE '%' || :query || '%' ORDER BY createdAt DESC")
  fun searchDownloads(query: String): Flow<List<DownloadTaskEntity>>

  @Query("SELECT * FROM download_tasks WHERE id = :id")
  suspend fun getDownloadById(id: Long): DownloadTaskEntity?

  @Query("SELECT * FROM download_tasks WHERE id = :id")
  fun observeDownloadById(id: Long): Flow<DownloadTaskEntity?>

  @Query("SELECT * FROM download_tasks WHERE url = :url LIMIT 1")
  suspend fun getDownloadByUrl(url: String): DownloadTaskEntity?

  @Query("SELECT * FROM download_tasks WHERE url = :url AND status IN ('QUEUED', 'INITIALIZING', 'DOWNLOADING', 'PAUSED', 'RETRYING') LIMIT 1")
  suspend fun getActiveDownloadByUrl(url: String): DownloadTaskEntity?

  @Query("SELECT * FROM download_tasks WHERE infoHash = :infoHash AND infoHash != '' AND status != 'CANCELLED' LIMIT 1")
  suspend fun getActiveDownloadByInfoHash(infoHash: String): DownloadTaskEntity?

  @Query("SELECT * FROM download_tasks WHERE status IN ('DOWNLOADING', 'INITIALIZING', 'RETRYING') OR (taskType IN ('TORRENT_FILE', 'MAGNET') AND isSeeding = 1)")
  suspend fun getInterruptedDownloads(): List<DownloadTaskEntity>

  @Query("SELECT * FROM download_tasks WHERE taskType IN ('TORRENT_FILE', 'MAGNET') AND isSeeding = 1 AND status = 'COMPLETED'")
  suspend fun getActiveSeedingTorrents(): List<DownloadTaskEntity>

  @Query("SELECT * FROM download_tasks WHERE status IN ('QUEUED', 'RETRYING') ORDER BY priority DESC, createdAt ASC")
  suspend fun getPendingTasksOrdered(): List<DownloadTaskEntity>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertDownload(task: DownloadTaskEntity): Long

  @Update
  suspend fun updateDownload(task: DownloadTaskEntity)

  @Query("DELETE FROM download_tasks WHERE id = :id")
  suspend fun deleteDownloadById(id: Long)

  @Query("UPDATE download_tasks SET status = :status, downloadedBytes = :downloadedBytes, updatedAt = :updatedAt WHERE id = :id")
  suspend fun updateProgress(id: Long, status: DownloadStatus, downloadedBytes: Long, updatedAt: Long)

  @Query("UPDATE download_tasks SET status = :status, isPaused = :isPaused, updatedAt = :timestamp WHERE id = :id")
  suspend fun updateStatusAndPaused(id: Long, status: DownloadStatus, isPaused: Boolean, timestamp: Long)

  @Query("UPDATE download_tasks SET status = :status, updatedAt = :timestamp WHERE id = :id")
  suspend fun updateStatus(id: Long, status: DownloadStatus, timestamp: Long)

  @Query(
    "UPDATE download_tasks SET fileName = :fileName, fileSize = :fileSize, downloadedBytes = :downloadedBytes, " +
      "downloadDirectory = :downloadDirectory, finalUri = :finalUri, status = :status, " +
      "isPaused = 0, errorMessage = NULL, updatedAt = :timestamp WHERE id = :id"
  )
  suspend fun markCompletedFields(
    id: Long,
    fileName: String,
    fileSize: Long,
    downloadedBytes: Long,
    downloadDirectory: String,
    finalUri: String,
    status: DownloadStatus,
    timestamp: Long
  )

  // Segments
  @Query("SELECT * FROM download_segments WHERE downloadTaskId = :taskId ORDER BY segmentIndex ASC")
  suspend fun getSegmentsForTask(taskId: Long): List<DownloadSegmentEntity>

  @Query("SELECT * FROM download_segments WHERE downloadTaskId = :taskId ORDER BY segmentIndex ASC")
  fun observeSegmentsForTask(taskId: Long): Flow<List<DownloadSegmentEntity>>

  @Query("SELECT * FROM download_segments ORDER BY downloadTaskId ASC, segmentIndex ASC")
  fun observeAllSegments(): Flow<List<DownloadSegmentEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSegments(segments: List<DownloadSegmentEntity>)

  @Update
  suspend fun updateSegment(segment: DownloadSegmentEntity)

  @Query("UPDATE download_segments SET downloadedBytes = :downloadedBytes, status = :status WHERE id = :segmentId")
  suspend fun updateSegmentProgress(segmentId: Long, downloadedBytes: Long, status: String)

  @Query("DELETE FROM download_segments WHERE downloadTaskId = :taskId")
  suspend fun deleteSegmentsForTask(taskId: Long)

  @Transaction
  suspend fun replaceSegmentsForTask(taskId: Long, segments: List<DownloadSegmentEntity>) {
    deleteSegmentsForTask(taskId)
    if (segments.isNotEmpty()) {
      insertSegments(segments)
    }
  }

  // History
  @Query("SELECT * FROM download_history ORDER BY completedAt DESC")
  fun observeHistory(): Flow<List<DownloadHistoryEntity>>

  @Query("SELECT * FROM download_history WHERE downloadTaskId = :taskId ORDER BY completedAt DESC LIMIT 1")
  suspend fun getHistoryForTask(taskId: Long): DownloadHistoryEntity?

  @Query("UPDATE download_history SET fileName = :fileName, filePath = :filePath, fileSize = :fileSize WHERE downloadTaskId = :taskId")
  suspend fun updateHistoryForTask(taskId: Long, fileName: String, filePath: String, fileSize: Long)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHistory(history: DownloadHistoryEntity)

  @Query("DELETE FROM download_history WHERE id = :historyId")
  suspend fun deleteHistoryById(historyId: Long)

  // Settings
  @Query("SELECT * FROM download_settings WHERE id = 1")
  fun observeSettings(): Flow<DownloadSettingsEntity?>

  @Query("SELECT * FROM download_settings WHERE id = 1")
  suspend fun getSettings(): DownloadSettingsEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun saveSettings(settings: DownloadSettingsEntity)

  @Query("SELECT SUM(downloadedBytes) FROM download_tasks")
  fun observeTotalDownloadedBytes(): Flow<Long?>

  @Transaction
  suspend fun completeDownloadTransaction(
    taskId: Long,
    history: DownloadHistoryEntity,
    timestamp: Long,
    downloadDirectory: String? = null
  ) {
    val resolvedFinalUri = history.filePath
    val resolvedDir = downloadDirectory ?: if (resolvedFinalUri.startsWith("content://")) {
      resolvedFinalUri
    } else {
      java.io.File(resolvedFinalUri).parent.orEmpty()
    }
    markCompletedFields(
      id = taskId,
      fileName = history.fileName,
      fileSize = history.fileSize,
      downloadedBytes = history.fileSize,
      downloadDirectory = resolvedDir,
      finalUri = resolvedFinalUri,
      status = DownloadStatus.COMPLETED,
      timestamp = timestamp
    )
    insertHistory(history)
    deleteSegmentsForTask(taskId)
  }
}
