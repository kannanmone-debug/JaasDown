package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.model.DownloadStatus
import com.example.data.repository.DownloadRepository
import com.example.engine.DownloadException
import com.example.engine.DownloadResult
import com.example.engine.FileMerger
import com.example.engine.HttpDownloadEngine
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase9AuditVerificationTest {

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var repository: DownloadRepository
  private lateinit var downloadDir: File
  private lateinit var server: MockWebServer

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = DownloadRepository(db.downloadDao())
    downloadDir = File(context.cacheDir, "phase9_audit_${System.nanoTime()}").apply { mkdirs() }
    server = MockWebServer()
  }

  @After
  fun tearDown() {
    try {
      server.shutdown()
    } catch (_: Exception) {
    }
    db.close()
    downloadDir.deleteRecursively()
  }

  private fun deterministicPayload(size: Int, seed: Int = 33): ByteArray {
    return ByteArray(size) { i -> ((i * 29 + seed) % 256).toByte() }
  }

  private fun sha256(bytes: ByteArray): String {
    return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
  }

  private fun rangeDispatcher(payload: ByteArray): Dispatcher {
    return object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        val rangeHeader = request.getHeader("Range")
        if (rangeHeader == null) {
          return MockResponse()
            .setResponseCode(200)
            .setHeader("Accept-Ranges", "bytes")
            .setHeader("ETag", "\"p9-etag\"")
            .setHeader("Content-Length", payload.size)
            .setBody(Buffer().write(payload))
        }
        val match = Regex("""bytes=(\d+)-(\d*)""").find(rangeHeader)
          ?: return MockResponse().setResponseCode(400)
        val start = match.groupValues[1].toLong()
        val end = match.groupValues[2].toLongOrNull() ?: (payload.size.toLong() - 1L)
        val slice = payload.copyOfRange(start.toInt(), end.toInt() + 1)
        return MockResponse()
          .setResponseCode(206)
          .setHeader("Accept-Ranges", "bytes")
          .setHeader("ETag", "\"p9-etag\"")
          .setHeader("Content-Range", "bytes $start-$end/${payload.size}")
          .setHeader("Content-Length", slice.size)
          .setBody(Buffer().write(slice))
      }
    }
  }

  @Test
  fun testMultiConnectionHttpRedirectWithSha256Integrity() = runBlocking {
    server.start()
    val payload = deterministicPayload(48 * 1024, seed = 5)
    val expectedHash = sha256(payload)
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        return when {
          request.path?.startsWith("/redirect") == true -> {
            MockResponse()
              .setResponseCode(302)
              .addHeader("Location", "/cdn/payload.bin")
          }
          request.path?.startsWith("/cdn/payload.bin") == true -> {
            rangeDispatcher(payload).dispatch(request)
          }
          else -> MockResponse().setResponseCode(404)
        }
      }
    }

    val engine = HttpDownloadEngine(minSegmentBytes = 256L, maxSegmentRetries = 2)
    val url = server.url("/redirect/start").toString()
    val taskId = repository.addDownload(url, "payload.bin", connectionCount = 4)
    val task = repository.getDownloadById(taskId)!!

    val result = engine.downloadWithSegments(task, downloadDir, repository) {}
    assertTrue("Expected redirect multi-conn success, got $result", result is DownloadResult.Success)
    val success = result as DownloadResult.Success
    assertEquals(payload.size.toLong(), success.fileSize)
    assertEquals(expectedHash, success.sha256)
    assertArrayEquals(payload, File(success.filePath).readBytes())
  }

  @Test
  fun testUnknownContentLengthChunkedDownloadCompletesCleanly() = runBlocking {
    server.start()
    val payload = deterministicPayload(24 * 1024, seed = 19)
    val expectedHash = sha256(payload)

    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        return MockResponse()
          .setResponseCode(200)
          .setChunkedBody(Buffer().write(payload), 2048)
      }
    }

    val engine = HttpDownloadEngine(minSegmentBytes = 256L)
    val url = server.url("/stream_unknown_size.dat").toString()
    val id = repository.addDownload(url, "stream_unknown_size.dat", connectionCount = 4)
    val task = repository.getDownloadById(id)!!

    val result = engine.downloadWithSegments(task, downloadDir, repository) {}
    assertTrue("Expected chunked unknown-length download success, got $result", result is DownloadResult.Success)
    val success = result as DownloadResult.Success
    assertEquals(payload.size.toLong(), success.fileSize)
    assertEquals(expectedHash, success.sha256)
    assertArrayEquals(payload, File(success.filePath).readBytes())

    repository.completeDownload(id, success.history)
    assertEquals(DownloadStatus.COMPLETED, repository.getDownloadById(id)?.status)
  }

  @Test
  fun testSixteenAndThirtyTwoConnectionDownloadsWithSha256() = runBlocking {
    server.start()
    val payload = deterministicPayload(128 * 1024, seed = 77)
    val expectedHash = sha256(payload)
    server.dispatcher = rangeDispatcher(payload)

    val engine = HttpDownloadEngine(minSegmentBytes = 256L, maxSegmentRetries = 2)
    for (connCount in listOf(16, 32)) {
      val fileName = "parallel_$connCount.bin"
      val id = repository.addDownload(server.url("/$fileName").toString(), fileName, connectionCount = connCount)
      val task = repository.getDownloadById(id)!!

      val result = engine.downloadWithSegments(task, downloadDir, repository) {}
      assertTrue("Expected success for $connCount connections, got $result", result is DownloadResult.Success)
      val success = result as DownloadResult.Success
      assertEquals(expectedHash, success.sha256)
      assertEquals(payload.size.toLong(), success.fileSize)
      assertEquals(connCount, repository.getSegmentsForTask(id).size)
      assertEquals(expectedHash, FileMerger.computeSha256(File(success.filePath)))
      repository.completeDownload(id, success.history)
      assertEquals(DownloadStatus.COMPLETED, repository.getDownloadById(id)?.status)
    }
  }

  @Test
  fun testSchemeRejectionAndStrictNonHttpHandling() = runBlocking {
    val engine = HttpDownloadEngine()
    val invalidSchemes = listOf("ftp://example.com/file.zip", "file:///etc/passwd", "javascript:alert(1)")
    for (badUrl in invalidSchemes) {
      val id = repository.addDownload(badUrl, "bad.bin")
      val task = repository.getDownloadById(id)!!
      val result = engine.downloadWithSegments(task, downloadDir, repository) {}
      assertTrue("Expected Error for $badUrl", result is DownloadResult.Error)
      val err = result as DownloadResult.Error
      assertTrue(err.exception is DownloadException.InvalidUrlException)
      assertFalse(err.recoverable)
    }
  }
}
