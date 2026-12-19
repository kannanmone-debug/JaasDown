package com.example

import com.example.data.entity.DownloadSegmentEntity
import com.example.engine.DownloadException
import com.example.engine.FileMerger
import com.example.engine.SegmentManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class SegmentAndMergeTest {

  private lateinit var tempDir: File

  @Before
  fun setUp() {
    tempDir = Files.createTempDirectory("jaas_seg_test").toFile()
  }

  @After
  fun tearDown() {
    tempDir.deleteRecursively()
  }

  @Test
  fun testSegmentCalculationNoOverlapOrGaps() {
    val totalBytes = 10_003L
    for (connections in listOf(1, 2, 4, 8, 16, 32)) {
      val segments = SegmentManager.calculateSegments(
        taskId = 1L,
        totalBytes = totalBytes,
        connectionCount = connections,
        tempDir = tempDir,
        filePrefix = "test",
        minSegmentBytes = 256L
      )
      assertTrue("Segments should be valid for $connections connections", SegmentManager.validateSegments(segments, totalBytes))
      assertEquals(0L, segments.first().startByte)
      assertEquals(totalBytes - 1L, segments.last().endByte)
      val sum = segments.sumOf { it.endByte - it.startByte + 1L }
      assertEquals(totalBytes, sum)
    }
  }

  @Test
  fun testContentRangeParsingAndValidation() {
    val valid = SegmentManager.parseContentRange("bytes 100-199/1000")
    assertNotNull(valid)
    assertEquals(100L, valid!!.startByte)
    assertEquals(199L, valid.endByte)
    assertEquals(1000L, valid.totalBytes)

    assertTrue(SegmentManager.validateContentRangeForSegment(valid, 100L, 199L, 1000L))
    assertFalse(SegmentManager.validateContentRangeForSegment(valid, 101L, 199L, 1000L))
    assertFalse(SegmentManager.validateContentRangeForSegment(valid, 100L, 200L, 1000L))
    assertFalse(SegmentManager.validateContentRangeForSegment(valid, 100L, 199L, 2000L))

    assertNull(SegmentManager.parseContentRange("invalid-header"))
    assertNull(SegmentManager.parseContentRange("bytes 200-100/1000"))
    assertNull(SegmentManager.parseContentRange("bytes 0-1000/1000"))
  }

  @Test
  fun testFileMergeAndSha256Integrity() = runBlocking {
    val payload = ByteArray(16 * 1024) { i -> (i % 251).toByte() }
    val expectedHash = MessageDigest.getInstance("SHA-256")
      .digest(payload)
      .joinToString("") { "%02x".format(it) }

    val segments = SegmentManager.calculateSegments(
      taskId = 5L,
      totalBytes = payload.size.toLong(),
      connectionCount = 4,
      tempDir = tempDir,
      filePrefix = "merge_test"
    )

    val completedSegments = segments.map { seg ->
      val f = File(seg.temporaryFilePath)
      val slice = payload.copyOfRange(seg.startByte.toInt(), seg.endByte.toInt() + 1)
      f.writeBytes(slice)
      seg.copy(downloadedBytes = slice.size.toLong(), status = SegmentManager.SEGMENT_COMPLETED)
    }

    val destFile = File(tempDir, "merged_output.bin")
    val mergeResult = FileMerger.mergeSegments(completedSegments, payload.size.toLong(), destFile, expectedHash)

    assertTrue(destFile.exists())
    assertEquals(payload.size.toLong(), mergeResult.fileSize)
    assertEquals(expectedHash, mergeResult.sha256)
    assertArrayEquals(payload, destFile.readBytes())
    completedSegments.forEach { assertFalse("Temp segment should be cleaned up", File(it.temporaryFilePath).exists()) }
  }

  @Test
  fun testCancellationDuringMergingPreservesSegmentsAndCleansTemp() = runBlocking {
    val payload = ByteArray(256 * 1024) { i -> (i % 199).toByte() }
    val segments = SegmentManager.calculateSegments(
      taskId = 9L,
      totalBytes = payload.size.toLong(),
      connectionCount = 4,
      tempDir = tempDir,
      filePrefix = "cancel_merge"
    )

    val completedSegments = segments.map { seg ->
      val f = File(seg.temporaryFilePath)
      val slice = payload.copyOfRange(seg.startByte.toInt(), seg.endByte.toInt() + 1)
      f.writeBytes(slice)
      seg.copy(downloadedBytes = slice.size.toLong(), status = SegmentManager.SEGMENT_COMPLETED)
    }

    val destFile = File(tempDir, "should_not_exist.bin")
    val job = launch {
      cancel("Cancelled during merge")
      FileMerger.mergeSegments(completedSegments, payload.size.toLong(), destFile)
    }
    job.join()

    assertFalse(destFile.exists())
    assertTrue("No .merging tmp file should remain", tempDir.listFiles()?.none { it.name.contains(".merging_") } ?: true)
    completedSegments.forEach { assertTrue("Original segments preserved on cancel", File(it.temporaryFilePath).exists()) }
  }

  @Test
  fun testStorageFullDetection() {
    assertFalse(FileMerger.hasSufficientStorage(tempDir, Long.MAX_VALUE))
    assertTrue(FileMerger.hasSufficientStorage(tempDir, 1024L))

    val segFile = File(tempDir, "seg0.part").apply { writeBytes(ByteArray(100)) }
    val seg = DownloadSegmentEntity(
      downloadTaskId = 10L,
      segmentIndex = 0,
      startByte = 0L,
      endByte = 99L,
      downloadedBytes = 100L,
      status = SegmentManager.SEGMENT_COMPLETED,
      temporaryFilePath = segFile.absolutePath
    )

    try {
      runBlocking {
        FileMerger.mergeSegments(listOf(seg), Long.MAX_VALUE, File(tempDir, "out.bin"))
      }
      fail("Expected validation or insufficient storage failure")
    } catch (e: DownloadException) {
      assertTrue(e is DownloadException.FileMergeException || e is DownloadException.InsufficientStorageException)
    }
  }
}
