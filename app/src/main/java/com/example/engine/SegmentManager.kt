package com.example.engine

import com.example.data.entity.DownloadSegmentEntity
import java.io.File

data class ContentRangeInfo(
  val startByte: Long,
  val endByte: Long,
  val totalBytes: Long?
)

data class ServerCapabilities(
  val contentLength: Long,
  val acceptRanges: Boolean,
  val rangeVerified: Boolean,
  val etag: String?,
  val lastModified: String?,
  val contentType: String?,
  val fileName: String?
)

object SegmentManager {

  const val SEGMENT_QUEUED = "QUEUED"
  const val SEGMENT_DOWNLOADING = "DOWNLOADING"
  const val SEGMENT_PAUSED = "PAUSED"
  const val SEGMENT_COMPLETED = "COMPLETED"
  const val SEGMENT_FAILED = "FAILED"

  private val ALLOWED_CONNECTIONS = listOf(1, 2, 4, 8, 16, 32)
  private val CONTENT_RANGE_REGEX = Regex("""^bytes\s+(\d+)-(\d+)/(\d+|\*)$""", RegexOption.IGNORE_CASE)

  fun normalizeConnectionCount(requested: Int): Int {
    val clamped = requested.coerceIn(1, 32)
    return ALLOWED_CONNECTIONS.minByOrNull { kotlin.math.abs(it - clamped) } ?: 4
  }

  fun calculateSegments(
    taskId: Long,
    totalBytes: Long,
    connectionCount: Int,
    tempDir: File,
    filePrefix: String,
    minSegmentBytes: Long = 256L
  ): List<DownloadSegmentEntity> {
    if (totalBytes <= 0L) return emptyList()

    val normalizedCount = normalizeConnectionCount(connectionCount)
    val maxPossibleSegments = (totalBytes / minSegmentBytes).toInt().coerceAtLeast(1)
    val effectiveCount = normalizedCount.coerceAtMost(maxPossibleSegments).coerceAtLeast(1)

    if (effectiveCount == 1) {
      val tempPath = File(tempDir, "${filePrefix}_${taskId}_seg0.part").absolutePath
      return listOf(
        DownloadSegmentEntity(
          downloadTaskId = taskId,
          segmentIndex = 0,
          startByte = 0L,
          endByte = totalBytes - 1L,
          downloadedBytes = 0L,
          status = SEGMENT_QUEUED,
          temporaryFilePath = tempPath
        )
      )
    }

    val baseChunkSize = totalBytes / effectiveCount
    val remainder = totalBytes % effectiveCount
    val segments = ArrayList<DownloadSegmentEntity>(effectiveCount)

    var currentStart = 0L
    for (index in 0 until effectiveCount) {
      val extra = if (index < remainder) 1L else 0L
      val chunkLength = baseChunkSize + extra
      val endByte = currentStart + chunkLength - 1L
      val tempPath = File(tempDir, "${filePrefix}_${taskId}_seg$index.part").absolutePath

      segments.add(
        DownloadSegmentEntity(
          downloadTaskId = taskId,
          segmentIndex = index,
          startByte = currentStart,
          endByte = endByte,
          downloadedBytes = 0L,
          status = SEGMENT_QUEUED,
          temporaryFilePath = tempPath
        )
      )
      currentStart = endByte + 1L
    }

    return segments
  }

  fun validateSegments(segments: List<DownloadSegmentEntity>, totalBytes: Long): Boolean {
    if (segments.isEmpty() || totalBytes <= 0L) return false
    val sorted = segments.sortedBy { it.startByte }

    if (sorted.first().startByte != 0L) return false
    if (sorted.last().endByte != totalBytes - 1L) return false

    var expectedStart = 0L
    var coveredBytes = 0L
    for (seg in sorted) {
      if (seg.startByte < 0L || seg.endByte < seg.startByte) return false
      if (seg.startByte != expectedStart) return false
      if (seg.downloadedBytes < 0L || seg.downloadedBytes > (seg.endByte - seg.startByte + 1L)) return false
      val len = seg.endByte - seg.startByte + 1L
      coveredBytes += len
      expectedStart = seg.endByte + 1L
    }
    return coveredBytes == totalBytes
  }

  fun parseContentRange(header: String?): ContentRangeInfo? {
    if (header.isNullOrBlank()) return null
    val match = CONTENT_RANGE_REGEX.matchEntire(header.trim()) ?: return null
    val start = match.groupValues[1].toLongOrNull() ?: return null
    val end = match.groupValues[2].toLongOrNull() ?: return null
    val totalStr = match.groupValues[3]
    val total = if (totalStr == "*") null else totalStr.toLongOrNull() ?: return null

    if (start < 0L || end < start) return null
    if (total != null && (total <= 0L || end >= total)) return null

    return ContentRangeInfo(startByte = start, endByte = end, totalBytes = total)
  }

  fun validateContentRangeForSegment(
    contentRange: ContentRangeInfo?,
    expectedStart: Long,
    expectedEnd: Long,
    expectedTotalBytes: Long
  ): Boolean {
    if (contentRange == null) return false
    if (contentRange.startByte != expectedStart) return false
    if (contentRange.endByte != expectedEnd) return false
    if (expectedTotalBytes > 0L && contentRange.totalBytes != null && contentRange.totalBytes != expectedTotalBytes) {
      return false
    }
    return true
  }

  fun reconcileSegmentsWithDisk(segments: List<DownloadSegmentEntity>): List<DownloadSegmentEntity> {
    return segments.sortedBy { it.segmentIndex }.map { seg ->
      val expectedLength = seg.endByte - seg.startByte + 1L
      val file = File(seg.temporaryFilePath)
      val actualLength = if (file.exists()) file.length().coerceIn(0L, expectedLength) else 0L
      val status = if (actualLength == expectedLength) SEGMENT_COMPLETED else SEGMENT_PAUSED
      seg.copy(downloadedBytes = actualLength, status = status)
    }
  }
}
