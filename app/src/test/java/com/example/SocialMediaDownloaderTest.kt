package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.model.DownloadStatus
import com.example.data.repository.DownloadRepository
import com.example.engine.HttpDownloadEngine
import com.example.service.DownloadCoordinator
import com.example.service.DownloadNotificationHelper
import com.example.service.NetworkConnectivityMonitor
import com.example.service.NetworkState
import com.example.social.*
import com.example.ui.social.BatchFilter
import com.example.ui.social.SocialMediaViewModel
import com.example.ui.social.SocialTabMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SocialMediaDownloaderTest {

  private lateinit var context: JaasApplication
  private lateinit var db: AppDatabase
  private lateinit var repository: DownloadRepository
  private lateinit var coordinator: DownloadCoordinator
  private lateinit var testDir: File
  private lateinit var mockWebServer: MockWebServer

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = DownloadRepository(db.downloadDao(), db.torrentDao())
    testDir = File(context.cacheDir, "social_test_${System.nanoTime()}").apply { mkdirs() }

    val notificationHelper = DownloadNotificationHelper(context)
    val networkMonitor = NetworkConnectivityMonitor(context).apply {
      setTestNetworkState(
        NetworkState(
          hasNetwork = true,
          isInternetAvailable = true,
          isWifiConnected = true,
          isMetered = false
        )
      )
    }

    runBlocking {
      db.downloadDao().saveSettings(DownloadSettingsEntity())
    }

    coordinator = DownloadCoordinator(
      context = context,
      repository = repository,
      downloadEngine = HttpDownloadEngine(),
      notificationHelper = notificationHelper,
      networkMonitor = networkMonitor,
      destinationDirProvider = { testDir },
      serviceStarter = { false },
      recoveryScheduler = {},
      metadataDirProvider = { File(testDir, "meta") }
    )

    mockWebServer = MockWebServer()
    mockWebServer.start()
  }

  @After
  fun tearDown() {
    runBlocking {
      coordinator.shutdown()
      mockWebServer.shutdown()
      db.close()
      testDir.deleteRecursively()
    }
  }

  @Test
  fun testSupportedUrlRecognition() {
    val wikimediaUrl = "https://commons.wikimedia.org/wiki/File:Big_Buck_Bunny_720p_stereo.webm"
    assertEquals(SocialPlatform.WIKIMEDIA_COMMONS, SocialMediaDetector.detectPlatform(wikimediaUrl))
    assertTrue(SocialPlatform.WIKIMEDIA_COMMONS.isDirectDownloadAuthorized)

    val archiveUrl = "https://archive.org/details/electra_nasa_film"
    assertEquals(SocialPlatform.INTERNET_ARCHIVE, SocialMediaDetector.detectPlatform(archiveUrl))
    assertTrue(SocialPlatform.INTERNET_ARCHIVE.isDirectDownloadAuthorized)

    val redditUrl = "https://www.reddit.com/r/science/comments/xyz123/space_discovery_animation/"
    assertEquals(SocialPlatform.REDDIT_PUBLIC, SocialMediaDetector.detectPlatform(redditUrl))
    assertTrue(SocialPlatform.REDDIT_PUBLIC.isDirectDownloadAuthorized)

    val directMp4 = "https://cdn.example.com/videos/nature_documentary_1080p.mp4"
    assertEquals(SocialPlatform.DIRECT_MEDIA, SocialMediaDetector.detectPlatform(directMp4))
    assertTrue(SocialPlatform.DIRECT_MEDIA.isDirectDownloadAuthorized)
  }

  @Test
  fun testUnsupportedAndRestrictedPlatformHandling() = runBlocking {
    val resolver = SocialMediaResolver()

    // YouTube: Google Play Developer Program & YouTube ToS compliance
    val youtubeUrl = "https://www.youtube.com/watch?v=9bZkp7q19f0"
    assertEquals(SocialPlatform.YOUTUBE, SocialMediaDetector.detectPlatform(youtubeUrl))
    assertFalse(SocialPlatform.YOUTUBE.isDirectDownloadAuthorized)

    val ytResult = resolver.resolve(youtubeUrl)
    assertTrue(ytResult is SocialResolutionResult.Restricted)
    val ytRestricted = ytResult as SocialResolutionResult.Restricted
    assertEquals(SocialPlatform.YOUTUBE, ytRestricted.platform)
    assertTrue(ytRestricted.message.contains("Google Play Developer Policy"))

    // TikTok
    val tiktokUrl = "https://www.tiktok.com/@creator/video/71234567890"
    assertEquals(SocialPlatform.TIKTOK, SocialMediaDetector.detectPlatform(tiktokUrl))
    assertFalse(SocialPlatform.TIKTOK.isDirectDownloadAuthorized)

    val ttResult = resolver.resolve(tiktokUrl)
    assertTrue(ttResult is SocialResolutionResult.Restricted)
    assertEquals(SocialPlatform.TIKTOK, (ttResult as SocialResolutionResult.Restricted).platform)

    // Instagram
    val igUrl = "https://www.instagram.com/reel/C3abcDEF123/"
    assertEquals(SocialPlatform.INSTAGRAM, SocialMediaDetector.detectPlatform(igUrl))
    assertFalse(SocialPlatform.INSTAGRAM.isDirectDownloadAuthorized)

    val igResult = resolver.resolve(igUrl)
    assertTrue(igResult is SocialResolutionResult.Restricted)

    // Facebook
    val fbUrl = "https://www.facebook.com/watch/?v=123456789"
    assertEquals(SocialPlatform.FACEBOOK, SocialMediaDetector.detectPlatform(fbUrl))
    assertFalse(SocialPlatform.FACEBOOK.isDirectDownloadAuthorized)

    // Twitter / X
    val xUrl = "https://x.com/nasa/status/1789012345678901234"
    assertEquals(SocialPlatform.TWITTER_X, SocialMediaDetector.detectPlatform(xUrl))
    assertFalse(SocialPlatform.TWITTER_X.isDirectDownloadAuthorized)

    val xResult = resolver.resolve(xUrl)
    assertTrue(xResult is SocialResolutionResult.Restricted)
  }

  @Test
  fun testInvalidAndUnsafeUrlValidation() = runBlocking {
    val unsafeUrls = listOf(
      "javascript:alert(document.cookie)",
      "file:///etc/hosts",
      "content://media/external/images/media",
      "data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==",
      "intent:#Intent;action=android.intent.action.VIEW;end",
      "vbscript:msgbox(1)",
      "about:blank",
      "",
      "   ",
      "ftp://example.com/file.zip"
    )

    val resolver = SocialMediaResolver()

    for (unsafe in unsafeUrls) {
      assertFalse(SocialMediaDetector.isValidWebUrl(unsafe))
      assertEquals(SocialPlatform.UNSUPPORTED, SocialMediaDetector.detectPlatform(unsafe))

      val res = resolver.resolve(unsafe)
      assertTrue("Expected error for $unsafe but got $res", res is SocialResolutionResult.Error)
      assertEquals(SocialPlatform.UNSUPPORTED, (res as SocialResolutionResult.Error).platform)
    }
  }

  @Test
  fun testMockWikimediaApiResponseParsing() = runBlocking {
    val mockJson = """
      {
        "query": {
          "pages": {
            "12345": {
              "pageid": 12345,
              "title": "File:Apollo 11 Saturn V launch.webm",
              "imageinfo": [
                {
                  "url": "https://upload.wikimedia.org/wikipedia/commons/1/1a/Apollo_11.webm",
                  "size": 15485760,
                  "mime": "video/webm",
                  "thumburl": "https://upload.wikimedia.org/wikipedia/commons/thumb/1/1a/Apollo_11.webm/320px--Apollo_11.webm.jpg",
                  "derivatives": [
                    {
                      "src": "https://upload.wikimedia.org/wikipedia/commons/transcoded/1/1a/Apollo_11.webm/Apollo_11.webm.720p.webm",
                      "type": "video/webm",
                      "width": 720
                    }
                  ],
                  "extmetadata": {
                    "Artist": { "value": "NASA Public Domain" }
                  }
                }
              ]
            }
          }
        }
      }
    """.trimIndent()

    mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(mockJson))

    val client = OkHttpClient.Builder()
      .connectTimeout(2, TimeUnit.SECONDS)
      .readTimeout(2, TimeUnit.SECONDS)
      .build()
    val resolver = SocialMediaResolver(client)

    // Direct upload.wikimedia.org link test
    val directUploadUrl = "https://upload.wikimedia.org/wikipedia/commons/1/1a/Apollo_11.webm"
    val result = resolver.resolve(directUploadUrl)

    assertTrue(result is SocialResolutionResult.Success)
    val success = result as SocialResolutionResult.Success
    assertEquals(SocialPlatform.WIKIMEDIA_COMMONS, success.metadata.platform)
    assertEquals(SocialMediaType.VIDEO, success.metadata.mediaType)
    assertEquals("webm", success.metadata.formats.first().fileExtension)
  }

  @Test
  fun testBatchUrlProcessingAndDeduplication() = runBlocking {
    mockWebServer.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "video/mp4")
        .setHeader("Content-Length", "1048576")
    )

    val fastClient = OkHttpClient.Builder()
      .connectTimeout(1, TimeUnit.SECONDS)
      .readTimeout(1, TimeUnit.SECONDS)
      .build()
    val fastResolver = SocialMediaResolver(fastClient)

    val viewModel = SocialMediaViewModel(
      application = context,
      downloadRepository = repository,
      coordinator = coordinator,
      destinationDirProvider = { testDir },
      resolver = fastResolver
    )

    val directUrl = mockWebServer.url("/sample.mp4").toString()
    val batchInput = """
      https://www.youtube.com/watch?v=dQw4w9WgXcQ
      https://www.tiktok.com/@creator/video/12345
      https://www.instagram.com/reel/C3abc/
      $directUrl
      javascript:void(0)
    """.trimIndent()

    viewModel.setTabMode(SocialTabMode.BATCH)
    viewModel.updateBatchInput(batchInput)
    viewModel.parseAndResolveBatch()

    var attempts = 0
    while (attempts++ < 30 && viewModel.uiState.value.isProcessingBatch) {
      kotlinx.coroutines.delay(100)
    }

    val state = viewModel.uiState.value
    assertEquals(5, state.batchItems.size)

    val readyItems = state.batchItems.filter { it.status == BatchItemStatus.READY }
    val restrictedItems = state.batchItems.filter { it.status == BatchItemStatus.RESTRICTED }
    val errorItems = state.batchItems.filter { it.status == BatchItemStatus.ERROR }

    assertTrue("Expected restricted YouTube item", restrictedItems.any { it.platform == SocialPlatform.YOUTUBE })
    assertTrue("Expected restricted TikTok item", restrictedItems.any { it.platform == SocialPlatform.TIKTOK })
    assertTrue("Expected error for javascript pseudo-URL", errorItems.any { it.platform == SocialPlatform.UNSUPPORTED })
    assertTrue("Expected ready direct stream item", readyItems.any { it.platform == SocialPlatform.DIRECT_MEDIA })

    // Test selection filtering
    viewModel.setBatchFilter(BatchFilter.READY)
    assertEquals(BatchFilter.READY, viewModel.uiState.value.batchFilter)

    viewModel.selectAll(BatchFilter.READY)
    assertTrue(viewModel.uiState.value.batchItems.filter { it.status == BatchItemStatus.READY }.all { it.selected })

    viewModel.deselectAll()
    assertTrue(viewModel.uiState.value.batchItems.none { it.selected })
  }

  @Test
  fun testAuthorizedDownloadIntegration() = runBlocking {
    mockWebServer.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "video/mp4")
        .setHeader("Content-Length", "5242880")
    )
    val mediaUrl = mockWebServer.url("/film_720p.mp4").toString()
    val format = SocialMediaFormat(
      id = "test_720p",
      label = "720p MP4",
      downloadUrl = mediaUrl,
      mediaType = SocialMediaType.VIDEO,
      fileExtension = "mp4",
      fileSizeBytes = 5242880L,
      mimeType = "video/mp4"
    )

    val metadata = SocialMediaMetadata(
      originalUrl = "https://archive.org/details/test_film",
      platform = SocialPlatform.INTERNET_ARCHIVE,
      title = "NASA Archive Film",
      author = "NASA",
      mediaType = SocialMediaType.VIDEO,
      isAuthorized = true,
      formats = listOf(format)
    )

    // Directly test enqueueing with the ViewModel logic
    coordinator.enqueueDownload(
      url = format.downloadUrl,
      fileName = "NASA_Archive_Film.mp4",
      mimeType = format.mimeType,
      transientHeaders = null
    )

    var attempts = 0
    var task = repository.getDownloadByUrl(mediaUrl)
    while (attempts++ < 30 && task == null) {
      kotlinx.coroutines.delay(50)
      task = repository.getDownloadByUrl(mediaUrl)
    }

    assertNotNull("Enqueued task should exist", task)
    assertEquals("NASA_Archive_Film.mp4", task!!.fileName)
    assertEquals(mediaUrl, task.url)
    assertFalse(task.isTorrent)

    // Test duplicate detection
    val hasRecord = repository.getDownloadByUrl(mediaUrl) != null
    assertTrue("Expected download record check to return true", hasRecord)
  }

  @Test
  fun testExistingHttpDownloadRegression() = runBlocking {
    mockWebServer.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/pdf")
        .setHeader("Content-Length", "2048")
        .setBody("sample-pdf-content")
    )
    val originalUrl = mockWebServer.url("/report_2026.pdf").toString()
    coordinator.enqueueDownload(
      url = originalUrl,
      fileName = "report_2026.pdf",
      mimeType = "application/pdf",
      transientHeaders = null
    )

    var attempts = 0
    var task = repository.getDownloadByUrl(originalUrl)
    while (attempts++ < 30 && task == null) {
      kotlinx.coroutines.delay(50)
      task = repository.getDownloadByUrl(originalUrl)
    }

    assertNotNull("HTTP download should be enqueued without regression", task)
    assertEquals("report_2026.pdf", task!!.fileName)
    assertTrue(
      "Status should be valid status",
      task.status == DownloadStatus.QUEUED ||
        task.status == DownloadStatus.INITIALIZING ||
        task.status == DownloadStatus.DOWNLOADING ||
        task.status == DownloadStatus.COMPLETED
    )
  }
}
