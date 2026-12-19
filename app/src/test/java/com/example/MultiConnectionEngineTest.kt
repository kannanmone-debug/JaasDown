package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import com.example.data.repository.DownloadRepository
import com.example.engine.DownloadResult
import com.example.engine.FileMerger
import com.example.engine.HttpDownloadEngine
import com.example.engine.SegmentManager
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiConnectionEngineTest {

  private lateinit var server: MockWebServer
  private lateinit var db: AppDatabase
  private lateinit var repository: DownloadRepository
  private lateinit var engine: HttpDownloadEngine
  private lateinit var context: Context
  private lateinit var downloadDir: File

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = DownloadRepository(db.downloadDao())
    engine = HttpDownloadEngine(minSegmentBytes = 256L, maxSegmentRetries = 2)
    downloadDir = File(context.cacheDir, "multi_conn_tests_${System.nanoTime()}")
    downloadDir.mkdirs()
  }

  @After
  fun tearDown() {
    server.shutdown()
    db.close()
    downloadDir.deleteRecursively()
  }

  private fun deterministicPayload(size: Int, seed: Int = 7): ByteArray {
    return ByteArray(size) { i -> ((i * 31 + seed) % 256).toByte() }
  }

  private fun sha256(bytes: ByteArray): String {
    return MessageDigest.getInstance("SHA-256")
      .digest(bytes)
      .joinToString("") { "%02x".format(it) }
  }

  private fun rangeDispatcher(
    payload: ByteArray,
    etag: String = "\"v1-etag\"",
    ignoreRanges: Boolean = false,
    failOnceOnSegmentRequest: AtomicBoolean? = null,
    corruptContentRange: Boolean = false,
    return416Once: AtomicBoolean? = null
  ): Dispatcher {
    return object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        val rangeHeader = request.getHeader("Range")
        if (ignoreRanges || rangeHeader == null) {
          return MockResponse()
            .setResponseCode(200)
            .setHeader("Accept-Ranges", "bytes")
            .setHeader("ETag", etag)
            .setHeader("Content-Length", payload.size)
            .setBody(Buffer().write(payload))
        }

        if (return416Once != null && return416Once.compareAndSet(true, false) && rangeHeader != "bytes=0-0") {
          return MockResponse().setResponseCode(416)
        }

        val parsed = SegmentManager.parseContentRange(rangeHeader.replace("=", " ") + "/${payload.size}")
        // Parse Range: bytes=start-end
        val match = Regex("""bytes=(\d+)-(\d*)""").find(rangeHeader)
          ?: return MockResponse().setResponseCode(400)

        val start = match.groupValues[1].toLong()
        val end = match.groupValues[2].toLongOrNull() ?: (payload.size.toLong() - 1L)

        if (start < 0 || start >= payload.size || end >= payload.size || end < start) {
          return MockResponse().setResponseCode(416)
        }

        if (failOnceOnSegmentRequest != null && start > 0 && failOnceOnSegmentRequest.compareAndSet(true, false)) {
          return MockResponse().setResponseCode(503)
        }

        val slice = payload.copyOfRange(start.toInt(), end.toInt() + 1)
        val contentRangeValue = if (corruptContentRange && start > 0) {
          "bytes ${start + 10}-$end/${payload.size}"
        } else {
          "bytes $start-$end/${payload.size}"
        }

        return MockResponse()
          .setResponseCode(206)
          .setHeader("Accept-Ranges", "bytes")
          .setHeader("ETag", etag)
          .setHeader("Content-Range", contentRangeValue)
          .setHeader("Content-Length", slice.size)
          .setBody(Buffer().write(slice))
      }
    }
  }

  @Test
  fun testTwoFourAndEightConnectionDownloadsWithSha256() = runBlocking {
    val payload = deterministicPayload(32 * 1024)
    val expectedHash = sha256(payload)
    server.dispatcher = rangeDispatcher(payload)

    for (connCount in listOf(2, 4, 8)) {
      val fileName = "multi_$connCount.bin"
      val id = repository.addDownload(server.url("/$fileName").toString(), fileName, connectionCount = connCount)
      val task = repository.getDownloadById(id)!!

      val result = engine.downloadWithSegments(task, downloadDir, repository) { }
      assertTrue("Expected success for $connCount connections, got $result", result is DownloadResult.Success)
      val success = result as DownloadResult.Success
      assertEquals(expectedHash, success.sha256)
      assertEquals(payload.size.toLong(), success.fileSize)
      assertArrayEquals(payload, File(success.filePath).readBytes())
      assertEquals(connCount, repository.getSegmentsForTask(id).size)
      repository.completeDownload(id, success.history)
      assertEquals(0, repository.getSegmentsForTask(id).size)
      assertEquals(DownloadStatus.COMPLETED, repository.getDownloadById(id)?.status)
    }
  }

  @Test
  fun testSingleConnectionFallbackWhenServerIgnoresRange() = runBlocking {
    val payload = deterministicPayload(8 * 1024)
    val expectedHash = sha256(payload)
    // Server sends Accept-Ranges: bytes yet ignores Range header and responds 200 OK
    server.dispatcher = rangeDispatcher(payload, ignoreRanges = true)

    val id = repository.addDownload(server.url("/ignored_range.bin").toString(), "ignored_range.bin", connectionCount = 4)
    val task = repository.getDownloadById(id)!!

    val result = engine.downloadWithSegments(task, downloadDir, repository) { }
    assertTrue(result is DownloadResult.Success)
    val success = result as DownloadResult.Success
    assertEquals(expectedHash, success.sha256)

    val updatedTask = repository.getDownloadById(id)!!
    assertFalse(updatedTask.supportsMultiConnection)
    assertEquals(1, updatedTask.connectionCount)
  }

  @Test
  fun testInvalidContentRangeFailsAndNeverCorrupts() = runBlocking {
    val payload = deterministicPayload(16 * 1024)
    server.dispatcher = rangeDispatcher(payload, corruptContentRange = true)

    val id = repository.addDownload(server.url("/bad_range.bin").toString(), "bad_range.bin", connectionCount = 4)
    val task = repository.getDownloadById(id)!!

    val result = engine.downloadWithSegments(task, downloadDir, repository) { }
    assertTrue("Should fail when server returns invalid Content-Range", result is DownloadResult.Error)
    assertFalse(File(downloadDir, "bad_range.bin").exists())
  }

  @Test
  fun testHttp416RecoveryFallsBackSafely() = runBlocking {
    val payload = deterministicPayload(12 * 1024)
    val expectedHash = sha256(payload)
    val return416Once = AtomicBoolean(true)
    server.dispatcher = rangeDispatcher(payload, return416Once = return416Once)

    val id = repository.addDownload(server.url("/recover416.bin").toString(), "recover416.bin", connectionCount = 4)
    val task = repository.getDownloadById(id)!!

    val result = engine.downloadWithSegments(task, downloadDir, repository) { }
    assertTrue("Should recover from HTTP 416 and complete download", result is DownloadResult.Success)
    assertEquals(expectedHash, (result as DownloadResult.Success).sha256)
  }

  @Test
  fun testSegmentRetryOnTransientNetworkError() = runBlocking {
    val payload = deterministicPayload(16 * 1024)
    val expectedHash = sha256(payload)
    val failOnce = AtomicBoolean(true)
    server.dispatcher = rangeDispatcher(payload, failOnceOnSegmentRequest = failOnce)

    val id = repository.addDownload(server.url("/retry_seg.bin").toString(), "retry_seg.bin", connectionCount = 4)
    val task = repository.getDownloadById(id)!!

    val result = engine.downloadWithSegments(task, downloadDir, repository) { }
    assertTrue("Segment retry should succeed after transient 503", result is DownloadResult.Success)
    assertEquals(expectedHash, (result as DownloadResult.Success).sha256)
  }

  @Test
  fun testPauseAndResumePreservesSegmentOffsetsAndCompletes() = runBlocking {
    val payload = deterministicPayload(64 * 1024)
    val expectedHash = sha256(payload)
    val requestCount = AtomicInteger(0)

    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        requestCount.incrementAndGet()
        val rangeHeader = request.getHeader("Range") ?: return MockResponse().setResponseCode(400)
        val match = Regex("""bytes=(\d+)-(\d+)""").find(rangeHeader) ?: return MockResponse().setResponseCode(400)
        val start = match.groupValues[1].toLong()
        val end = match.groupValues[2].toLong()
        val slice = payload.copyOfRange(start.toInt(), end.toInt() + 1)

        val resp = MockResponse()
          .setResponseCode(206)
          .setHeader("Accept-Ranges", "bytes")
          .setHeader("ETag", "\"pause-etag\"")
          .setHeader("Content-Range", "bytes $start-$end/${payload.size}")
          .setHeader("Content-Length", slice.size)
          .setBody(Buffer().write(slice))

        if (rangeHeader != "bytes=0-0") {
          resp.throttleBody(1024, 50, TimeUnit.MILLISECONDS)
        }
        return resp
      }
    }

    val id = repository.addDownload(server.url("/pausable.bin").toString(), "pausable.bin", connectionCount = 4)
    val task = repository.getDownloadById(id)!!

    var pausedResult: DownloadResult? = null
    val job = launch {
      pausedResult = engine.downloadWithSegments(task, downloadDir, repository) { }
    }

    delay(180)
    job.cancelAndJoin()

    assertTrue("Expected Paused result, got $pausedResult", pausedResult is DownloadResult.Paused)
    val savedSegments = repository.getSegmentsForTask(id)
    assertEquals(4, savedSegments.size)
    assertTrue("Some partial bytes should be preserved", savedSegments.sumOf { it.downloadedBytes } > 0L)

    // Resume from saved Room offsets
    val resumedTask = repository.getDownloadById(id)!!
    val resumeResult = engine.downloadWithSegments(resumedTask, downloadDir, repository) { }
    assertTrue("Expected Success after resume, got $resumeResult", resumeResult is DownloadResult.Success)
    assertEquals(expectedHash, (resumeResult as DownloadResult.Success).sha256)
  }

  @Test
  fun testRemoteFileModificationInvalidatesOldSegmentsAndRestartsCleanly() = runBlocking {
    val payloadV1 = deterministicPayload(16 * 1024, seed = 1)
    val payloadV2 = deterministicPayload(20 * 1024, seed = 2)
    val expectedHashV2 = sha256(payloadV2)

    val useV2 = AtomicBoolean(false)
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        val activePayload = if (useV2.get()) payloadV2 else payloadV1
        val activeEtag = if (useV2.get()) "\"v2-etag\"" else "\"v1-etag\""
        return rangeDispatcher(activePayload, etag = activeEtag).dispatch(request)
      }
    }

    val id = repository.addDownload(server.url("/changing.bin").toString(), "changing.bin", connectionCount = 4)
    val task = repository.getDownloadById(id)!!

    // Simulate pre-existing partial segments from v1
    val segsV1 = SegmentManager.calculateSegments(id, payloadV1.size.toLong(), 4, downloadDir, "changing.bin")
    File(segsV1[0].temporaryFilePath).writeBytes(payloadV1.copyOfRange(0, 1000))
    repository.updateDownload(task.copy(fileSize = payloadV1.size.toLong(), etag = "\"v1-etag\"", supportsMultiConnection = true))
    repository.replaceSegmentsForTask(id, segsV1.mapIndexed { idx, s -> if (idx == 0) s.copy(downloadedBytes = 1000L) else s })

    // Remote file changes to v2 before resume
    useV2.set(true)
    val updatedTask = repository.getDownloadById(id)!!
    val result = engine.downloadWithSegments(updatedTask, downloadDir, repository) { }

    assertTrue("Should restart cleanly and download v2, got $result", result is DownloadResult.Success)
    val success = result as DownloadResult.Success
    assertEquals(payloadV2.size.toLong(), success.fileSize)
    assertEquals(expectedHashV2, success.sha256)
    assertArrayEquals(payloadV2, File(success.filePath).readBytes())
  }

  @Test
  fun testAppRestartRecoveryReconcilesDiskSegmentsWithRoom() = runBlocking {
    val payload = deterministicPayload(16 * 1024)
    val expectedHash = sha256(payload)
    server.dispatcher = rangeDispatcher(payload)

    val id = repository.addDownload(server.url("/restart.bin").toString(), "restart.bin", connectionCount = 4)
    val task = repository.getDownloadById(id)!!

    val segs = SegmentManager.calculateSegments(id, payload.size.toLong(), 4, downloadDir, "restart.bin")
    // Write 1024 bytes of seg 0 to disk, simulating sudden process kill before Room flushed latest offset
    val seg0File = File(segs[0].temporaryFilePath)
    seg0File.writeBytes(payload.copyOfRange(0, 1024))
    repository.updateDownload(
      task.copy(
        status = DownloadStatus.DOWNLOADING,
        fileSize = payload.size.toLong(),
        etag = "\"v1-etag\"",
        supportsMultiConnection = true,
        downloadedBytes = 256L // stale offset in Room
      )
    )
    repository.replaceSegmentsForTask(id, segs)

    // Simulate startup recovery
    val interrupted = repository.getInterruptedDownloads()
    assertEquals(1, interrupted.size)
    val reconciled = SegmentManager.reconcileSegmentsWithDisk(repository.getSegmentsForTask(id))
    assertEquals(1024L, reconciled[0].downloadedBytes)
    repository.replaceSegmentsForTask(id, reconciled)

    val recoveredTask = repository.getDownloadById(id)!!
    val result = engine.downloadWithSegments(recoveredTask, downloadDir, repository) { }
    assertTrue(result is DownloadResult.Success)
    assertEquals(expectedHash, (result as DownloadResult.Success).sha256)
  }

  @Test
  fun testLargeFileStreamingMultiConnection() = runBlocking {
    val largeSize = 2 * 1024 * 1024 // 2 MB deterministic payload
    val payload = deterministicPayload(largeSize, seed = 42)
    val expectedHash = sha256(payload)
    server.dispatcher = rangeDispatcher(payload)

    val id = repository.addDownload(server.url("/large_2mb.bin").toString(), "large_2mb.bin", connectionCount = 8)
    val task = repository.getDownloadById(id)!!

    val result = engine.downloadWithSegments(task, downloadDir, repository) { }
    assertTrue(result is DownloadResult.Success)
    val success = result as DownloadResult.Success
    assertEquals(largeSize.toLong(), success.fileSize)
    assertEquals(expectedHash, success.sha256)
    assertEquals(expectedHash, FileMerger.computeSha256(File(success.filePath)))
  }
}
