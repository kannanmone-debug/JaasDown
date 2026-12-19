package com.example.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.DownloadStatus

@Entity(
  tableName = "download_tasks",
  indices = [
    Index(value = ["status", "priority", "createdAt"]),
    Index(value = ["url"]),
    Index(value = ["infoHash"])
  ]
)
data class DownloadTaskEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val url: String,
  val fileName: String,
  val mimeType: String = "",
  val fileSize: Long = 0L,
  val downloadedBytes: Long = 0L,
  val status: DownloadStatus = DownloadStatus.QUEUED,
  val downloadDirectory: String = "",
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
  val etag: String? = null,
  val lastModified: String? = null,
  val supportsResume: Boolean = true,
  val supportsMultiConnection: Boolean = true,
  val connectionCount: Int = 4,
  val errorMessage: String? = null,
  val priority: Int = 0,
  val isPaused: Boolean = false,
  // Phase 8.5 BitTorrent & Seeding extensions (MIGRATION_3_4 preserves existing HTTP rows)
  val taskType: String = TYPE_HTTP,
  val infoHash: String = "",
  val torrentSourcePath: String = "",
  val fastResumePath: String = "",
  val uploadBytes: Long = 0L,
  val seedingDurationSeconds: Long = 0L,
  val isSeeding: Boolean = false,
  val autoSeedEnabled: Boolean = true,
  val stopRatio: Float = 0f,
  val stopSeedingMinutes: Long = 0L,
  val uploadLimitBps: Int = 0,
  // Authoritative verified final file path or content:// URI (MIGRATION_7_8)
  val finalUri: String = ""
) {
  val isTorrent: Boolean
    get() = taskType == TYPE_TORRENT_FILE || taskType == TYPE_MAGNET

  val seedingRatio: Float
    get() = if (fileSize > 0L) uploadBytes.toFloat() / fileSize.toFloat() else 0f

  companion object {
    const val TYPE_HTTP = "HTTP"
    const val TYPE_TORRENT_FILE = "TORRENT_FILE"
    const val TYPE_MAGNET = "MAGNET"
  }
}
