package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import com.example.engine.DownloadResult
import com.example.engine.HttpDownloadEngine
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class HttpDownloadEngineTest {

  private lateinit var server: MockWebServer
  private lateinit var engine: HttpDownloadEngine
  private lateinit var context: Context
  private lateinit var cacheDir: File

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()
    engine = HttpDownloadEngine()
    context = ApplicationProvider.getApplicationContext()
    cacheDir = File(context.cacheDir, "test_downloads")
  }

  @After
  fun tearDown() {
    server.shutdown()
    if (cacheDir.exists()) {
      cacheDir.deleteRecursively()
    }
  }

  @Test
  fun testSuccessfulDownload() = runBlocking {
    val fileContent = "Hello JAAS Download Pro Engine Testing!"
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(fileContent)
        .setHeader("Content-Disposition", "attachment; filename=\"test_file.txt\"")
    )

    val url = server.url("/test_file.txt").toString()
    val task = DownloadTaskEntity(
      id = 101L,
      url = url,
      fileName = "fallback.txt",
      status = DownloadStatus.DOWNLOADING
    )

    var progressCalled = false
    val result = engine.download(task, cacheDir) { downloaded, total, speed ->
      progressCalled = true
      assertTrue(downloaded > 0)
    }

    assertTrue(result is DownloadResult.Success)
    val success = result as DownloadResult.Success
    assertEquals("test_file.txt", success.history.fileName)
    assertEquals(fileContent.length.toLong(), success.fileSize)

    val downloadedFile = File(success.filePath)
    assertTrue(downloadedFile.exists())
    assertEquals(fileContent, downloadedFile.readText())
  }

  @Test
  fun testHttpErrorHandling() = runBlocking {
    server.enqueue(MockResponse().setResponseCode(404))

    val url = server.url("/not_found.zip").toString()
    val task = DownloadTaskEntity(
      id = 102L,
      url = url,
      fileName = "not_found.zip",
      status = DownloadStatus.DOWNLOADING
    )

    val result = engine.download(task, cacheDir) { _, _, _ -> }
    assertTrue(result is DownloadResult.Error)
    val error = result as DownloadResult.Error
    assertTrue(error.message.contains("404"))
  }
}
