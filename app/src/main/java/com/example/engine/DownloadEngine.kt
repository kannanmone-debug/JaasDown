package com.example.engine

import com.example.data.entity.DownloadTaskEntity
import com.example.data.repository.DownloadRepository
import java.io.File

data class TransientRequestHeaders(
  val cookie: String? = null,
  val userAgent: String? = null,
  val referer: String? = null
)

interface DownloadEngine {
  suspend fun download(
    task: DownloadTaskEntity,
    destinationDir: File,
    onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedBps: Long) -> Unit
  ): DownloadResult

  suspend fun downloadWithSegments(
    task: DownloadTaskEntity,
    destinationDir: File,
    repository: DownloadRepository?,
    onProgress: suspend (DownloadProgress) -> Unit
  ): DownloadResult {
    return download(task, destinationDir) { downloaded, total, speed ->
      val eta = if (speed > 0 && total > downloaded) (total - downloaded) / speed else null
      onProgress(
        DownloadProgress(
          downloadedBytes = downloaded,
          totalBytes = total,
          speedBps = speed,
          activeConnections = 1,
          etaSeconds = eta
        )
      )
    }
  }

  suspend fun downloadWithSegments(
    task: DownloadTaskEntity,
    destinationDir: File,
    repository: DownloadRepository?,
    transientHeaders: TransientRequestHeaders?,
    onProgress: suspend (DownloadProgress) -> Unit
  ): DownloadResult {
    return downloadWithSegments(task, destinationDir, repository, onProgress)
  }
}
