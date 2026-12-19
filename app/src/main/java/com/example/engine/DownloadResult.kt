package com.example.engine

import com.example.data.entity.DownloadHistoryEntity

sealed class DownloadResult {
  data class Success(
    val filePath: String,
    val fileSize: Long,
    val history: DownloadHistoryEntity,
    val sha256: String? = null
  ) : DownloadResult()

  data class Paused(
    val downloadedBytes: Long,
    val message: String? = null
  ) : DownloadResult()

  data class Error(
    val message: String,
    val exception: Throwable? = null,
    val recoverable: Boolean = true
  ) : DownloadResult()

  data class Cancelled(
    val downloadedBytes: Long
  ) : DownloadResult()
}

data class DownloadProgress(
  val downloadedBytes: Long,
  val totalBytes: Long,
  val speedBps: Long,
  val activeConnections: Int,
  val etaSeconds: Long?,
  val statusMessage: String? = null
)
