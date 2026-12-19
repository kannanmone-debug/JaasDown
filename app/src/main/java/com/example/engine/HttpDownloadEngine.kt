package com.example.engine

import android.util.Log
import com.example.data.entity.DownloadHistoryEntity
import com.example.data.entity.DownloadSegmentEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import com.example.data.repository.DownloadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

class HttpDownloadEngine(
  private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(30, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .dispatcher(okhttp3.Dispatcher().apply {
      maxRequests = 128
      maxRequestsPerHost = 64
    })
    .connectionPool(okhttp3.ConnectionPool(64, 5, TimeUnit.MINUTES))
    .build(),
  private val minSegmentBytes: Long = 256L,
  private val maxSegmentRetries: Int = 3,
  val bandwidthLimiter: GlobalBandwidthLimiter = GlobalBandwidthLimiter()
) : DownloadEngine {

  override suspend fun download(
    task: DownloadTaskEntity,
    destinationDir: File,
    onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedBps: Long) -> Unit
  ): DownloadResult {
    return downloadWithSegments(task, destinationDir, null) { progress ->
      onProgress(progress.downloadedBytes, progress.totalBytes, progress.speedBps)
    }
  }

  override suspend fun downloadWithSegments(
    task: DownloadTaskEntity,
    destinationDir: File,
    repository: DownloadRepository?,
    onProgress: suspend (DownloadProgress) -> Unit
  ): DownloadResult {
    return downloadWithSegments(task, destinationDir, repository, null, onProgress)
  }

  override suspend fun downloadWithSegments(
    task: DownloadTaskEntity,
    destinationDir: File,
    repository: DownloadRepository?,
    transientHeaders: TransientRequestHeaders?,
    onProgress: suspend (DownloadProgress) -> Unit
  ): DownloadResult {
    return executeDownload(task, destinationDir, repository, transientHeaders, onProgress, restartAttempt = 0)
  }

  private suspend fun executeDownload(
    task: DownloadTaskEntity,
    destinationDir: File,
    repository: DownloadRepository?,
    transientHeaders: TransientRequestHeaders?,
    onProgress: suspend (DownloadProgress) -> Unit,
    restartAttempt: Int
  ): DownloadResult {
    val startTime = System.currentTimeMillis()
    val parsedUrl = task.url.toHttpUrlOrNull()
    if (parsedUrl == null || (parsedUrl.scheme != "http" && parsedUrl.scheme != "https")) {
      return DownloadResult.Error(
        message = "Invalid URL: ${task.url}",
        exception = DownloadException.InvalidUrlException("Unsupported or malformed URL: ${task.url}"),
        recoverable = false
      )
    }

    if (!destinationDir.exists()) {
      destinationDir.mkdirs()
    }

    val requestedConnections = SegmentManager.normalizeConnectionCount(task.connectionCount)
    val existingSegments = repository?.getSegmentsForTask(task.id).orEmpty()

    val effectiveClient = buildClientForHeaders(parsedUrl.host, transientHeaders)

    try {
      // Case 1: Resuming existing multi-connection download
      if (existingSegments.isNotEmpty() && task.fileSize > 0L && task.supportsMultiConnection) {
        return resumeMultiConnection(
          task = task,
          existingSegments = existingSegments,
          destinationDir = destinationDir,
          repository = repository,
          transientHeaders = transientHeaders,
          requestClient = effectiveClient,
          startTime = startTime,
          onProgress = onProgress,
          restartAttempt = restartAttempt
        )
      }

      // Case 2: Explicit 1-connection download (no range probe needed unless resuming)
      if (requestedConnections <= 1) {
        val sanitized = FileMerger.sanitizeFileName(
          task.fileName.ifBlank { parsedUrl.pathSegments.lastOrNull().orEmpty().ifBlank { "downloaded_file" } }
        )
        val singleTemp = File(destinationDir, "${sanitized}_${task.id}.tmp")
        val existingBytes = if (task.supportsResume && singleTemp.exists()) singleTemp.length() else 0L
        return downloadSingleConnection(
          task = task,
          destinationDir = destinationDir,
          repository = repository,
          transientHeaders = transientHeaders,
          requestClient = effectiveClient,
          startTime = startTime,
          resumeFromByte = existingBytes,
          preOpenedResponse = null,
          onProgress = onProgress
        )
      }

      // Case 3: Multi-connection requested — probe actual Range support with GET Range: bytes=0-0
      val probeRequest = applyTransientHeaders(
        Request.Builder()
          .url(parsedUrl)
          .header("Range", "bytes=0-0"),
        transientHeaders
      ).build()

      val probeCall = effectiveClient.newCall(probeRequest)
      val probeResponse = executeCallCancellable(probeCall)

      // Handle non-2xx HTTP errors directly
      if (!probeResponse.isSuccessful && probeResponse.code != 416) {
        val code = probeResponse.code
        probeResponse.close()
        return DownloadResult.Error(
          message = "HTTP Error: $code (${getHttpErrorMessage(code)})",
          exception = DownloadException.HttpErrorException(code, getHttpErrorMessage(code)),
          recoverable = code == 429 || code >= 500
        )
      }

      // If server returned 416 on bytes=0-0 (e.g. empty file or rejects byte 0), fallback to plain GET
      if (probeResponse.code == 416) {
        probeResponse.close()
        return downloadSingleConnection(
          task = task,
          destinationDir = destinationDir,
          repository = repository,
          transientHeaders = transientHeaders,
          requestClient = effectiveClient,
          startTime = startTime,
          resumeFromByte = 0L,
          preOpenedResponse = null,
          onProgress = onProgress
        )
      }

      // If server ignored Range and returned 200 OK, stream THIS response directly in single-connection mode!
      if (probeResponse.code == 200) {
        val updatedTask = task.copy(supportsResume = false, supportsMultiConnection = false, connectionCount = 1)
        repository?.updateDownload(updatedTask)
        return downloadSingleConnection(
          task = updatedTask,
          destinationDir = destinationDir,
          repository = repository,
          transientHeaders = transientHeaders,
          requestClient = effectiveClient,
          startTime = startTime,
          resumeFromByte = 0L,
          preOpenedResponse = probeResponse,
          onProgress = onProgress
        )
      }

      // Probe returned 206 Partial Content — validate Content-Range and actual 1-byte body
      val contentRange = SegmentManager.parseContentRange(probeResponse.header("Content-Range"))
      val totalBytes = contentRange?.totalBytes ?: -1L
      val etag = probeResponse.header("ETag")
      val lastModified = probeResponse.header("Last-Modified")
      val contentType = probeResponse.header("Content-Type") ?: task.mimeType
      val disposition = probeResponse.header("Content-Disposition")
      val probeBytesRead = try {
        probeResponse.body?.byteStream()?.use { it.readBytes().size } ?: 0
      } finally {
        probeResponse.close()
      }

      val isRangeTrulyValid = contentRange != null &&
        contentRange.startByte == 0L &&
        contentRange.endByte == 0L &&
        totalBytes > 0L &&
        probeBytesRead == 1

      if (!isRangeTrulyValid || totalBytes < minSegmentBytes * 2) {
        val updatedTask = task.copy(
          supportsResume = isRangeTrulyValid,
          supportsMultiConnection = false,
          connectionCount = 1
        )
        repository?.updateDownload(updatedTask)
        return downloadSingleConnection(
          task = updatedTask,
          destinationDir = destinationDir,
          repository = repository,
          transientHeaders = transientHeaders,
          requestClient = effectiveClient,
          startTime = startTime,
          resumeFromByte = 0L,
          preOpenedResponse = null,
          onProgress = onProgress
        )
      }

      if (!FileMerger.hasSufficientStorage(destinationDir, totalBytes)) {
        return DownloadResult.Error(
          message = "Insufficient storage space for ${totalBytes} bytes",
          exception = DownloadException.InsufficientStorageException("Insufficient disk space"),
          recoverable = false
        )
      }

      val resolvedName = extractFileNameFromDisposition(disposition)
        ?: task.fileName.ifBlank { parsedUrl.pathSegments.lastOrNull().orEmpty().ifBlank { "downloaded_file" } }
      val sanitizedName = FileMerger.sanitizeFileName(resolvedName)

      val segments = SegmentManager.calculateSegments(
        taskId = task.id,
        totalBytes = totalBytes,
        connectionCount = requestedConnections,
        tempDir = destinationDir,
        filePrefix = sanitizedName,
        minSegmentBytes = minSegmentBytes
      )

      if (!SegmentManager.validateSegments(segments, totalBytes)) {
        return DownloadResult.Error("Failed to compute valid byte segments")
      }

      val updatedTask = task.copy(
        fileName = sanitizedName,
        mimeType = contentType,
        fileSize = totalBytes,
        etag = etag,
        lastModified = lastModified,
        supportsResume = true,
        supportsMultiConnection = segments.size > 1,
        connectionCount = segments.size,
        downloadDirectory = destinationDir.absolutePath
      )
      repository?.updateDownload(updatedTask)
      repository?.replaceSegmentsForTask(task.id, segments)
      val persistedSegments = repository?.getSegmentsForTask(task.id)?.takeIf { it.isNotEmpty() } ?: segments

      return executeSegmentedDownload(
        task = updatedTask,
        segments = persistedSegments,
        destinationDir = destinationDir,
        repository = repository,
        transientHeaders = transientHeaders,
        requestClient = effectiveClient,
        startTime = startTime,
        onProgress = onProgress,
        restartAttempt = restartAttempt
      )
    } catch (e: CancellationException) {
      return DownloadResult.Paused(task.downloadedBytes, "Download paused")
    } catch (e: IOException) {
      return DownloadResult.Error("Network error: ${e.localizedMessage ?: "Connection failed"}", e, recoverable = true)
    } catch (e: DownloadException) {
      return DownloadResult.Error(e.message ?: "Download failed", e, recoverable = e !is DownloadException.InsufficientStorageException)
    } catch (e: Exception) {
      return DownloadResult.Error("Unexpected error: ${e.localizedMessage ?: e.toString()}", e, recoverable = true)
    }
  }

  private suspend fun resumeMultiConnection(
    task: DownloadTaskEntity,
    existingSegments: List<DownloadSegmentEntity>,
    destinationDir: File,
    repository: DownloadRepository?,
    transientHeaders: TransientRequestHeaders?,
    requestClient: OkHttpClient,
    startTime: Long,
    onProgress: suspend (DownloadProgress) -> Unit,
    restartAttempt: Int
  ): DownloadResult {
    // Revalidate remote file identity before resuming
    val probeRequest = applyTransientHeaders(
      Request.Builder()
        .url(task.url)
        .header("Range", "bytes=0-0"),
      transientHeaders
    ).build()

    val probeResponse = executeCallCancellable(requestClient.newCall(probeRequest))
    if (!probeResponse.isSuccessful && probeResponse.code != 416) {
      val code = probeResponse.code
      probeResponse.close()
      return DownloadResult.Error(
        message = "HTTP Error: $code (${getHttpErrorMessage(code)})",
        exception = DownloadException.HttpErrorException(code, getHttpErrorMessage(code))
      )
    }

    if (probeResponse.code == 200) {
      // Server no longer supports range; restart cleanly in single-connection mode using this 200 response
      cleanupSegmentFiles(existingSegments)
      repository?.replaceSegmentsForTask(task.id, emptyList())
      val resetTask = task.copy(
        downloadedBytes = 0L,
        supportsResume = false,
        supportsMultiConnection = false,
        connectionCount = 1
      )
      repository?.updateDownload(resetTask)
      return downloadSingleConnection(
        task = resetTask,
        destinationDir = destinationDir,
        repository = repository,
        transientHeaders = transientHeaders,
        requestClient = requestClient,
        startTime = startTime,
        resumeFromByte = 0L,
        preOpenedResponse = probeResponse,
        onProgress = onProgress
      )
    }

    val contentRange = SegmentManager.parseContentRange(probeResponse.header("Content-Range"))
    val newTotal = contentRange?.totalBytes ?: -1L
    val newEtag = probeResponse.header("ETag")
    val newLastModified = probeResponse.header("Last-Modified")
    probeResponse.close()

    val identityChanged = probeResponse.code == 416 ||
      contentRange == null ||
      (newTotal > 0L && newTotal != task.fileSize) ||
      (task.etag != null && newEtag != null && task.etag != newEtag) ||
      (task.etag == null && task.lastModified != null && newLastModified != null && task.lastModified != newLastModified)

    if (identityChanged) {
      Log.w(TAG, "Remote file changed for task ${task.id}; invalidating segments and restarting")
      cleanupSegmentFiles(existingSegments)
      repository?.replaceSegmentsForTask(task.id, emptyList())
      val resetTask = task.copy(
        downloadedBytes = 0L,
        fileSize = 0L,
        etag = null,
        lastModified = null
      )
      repository?.updateDownload(resetTask)
      if (restartAttempt >= 1) {
        return DownloadResult.Error(
          message = "Remote file changed during download",
          exception = DownloadException.RemoteFileChangedException("Remote resource modified")
        )
      }
      return executeDownload(resetTask, destinationDir, repository, transientHeaders, onProgress, restartAttempt + 1)
    }

    val reconciled = SegmentManager.reconcileSegmentsWithDisk(existingSegments)
    if (!SegmentManager.validateSegments(reconciled, task.fileSize)) {
      cleanupSegmentFiles(existingSegments)
      repository?.replaceSegmentsForTask(task.id, emptyList())
      val resetTask = task.copy(downloadedBytes = 0L)
      repository?.updateDownload(resetTask)
      return executeDownload(resetTask, destinationDir, repository, transientHeaders, onProgress, restartAttempt + 1)
    }

    repository?.replaceSegmentsForTask(task.id, reconciled)
    val persistedSegments = repository?.getSegmentsForTask(task.id)?.takeIf { it.isNotEmpty() } ?: reconciled

    return executeSegmentedDownload(
      task = task,
      segments = persistedSegments,
      destinationDir = destinationDir,
      repository = repository,
      transientHeaders = transientHeaders,
      requestClient = requestClient,
      startTime = startTime,
      onProgress = onProgress,
      restartAttempt = restartAttempt
    )
  }

  private suspend fun executeSegmentedDownload(
    task: DownloadTaskEntity,
    segments: List<DownloadSegmentEntity>,
    destinationDir: File,
    repository: DownloadRepository?,
    transientHeaders: TransientRequestHeaders?,
    requestClient: OkHttpClient,
    startTime: Long,
    onProgress: suspend (DownloadProgress) -> Unit,
    restartAttempt: Int
  ): DownloadResult {
    val totalBytes = task.fileSize
    val segmentProgressMap = ConcurrentHashMap<Int, Long>()
    segments.forEach { segmentProgressMap[it.segmentIndex] = it.downloadedBytes }

    val activeCalls = ConcurrentHashMap<Int, Call>()
    val semaphore = Semaphore(segments.size.coerceIn(1, 32))
    val lastReportTime = AtomicLong(System.currentTimeMillis())
    val bytesSinceReport = AtomicLong(0L)

    suspend fun reportThrottledProgress(force: Boolean = false) {
      val now = System.currentTimeMillis()
      val prev = lastReportTime.get()
      val elapsed = now - prev
      if (!force && elapsed < 350L) return
      if (!force && !lastReportTime.compareAndSet(prev, now)) return
      if (force) lastReportTime.set(now)

      val delta = bytesSinceReport.getAndSet(0L)
      val speedBps = if (elapsed > 0) (delta * 1000L) / elapsed else 0L
      val totalDownloaded = segmentProgressMap.values.sum()
      val eta = if (speedBps > 0 && totalBytes > totalDownloaded) (totalBytes - totalDownloaded) / speedBps else null

      onProgress(
        DownloadProgress(
          downloadedBytes = totalDownloaded,
          totalBytes = totalBytes,
          speedBps = speedBps,
          activeConnections = activeCalls.size.coerceAtLeast(1),
          etaSeconds = eta
        )
      )
      repository?.updateProgress(task.id, DownloadStatus.DOWNLOADING, totalDownloaded)
    }

    try {
      val updatedSegments = coroutineScope {
        segments.map { segment ->
          async(Dispatchers.IO) {
            semaphore.withPermit {
              downloadSingleSegment(
                task = task,
                segment = segment,
                totalBytes = totalBytes,
                transientHeaders = transientHeaders,
                requestClient = requestClient,
                activeCalls = activeCalls,
                onBytesWritten = { segIdx, totalSegBytes, delta ->
                  segmentProgressMap[segIdx] = totalSegBytes
                  bytesSinceReport.addAndGet(delta)
                  val now = System.currentTimeMillis()
                  if (now - lastReportTime.get() >= 350L) {
                    reportThrottledProgress(force = false)
                  }
                },
                repository = repository
              )
            }
          }
        }.awaitAll()
      }

      reportThrottledProgress(force = true)

      val sanitizedName = FileMerger.sanitizeFileName(task.fileName)
      val conflictPolicy = repository?.getSettings()?.fileNameConflictPolicy ?: "RENAME"
      val finalFile = FileMerger.resolveDestinationFile(destinationDir, sanitizedName, conflictPolicy)
        ?: run {
          cleanupSegmentFiles(updatedSegments)
          repository?.replaceSegmentsForTask(task.id, emptyList())
          return DownloadResult.Error(
            message = "Skipped: '${sanitizedName}' already exists",
            recoverable = false
          )
        }
      val resolvedFinalName = finalFile.name
      val mergeResult = FileMerger.mergeSegments(updatedSegments, totalBytes, finalFile)
      if (!com.example.files.DownloadFileResolver.isValidNonTempLocalFile(mergeResult.finalFile, expectedSize = totalBytes, strictSizeMatch = totalBytes > 0L)) {
        return DownloadResult.Error("Final merged file verification failed on disk")
      }
      val duration = System.currentTimeMillis() - startTime
      repository?.getDownloadById(task.id)?.let { current ->
        if (current.fileName != resolvedFinalName || current.downloadDirectory != destinationDir.absolutePath) {
          repository.updateDownload(
            current.copy(
              fileName = resolvedFinalName,
              downloadDirectory = destinationDir.absolutePath
            )
          )
        }
      }

      val history = DownloadHistoryEntity(
        downloadTaskId = task.id,
        fileName = resolvedFinalName,
        fileSize = mergeResult.fileSize,
        filePath = mergeResult.finalFile.absolutePath,
        downloadDuration = duration
      )

      return DownloadResult.Success(
        filePath = mergeResult.finalFile.absolutePath,
        fileSize = mergeResult.fileSize,
        history = history,
        sha256 = mergeResult.sha256
      )
    } catch (e: CancellationException) {
      activeCalls.values.forEach { it.cancel() }
      withContext(NonCancellable) {
        val reconciled = SegmentManager.reconcileSegmentsWithDisk(segments)
        repository?.replaceSegmentsForTask(task.id, reconciled)
        val totalSaved = reconciled.sumOf { it.downloadedBytes }
        repository?.updateProgress(task.id, DownloadStatus.PAUSED, totalSaved)
      }
      val totalSaved = segmentProgressMap.values.sum()
      return DownloadResult.Paused(totalSaved, "Download paused")
    } catch (e: DownloadException.RemoteFileChangedException) {
      activeCalls.values.forEach { it.cancel() }
      cleanupSegmentFiles(segments)
      repository?.replaceSegmentsForTask(task.id, emptyList())
      if (restartAttempt >= 1) {
        return DownloadResult.Error(e.message ?: "Remote file changed", e, recoverable = false)
      }
      val resetTask = task.copy(downloadedBytes = 0L, fileSize = 0L, etag = null, lastModified = null)
      repository?.updateDownload(resetTask)
      return executeDownload(resetTask, destinationDir, repository, transientHeaders, onProgress, restartAttempt + 1)
    } catch (e: DownloadException.RangeNotSatisfiableException) {
      activeCalls.values.forEach { it.cancel() }
      cleanupSegmentFiles(segments)
      repository?.replaceSegmentsForTask(task.id, emptyList())
      if (restartAttempt >= 1) {
        return DownloadResult.Error(e.message ?: "HTTP 416 Range Not Satisfiable", e, recoverable = false)
      }
      val resetTask = task.copy(downloadedBytes = 0L, fileSize = 0L, supportsMultiConnection = false, connectionCount = 1)
      repository?.updateDownload(resetTask)
      return executeDownload(resetTask, destinationDir, repository, transientHeaders, onProgress, restartAttempt + 1)
    } catch (e: Exception) {
      activeCalls.values.forEach { it.cancel() }
      // Preserve valid partial segment progress on network drop for resume
      withContext(NonCancellable) {
        val reconciled = SegmentManager.reconcileSegmentsWithDisk(segments)
        repository?.replaceSegmentsForTask(task.id, reconciled)
        val totalSaved = reconciled.sumOf { it.downloadedBytes }
        repository?.updateProgress(task.id, DownloadStatus.FAILED, totalSaved)
      }
      return DownloadResult.Error(e.message ?: "Segmented download failed", e, recoverable = true)
    }
  }

  private suspend fun downloadSingleSegment(
    task: DownloadTaskEntity,
    segment: DownloadSegmentEntity,
    totalBytes: Long,
    transientHeaders: TransientRequestHeaders?,
    requestClient: OkHttpClient,
    activeCalls: ConcurrentHashMap<Int, Call>,
    onBytesWritten: suspend (segmentIndex: Int, totalSegBytes: Long, delta: Long) -> Unit,
    repository: DownloadRepository?
  ): DownloadSegmentEntity {
    val segFile = File(segment.temporaryFilePath)
    segFile.parentFile?.mkdirs()

    val expectedLength = segment.endByte - segment.startByte + 1L
    var currentDownloaded = if (segFile.exists()) segFile.length().coerceIn(0L, expectedLength) else 0L

    if (currentDownloaded == expectedLength) {
      val doneSeg = segment.copy(downloadedBytes = expectedLength, status = SegmentManager.SEGMENT_COMPLETED)
      if (segment.id > 0L) repository?.updateSegmentProgress(segment.id, expectedLength, SegmentManager.SEGMENT_COMPLETED)
      return doneSeg
    }

    var attempt = 0
    var lastError: Throwable? = null

    while (attempt <= maxSegmentRetries) {
      coroutineContext.ensureActive()
      currentDownloaded = if (segFile.exists()) segFile.length().coerceIn(0L, expectedLength) else 0L
      if (currentDownloaded == expectedLength) {
        val doneSeg = segment.copy(downloadedBytes = expectedLength, status = SegmentManager.SEGMENT_COMPLETED)
        if (segment.id > 0L) repository?.updateSegmentProgress(segment.id, expectedLength, SegmentManager.SEGMENT_COMPLETED)
        return doneSeg
      }

      val requestStart = segment.startByte + currentDownloaded
      val reqBuilder = applyTransientHeaders(
        Request.Builder()
          .url(task.url)
          .header("Range", "bytes=$requestStart-${segment.endByte}"),
        transientHeaders
      )

      val ifRangeValue = task.etag ?: task.lastModified
      if (!ifRangeValue.isNullOrBlank()) {
        reqBuilder.header("If-Range", ifRangeValue)
      }

      val call = requestClient.newCall(reqBuilder.build())
      activeCalls[segment.segmentIndex] = call

      try {
        val response = executeCallCancellable(call)
        try {
          if (response.code == 200) {
            throw DownloadException.RemoteFileChangedException("Server returned 200 instead of 206 for segment ${segment.segmentIndex}")
          }
          if (response.code == 416) {
            throw DownloadException.RangeNotSatisfiableException("HTTP 416 for segment ${segment.segmentIndex}")
          }
          if (response.code != 206) {
            throw DownloadException.HttpErrorException(response.code, "HTTP ${response.code} for segment ${segment.segmentIndex}")
          }

          val contentRange = SegmentManager.parseContentRange(response.header("Content-Range"))
          if (!SegmentManager.validateContentRangeForSegment(contentRange, requestStart, segment.endByte, totalBytes)) {
            throw DownloadException.InvalidContentRangeException(
              "Invalid Content-Range '${response.header("Content-Range")}' for $requestStart-${segment.endByte}"
            )
          }

          val respEtag = response.header("ETag")
          if (task.etag != null && respEtag != null && task.etag != respEtag) {
            throw DownloadException.RemoteFileChangedException("ETag mismatch mid-download")
          }

          val body = response.body ?: throw IOException("Empty response body for segment ${segment.segmentIndex}")
          val buffer = ByteArray(65536)

          body.byteStream().use { input ->
            FileOutputStream(segFile, currentDownloaded > 0L).use { output ->
              var bytesRead: Int
              var lastDbPersist = System.currentTimeMillis()
              while (input.read(buffer).also { bytesRead = it } != -1) {
                coroutineContext.ensureActive()
                val remaining = expectedLength - currentDownloaded
                if (remaining <= 0L) break
                val toWrite = minOf(bytesRead.toLong(), remaining).toInt()
                bandwidthLimiter.acquire(task.id, toWrite)
                output.write(buffer, 0, toWrite)
                currentDownloaded += toWrite
                onBytesWritten(segment.segmentIndex, currentDownloaded, toWrite.toLong())

                val now = System.currentTimeMillis()
                if (segment.id > 0L && now - lastDbPersist >= 500L) {
                  repository?.updateSegmentProgress(segment.id, currentDownloaded, SegmentManager.SEGMENT_DOWNLOADING)
                  lastDbPersist = now
                }
              }
              output.flush()
            }
          }

          if (currentDownloaded < expectedLength) {
            throw IOException("Unexpected EOF in segment ${segment.segmentIndex}: $currentDownloaded / $expectedLength")
          }

          val completedSeg = segment.copy(downloadedBytes = expectedLength, status = SegmentManager.SEGMENT_COMPLETED)
          if (segment.id > 0L) repository?.updateSegmentProgress(segment.id, expectedLength, SegmentManager.SEGMENT_COMPLETED)
          return completedSeg
        } finally {
          response.close()
          activeCalls.remove(segment.segmentIndex)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: DownloadException.RemoteFileChangedException) {
        throw e
      } catch (e: DownloadException.RangeNotSatisfiableException) {
        throw e
      } catch (e: DownloadException.InvalidContentRangeException) {
        throw e
      } catch (e: DownloadException.HttpErrorException) {
        if (e.statusCode in 400..499 && e.statusCode != 429 && e.statusCode != 408) {
          throw e
        }
        lastError = e
      } catch (e: IOException) {
        if (e.message?.contains("No space left", ignoreCase = true) == true) {
          throw DownloadException.InsufficientStorageException("Storage full during segment write")
        }
        lastError = e
      }

      attempt++
      if (attempt <= maxSegmentRetries) {
        delay(250L * attempt)
      }
    }

    if (segment.id > 0L) {
      withContext(NonCancellable) {
        repository?.updateSegmentProgress(segment.id, currentDownloaded, SegmentManager.SEGMENT_FAILED)
      }
    }
    throw lastError ?: IOException("Segment ${segment.segmentIndex} failed after retries")
  }

  private suspend fun downloadSingleConnection(
    task: DownloadTaskEntity,
    destinationDir: File,
    repository: DownloadRepository?,
    transientHeaders: TransientRequestHeaders?,
    requestClient: OkHttpClient,
    startTime: Long,
    resumeFromByte: Long,
    preOpenedResponse: Response?,
    onProgress: suspend (DownloadProgress) -> Unit
  ): DownloadResult {
    var downloadedBytes = resumeFromByte
    var totalBytes = task.fileSize
    var tempFile: File? = null
    var activeCall: Call? = null
    var response: Response? = preOpenedResponse

    try {
      if (response == null) {
        val reqBuilder = applyTransientHeaders(
          Request.Builder().url(task.url),
          transientHeaders
        )
        if (resumeFromByte > 0L && task.supportsResume) {
          reqBuilder.header("Range", "bytes=$resumeFromByte-")
          val ifRange = task.etag ?: task.lastModified
          if (!ifRange.isNullOrBlank()) reqBuilder.header("If-Range", ifRange)
        }
        activeCall = requestClient.newCall(reqBuilder.build())
        response = executeCallCancellable(activeCall)
      }

      val resp = response
      if (!resp.isSuccessful) {
        val code = resp.code
        resp.close()
        if (code == 416 && resumeFromByte > 0L) {
          // Restart from 0 if server rejected resume offset
          return downloadSingleConnection(task.copy(downloadedBytes = 0L), destinationDir, repository, transientHeaders, requestClient, startTime, 0L, null, onProgress)
        }
        return DownloadResult.Error(
          message = "HTTP Error: $code (${getHttpErrorMessage(code)})",
          exception = DownloadException.HttpErrorException(code, getHttpErrorMessage(code))
        )
      }

      val isResuming206 = resp.code == 206 && resumeFromByte > 0L
      val body = resp.body ?: run {
        resp.close()
        return DownloadResult.Error("Empty response body from server")
      }

      if (!isResuming206) {
        downloadedBytes = 0L
        totalBytes = body.contentLength().takeIf { it > 0 } ?: task.fileSize
      } else {
        val cr = SegmentManager.parseContentRange(resp.header("Content-Range"))
        if (cr == null || cr.startByte != resumeFromByte) {
          resp.close()
          return downloadSingleConnection(task.copy(downloadedBytes = 0L), destinationDir, repository, transientHeaders, requestClient, startTime, 0L, null, onProgress)
        }
        totalBytes = cr.totalBytes ?: (resumeFromByte + body.contentLength()).takeIf { it > 0 } ?: task.fileSize
      }

      if (totalBytes > 0 && !FileMerger.hasSufficientStorage(destinationDir, (totalBytes - downloadedBytes).coerceAtLeast(0L))) {
        resp.close()
        return DownloadResult.Error(
          message = "Insufficient storage space",
          exception = DownloadException.InsufficientStorageException("Insufficient storage space"),
          recoverable = false
        )
      }

      val disposition = resp.header("Content-Disposition")
      val resolvedName = extractFileNameFromDisposition(disposition)
        ?: task.fileName.ifBlank { task.url.substringAfterLast('/').ifBlank { "downloaded_file" } }
      val sanitizedName = FileMerger.sanitizeFileName(resolvedName)
      val acceptRanges = resp.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
      val etag = resp.header("ETag")
      val lastModified = resp.header("Last-Modified")

      repository?.updateDownload(
        task.copy(
          fileName = sanitizedName,
          fileSize = totalBytes.coerceAtLeast(0L),
          downloadDirectory = destinationDir.absolutePath,
          etag = etag,
          lastModified = lastModified,
          supportsResume = acceptRanges || isResuming206,
          supportsMultiConnection = false,
          connectionCount = 1
        )
      )

      tempFile = File(destinationDir, "${sanitizedName}_${task.id}.tmp")
      val finalFile = File(destinationDir, sanitizedName)
      val buffer = ByteArray(65536)
      var lastUpdateTime = System.currentTimeMillis()
      var bytesSinceLastUpdate = 0L

      resp.use {
        body.byteStream().use { inputStream ->
          FileOutputStream(tempFile, isResuming206).use { outputStream ->
            var bytesRead: Int
            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
              coroutineContext.ensureActive()
              bandwidthLimiter.acquire(task.id, bytesRead)
              outputStream.write(buffer, 0, bytesRead)
              downloadedBytes += bytesRead
              bytesSinceLastUpdate += bytesRead

              val now = System.currentTimeMillis()
              val elapsed = now - lastUpdateTime
              if (elapsed >= 400L) {
                val speedBps = (bytesSinceLastUpdate * 1000L) / elapsed
                val eta = if (speedBps > 0 && totalBytes > downloadedBytes) (totalBytes - downloadedBytes) / speedBps else null
                onProgress(DownloadProgress(downloadedBytes, totalBytes, speedBps, 1, eta))
                repository?.updateProgress(task.id, DownloadStatus.DOWNLOADING, downloadedBytes)
                lastUpdateTime = now
                bytesSinceLastUpdate = 0L
              }
            }
            outputStream.flush()
          }
        }
      }

      if (totalBytes > 0 && downloadedBytes < totalBytes) {
        return DownloadResult.Error("Incomplete download: received $downloadedBytes of $totalBytes bytes")
      }

      val conflictPolicy = repository?.getSettings()?.fileNameConflictPolicy ?: "RENAME"
      val resolvedTarget = FileMerger.resolveDestinationFile(destinationDir, sanitizedName, conflictPolicy)
        ?: run {
          tempFile.takeIf { it.exists() }?.delete()
          return DownloadResult.Error(
            message = "Skipped: '${sanitizedName}' already exists",
            recoverable = false
          )
        }

      val sha256 = FileMerger.computeSha256(tempFile)
      FileMerger.moveAtomically(tempFile, resolvedTarget)

      if (!com.example.files.DownloadFileResolver.isValidNonTempLocalFile(resolvedTarget, expectedSize = totalBytes, strictSizeMatch = totalBytes > 0L)) {
        return DownloadResult.Error("Completed file missing or unreadable after final move")
      }

      val duration = System.currentTimeMillis() - startTime
      val finalSize = resolvedTarget.length()
      repository?.getDownloadById(task.id)?.let { current ->
        if (current.fileName != resolvedTarget.name || current.downloadDirectory != destinationDir.absolutePath) {
          repository.updateDownload(
            current.copy(
              fileName = resolvedTarget.name,
              downloadDirectory = destinationDir.absolutePath
            )
          )
        }
      }
      val history = DownloadHistoryEntity(
        downloadTaskId = task.id,
        fileName = resolvedTarget.name,
        fileSize = finalSize,
        filePath = resolvedTarget.absolutePath,
        downloadDuration = duration
      )

      return DownloadResult.Success(
        filePath = resolvedTarget.absolutePath,
        fileSize = finalSize,
        history = history,
        sha256 = sha256
      )
    } catch (e: CancellationException) {
      activeCall?.cancel()
      withContext(NonCancellable) {
        val saved = tempFile?.takeIf { it.exists() }?.length() ?: downloadedBytes
        repository?.updateProgress(task.id, DownloadStatus.PAUSED, saved)
      }
      return DownloadResult.Paused(downloadedBytes, "Download paused")
    } catch (e: IOException) {
      activeCall?.cancel()
      if (e.message?.contains("No space left", ignoreCase = true) == true) {
        return DownloadResult.Error("Insufficient storage space", DownloadException.InsufficientStorageException(e.message ?: "Disk full"), recoverable = false)
      }
      return DownloadResult.Error("Network error: ${e.localizedMessage ?: "Connection failed"} (${e.javaClass.simpleName})", e)
    }
  }

  private suspend fun executeCallCancellable(call: Call): Response {
    val job = coroutineContext[kotlinx.coroutines.Job]
    val handle = job?.invokeOnCompletion { cause ->
      if (cause != null) {
        call.cancel()
      }
    }
    return try {
      coroutineContext.ensureActive()
      call.execute()
    } catch (e: IOException) {
      coroutineContext.ensureActive()
      throw e
    } finally {
      handle?.dispose()
    }
  }

  private fun cleanupSegmentFiles(segments: List<DownloadSegmentEntity>) {
    segments.forEach { seg ->
      try {
        File(seg.temporaryFilePath).takeIf { it.exists() }?.delete()
      } catch (_: Exception) {
      }
    }
  }

  private fun extractFileNameFromDisposition(disposition: String?): String? {
    if (disposition == null) return null
    return try {
      val regex = Regex("filename\\s*=\\s*\"?([^\";]+)\"?")
      val match = regex.find(disposition)
      match?.groupValues?.getOrNull(1)?.trim()?.substringAfterLast('/')
    } catch (e: Exception) {
      Log.w(TAG, "Failed to parse filename from Content-Disposition", e)
      null
    }
  }

  private fun getHttpErrorMessage(code: Int): String {
    return when (code) {
      400 -> "Bad Request"
      401 -> "Unauthorized"
      403 -> "Forbidden / Access Denied"
      404 -> "File Not Found (404)"
      416 -> "Range Not Satisfiable (416)"
      429 -> "Too Many Requests / Rate Limited"
      in 500..599 -> "Server Error ($code)"
      else -> "HTTP Status $code"
    }
  }

  private fun buildClientForHeaders(
    originalHost: String,
    transientHeaders: TransientRequestHeaders?
  ): OkHttpClient {
    if (transientHeaders?.cookie.isNullOrBlank()) return client
    return client.newBuilder()
      .addNetworkInterceptor { chain ->
        val req = chain.request()
        val reqHost = req.url.host
        val sanitizedRequest = if (!isSameOrSubdomain(originalHost, reqHost) && req.header("Cookie") != null) {
          req.newBuilder().removeHeader("Cookie").build()
        } else {
          req
        }
        chain.proceed(sanitizedRequest)
      }
      .build()
  }

  private fun applyTransientHeaders(
    builder: Request.Builder,
    transientHeaders: TransientRequestHeaders?
  ): Request.Builder {
    val ua = transientHeaders?.userAgent?.takeIf { it.isNotBlank() } ?: USER_AGENT
    builder.header("User-Agent", ua)
    val cookie = transientHeaders?.cookie?.takeIf { it.isNotBlank() }
    if (cookie != null) {
      builder.header("Cookie", cookie)
    }
    val referer = transientHeaders?.referer?.takeIf {
      it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
    }
    if (referer != null) {
      builder.header("Referer", referer)
    }
    return builder
  }

  private fun isSameOrSubdomain(originHost: String, targetHost: String): Boolean {
    val a = originHost.lowercase()
    val b = targetHost.lowercase()
    return a == b || b.endsWith(".$a") || a.endsWith(".$b")
  }

  companion object {
    private const val TAG = "HttpDownloadEngine"
    private const val USER_AGENT = "JAAS-Download-Pro/1.0"
  }
}
