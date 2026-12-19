package com.example

import android.net.http.SslError
import android.os.Looper
import android.webkit.SslErrorHandler
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.model.DownloadStatus
import com.example.data.repository.BrowserHistoryRepository
import com.example.data.repository.DownloadRepository
import com.example.engine.HttpDownloadEngine
import com.example.engine.TransientRequestHeaders
import com.example.service.DownloadCoordinator
import com.example.service.DownloadNotificationHelper
import com.example.service.NetworkConnectivityMonitor
import com.example.service.NetworkState
import com.example.ui.browser.AddressResolution
import com.example.ui.browser.BrowserUrlUtils
import com.example.ui.browser.BrowserViewModel
import com.example.ui.browser.JaasWebViewClient
import com.example.ui.browser.SecureWebViewHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrowserAndDetectionTest {

  private lateinit var context: JaasApplication
  private lateinit var db: AppDatabase
  private lateinit var downloadRepository: DownloadRepository
  private lateinit var historyRepository: BrowserHistoryRepository
  private lateinit var notificationHelper: DownloadNotificationHelper
  private lateinit var networkMonitor: NetworkConnectivityMonitor
  private lateinit var downloadDir: File
  private lateinit var server: MockWebServer

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    downloadRepository = DownloadRepository(db.downloadDao())
    historyRepository = BrowserHistoryRepository(db.browserHistoryDao())
    notificationHelper = DownloadNotificationHelper(context)
    notificationHelper.createNotificationChannels()
    networkMonitor = NetworkConnectivityMonitor(context)
    networkMonitor.setTestNetworkState(
      NetworkState(hasNetwork = true, isInternetAvailable = true, isWifiConnected = true)
    )
    downloadDir = File(context.cacheDir, "phase6_tests_${System.nanoTime()}").apply { mkdirs() }
    server = MockWebServer()
    server.start()
  }

  @After
  fun tearDown() {
    networkMonitor.unregister()
    server.shutdown()
    db.close()
    downloadDir.deleteRecursively()
  }

  private fun createCoordinator(): DownloadCoordinator {
    return DownloadCoordinator(
      repository = downloadRepository,
      downloadEngine = HttpDownloadEngine(minSegmentBytes = 256L, maxSegmentRetries = 2),
      notificationHelper = notificationHelper,
      networkMonitor = networkMonitor,
      destinationDirProvider = { downloadDir },
      serviceStarter = { true },
      recoveryScheduler = {}
    )
  }

  private fun createBrowserViewModel(coordinator: DownloadCoordinator): BrowserViewModel {
    return BrowserViewModel(
      application = context,
      browserHistoryRepository = historyRepository,
      downloadRepository = downloadRepository,
      coordinator = coordinator,
      destinationDirProvider = { downloadDir }
    )
  }

  @Test
  fun testAddressResolutionHttpHttpsSearchAndUnsafeBlocking() {
    val httpsRes = BrowserUrlUtils.resolveAddressInput("https://example.org/files")
    assertTrue(httpsRes is AddressResolution.Navigate)
    assertEquals("https://example.org/files", (httpsRes as AddressResolution.Navigate).url)
    assertTrue(BrowserUrlUtils.isSecureHttps((httpsRes).url))

    val httpRes = BrowserUrlUtils.resolveAddressInput("http://example.org/test.zip")
    assertTrue(httpRes is AddressResolution.Navigate)
    assertFalse(BrowserUrlUtils.isSecureHttps((httpRes as AddressResolution.Navigate).url))

    val domainRes = BrowserUrlUtils.resolveAddressInput("archive.org/details")
    assertTrue(domainRes is AddressResolution.Navigate)
    assertEquals("https://archive.org/details", (domainRes as AddressResolution.Navigate).url)

    val searchRes = BrowserUrlUtils.resolveAddressInput("ubuntu iso download")
    assertTrue(searchRes is AddressResolution.Navigate)
    assertTrue((searchRes as AddressResolution.Navigate).url.startsWith("https://www.google.com/search?q="))

    listOf(
      "javascript:alert(1)",
      "file:///etc/passwd",
      "content://com.android.contacts/data",
      "intent://scan/#Intent;end",
      "data:text/html,<script>alert(1)</script>",
      "vbscript:msgbox(1)"
    ).forEach { unsafe ->
      val blocked = BrowserUrlUtils.resolveAddressInput(unsafe)
      assertTrue("Expected blocked for $unsafe", blocked is AddressResolution.Blocked)
      assertTrue("Expected unsafe scheme true for $unsafe", BrowserUrlUtils.isUnsafeScheme(unsafe))
      assertFalse("Expected allowed false for $unsafe", BrowserUrlUtils.isAllowedWebUrl(unsafe))
    }
  }

  @Test
  fun testDirectDownloadDetectionAndFilenameResolution() {
    assertTrue(BrowserUrlUtils.isDirectDownloadUrl("https://example.com/files/manual.pdf"))
    assertTrue(BrowserUrlUtils.isDirectDownloadUrl("https://example.com/app/release-v2.apk"))
    assertTrue(BrowserUrlUtils.isDirectDownloadUrl("https://example.com/archive/bundle.zip?token=abc"))
    assertTrue(BrowserUrlUtils.isDirectDownloadUrl("https://example.com/media/movie.mp4"))
    assertTrue(BrowserUrlUtils.isDirectDownloadUrl("https://example.com/media/song.mp3"))
    assertTrue(BrowserUrlUtils.isDirectDownloadUrl("https://example.com/unknown", "application/pdf"))

    // HTML pages and HLS/DASH playlists must NOT be auto-intercepted as direct file downloads
    assertFalse(BrowserUrlUtils.isDirectDownloadUrl("https://example.com/index.html", "text/html"))
    assertFalse(BrowserUrlUtils.isDirectDownloadUrl("https://example.com/stream/playlist.m3u8"))
    assertFalse(BrowserUrlUtils.isDirectDownloadUrl("https://example.com/stream/manifest.mpd"))

    // Content-Disposition & sanitization
    val rfc5987 = BrowserUrlUtils.resolveSuggestedFileName(
      url = "https://example.com/download?id=42",
      contentDisposition = "attachment; filename*=UTF-8''my%20report%202026.pdf",
      mimeType = "application/pdf"
    )
    assertEquals("my_report_2026.pdf", rfc5987)

    val traversal = BrowserUrlUtils.resolveSuggestedFileName(
      url = "https://example.com/download",
      contentDisposition = "attachment; filename=\"../../evil.apk\"",
      mimeType = "application/vnd.android.package-archive"
    )
    assertFalse(traversal.contains(".."))
    assertEquals("evil.apk", traversal)

    assertEquals("Unknown size", BrowserUrlUtils.formatDisplayFileSize(-1L))
    assertEquals("Unknown size", BrowserUrlUtils.formatDisplayFileSize(0L))
    assertEquals("2.00 MB", BrowserUrlUtils.formatDisplayFileSize(2L * 1024L * 1024L))
  }

  @Test
  fun testWebViewSecurityConfigurationAndSslErrorBlocking() {
    val normalWebView = WebView(context)
    SecureWebViewHelper.configureSecureWebView(normalWebView, isPrivate = false)
    assertTrue(normalWebView.settings.javaScriptEnabled)
    assertTrue(normalWebView.settings.domStorageEnabled)
    assertFalse(normalWebView.settings.allowFileAccess)
    assertFalse(normalWebView.settings.allowContentAccess)
    @Suppress("DEPRECATION")
    assertFalse(normalWebView.settings.allowFileAccessFromFileURLs)
    @Suppress("DEPRECATION")
    assertFalse(normalWebView.settings.allowUniversalAccessFromFileURLs)
    assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, normalWebView.settings.mixedContentMode)
    @Suppress("DEPRECATION")
    assertFalse(normalWebView.settings.saveFormData)

    val privateWebView = WebView(context)
    SecureWebViewHelper.configureSecureWebView(privateWebView, isPrivate = true)
    assertFalse(privateWebView.settings.domStorageEnabled)

    var sslBlockedTab: String? = null
    var unsafeBlockedUrl: String? = null
    var interceptedUrl: String? = null

    val client = JaasWebViewClient(
      tabId = "tab-1",
      isPrivate = false,
      onPageStartedCallback = { _, _ -> },
      onPageFinishedCallback = { _, _, _, _, _ -> },
      onSslErrorCallback = { id, _ -> sslBlockedTab = id },
      onUnsafeBlockedCallback = { _, url -> unsafeBlockedUrl = url },
      onDirectDownloadCallback = { url, _, _, _ -> interceptedUrl = url }
    )

    // Unsafe schemes blocked in WebViewClient
    assertTrue(client.handleUrlNavigation(normalWebView, "javascript:alert(1)", isMainFrame = true))
    assertEquals("javascript:alert(1)", unsafeBlockedUrl)
    assertTrue(client.handleUrlNavigation(normalWebView, "file:///sdcard/secret.txt", isMainFrame = true))

    // Direct download intercepted
    assertTrue(client.handleUrlNavigation(normalWebView, "https://example.com/sample.pdf", isMainFrame = true))
    assertEquals("https://example.com/sample.pdf", interceptedUrl)

    // Regular web page allowed
    assertFalse(client.handleUrlNavigation(normalWebView, "https://example.com/articles/home", isMainFrame = true))

    // SSL Error cancels handler and triggers SSL warning callback
    val handler = ReflectionHelpers.callConstructor(SslErrorHandler::class.java)
    client.onReceivedSslError(normalWebView, handler, null)
    assertEquals("tab-1", sslBlockedTab)

    SecureWebViewHelper.destroyWebViewSafely(normalWebView, clearPrivateData = false)
    SecureWebViewHelper.destroyWebViewSafely(privateWebView, clearPrivateData = true)
  }

  @Test
  fun testRenderProcessGoneRecoveryAndSafeCleanup() = runBlocking {
    val webView = WebView(context)
    var reportedTabId: String? = null
    var reportedDidCrash: Boolean? = null

    val client = JaasWebViewClient(
      tabId = "tab-crash",
      isPrivate = false,
      onPageStartedCallback = { _, _ -> },
      onPageFinishedCallback = { _, _, _, _, _ -> },
      onSslErrorCallback = { _, _ -> },
      onUnsafeBlockedCallback = { _, _ -> },
      onDirectDownloadCallback = { _, _, _, _ -> },
      onRenderProcessGoneCallback = { id, didCrash ->
        reportedTabId = id
        reportedDidCrash = didCrash
      }
    )

    val handled = client.onRenderProcessGone(webView, null)
    assertTrue(handled)
    assertEquals("tab-crash", reportedTabId)
    assertEquals(false, reportedDidCrash)

    // Destroying after rendererGone must detach safely and not throw
    SecureWebViewHelper.destroyWebViewSafely(webView, clearPrivateData = false, rendererGone = true)

    val coordinator = createCoordinator()
    val vm = createBrowserViewModel(coordinator)
    val tab = vm.uiState.value.activeTab
    vm.submitAddress("https://example.org/docs")
    assertFalse(vm.uiState.value.activeTab.showNewTabPage)

    vm.onRendererProcessGone(tab.id, didCrash = true)
    val resetTab = vm.uiState.value.activeTab
    assertTrue(resetTab.showNewTabPage)
    assertFalse(resetTab.isLoading)
    assertEquals(0, resetTab.progress)
    assertEquals("https://example.org/docs", resetTab.url)
    assertEquals("https://example.org/docs", vm.uiState.value.addressInput)
    assertTrue(vm.uiState.value.statusMessage?.contains("crashed", ignoreCase = true) == true)
  }

  @Test
  fun testMultiTabAndPrivateBrowsingHistoryIsolation() = runBlocking {
    val coordinator = createCoordinator()
    val vm = createBrowserViewModel(coordinator)

    val initialTab = vm.uiState.value.activeTab
    assertFalse(initialTab.isPrivate)

    // Normal tab visit persists to Room history
    vm.onPageFinished(
      tabId = initialTab.id,
      url = "https://kotlinlang.org/docs/home.html",
      title = "Kotlin Docs",
      canGoBack = false,
      canGoForward = false
    )
    delay(200)
    val savedHistory = historyRepository.observeHistory().first()
    assertEquals(1, savedHistory.size)
    assertEquals("https://kotlinlang.org/docs/home.html", savedHistory[0].url)

    // Create private tab and visit a site -> must NOT appear in Room history
    val privateTab = vm.createNewTab(isPrivate = true, initialUrl = "https://example.org/private")
    assertEquals(2, vm.uiState.value.tabs.size)
    assertEquals(privateTab.id, vm.uiState.value.activeTabId)
    assertTrue(vm.uiState.value.activeTab.isPrivate)

    vm.onPageFinished(
      tabId = privateTab.id,
      url = "https://example.org/private-page",
      title = "Secret Page",
      canGoBack = true,
      canGoForward = false
    )
    delay(200)
    val historyAfterPrivate = historyRepository.observeHistory().first()
    assertEquals(1, historyAfterPrivate.size)
    assertFalse(historyAfterPrivate.any { it.url.contains("private-page") })

    // Closing private tab triggers private cleanup sequence and returns to normal tab
    val seqBefore = vm.uiState.value.privateCleanupSequence
    vm.closeTab(privateTab.id)
    assertEquals(1, vm.uiState.value.tabs.size)
    assertEquals(initialTab.id, vm.uiState.value.activeTabId)
    assertEquals(seqBefore + 1L, vm.uiState.value.privateCleanupSequence)

    // History search, delete single, clear all
    historyRepository.recordVisit("https://developer.android.com", "Android Developers")
    val searched = historyRepository.searchHistory("Android").first()
    assertEquals(1, searched.size)
    historyRepository.deleteEntry(searched[0].id)
    assertEquals(1, historyRepository.observeHistory().first().size)
    historyRepository.clearAll()
    assertTrue(historyRepository.observeHistory().first().isEmpty())

    coordinator.shutdown()
  }

  @Test
  fun testClipboardExtractionConfirmationAndDuplicatePrevention() = runBlocking {
    val coordinator = createCoordinator()
    val vm = createBrowserViewModel(coordinator)

    // Invalid / unsafe clipboard text
    assertNull(BrowserUrlUtils.extractClipboardDownloadUrl("hello world not a url"))
    assertNull(BrowserUrlUtils.extractClipboardDownloadUrl("javascript:alert(1)"))

    val payloadUrl = server.url("/files/release.zip").toString()
    server.enqueue(MockResponse().setResponseCode(200).setBody("ZIPDATA"))

    vm.checkClipboardText("Check this link: $payloadUrl")
    var candidate = vm.uiState.value.pendingDownload
    for (i in 0 until 20) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      candidate = vm.uiState.value.pendingDownload
      if (candidate != null) break
      delay(50)
    }
    assertNotNull(candidate)
    assertEquals(payloadUrl, candidate?.url)
    assertEquals("release.zip", candidate?.fileName)
    assertTrue(candidate?.isFromClipboard == true)

    var duplicateResult = false
    vm.confirmPendingDownload("custom_release.zip") { isDup ->
      duplicateResult = isDup
    }
    for (i in 0 until 20) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (vm.uiState.value.pendingDownload == null) break
      delay(50)
    }
    assertFalse(duplicateResult)

    // Confirming an already-active URL must prevent duplicate enqueue
    val activeTaskId = downloadRepository.addDownload(
      url = "https://example.com/bigfile.iso",
      fileName = "bigfile.iso",
      connectionCount = 4
    )
    assertTrue(activeTaskId > 0)
    vm.onDownloadDetected(
      url = "https://example.com/bigfile.iso",
      mimeType = "application/x-iso9660-image",
      contentLength = 1024L * 1024L
    )
    for (i in 0 until 20) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (vm.uiState.value.duplicateWarningUrl != null) break
      delay(50)
    }
    assertEquals("https://example.com/bigfile.iso", vm.uiState.value.duplicateWarningUrl)

    var blockedAsDuplicate = false
    vm.confirmPendingDownload("bigfile.iso") { isDup ->
      blockedAsDuplicate = isDup
    }
    for (i in 0 until 20) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (blockedAsDuplicate) break
      delay(50)
    }
    assertTrue(blockedAsDuplicate)

    coordinator.shutdown()
  }

  @Test
  fun testAuthenticatedRedirectDownloadPassesTransientHeadersWithoutPersistingCookies() = runBlocking {
    val payload = "Authenticated File Payload Bytes 1234567890".toByteArray()
    val recordedHeaders = CopyOnWriteArrayList<Pair<String?, String?>>()

    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        return when (request.path) {
          "/auth/start" -> {
            recordedHeaders.add(request.getHeader("Cookie") to request.getHeader("User-Agent"))
            MockResponse()
              .setResponseCode(302)
              .addHeader("Location", "/cdn/secret-report.pdf")
          }
          "/cdn/secret-report.pdf" -> {
            recordedHeaders.add(request.getHeader("Cookie") to request.getHeader("User-Agent"))
            MockResponse()
              .setResponseCode(200)
              .addHeader("Content-Type", "application/pdf")
              .addHeader("Content-Disposition", "attachment; filename=\"secret-report.pdf\"")
              .setBody(okio.Buffer().write(payload))
          }
          else -> MockResponse().setResponseCode(404)
        }
      }
    }

    val coordinator = createCoordinator()
    val startUrl = server.url("/auth/start").toString()
    val secretCookie = "session_token=top_secret_value_xyz"
    val browserUa = "Mozilla/5.0 JAASBrowserTest"

    coordinator.enqueueDownload(
      url = startUrl,
      fileName = "secret-report.pdf",
      mimeType = "application/pdf",
      transientHeaders = TransientRequestHeaders(
        cookie = secretCookie,
        userAgent = browserUa,
        referer = server.url("/portal").toString()
      )
    )

    // Poll until download completes
    var completed = false
    for (i in 0 until 50) {
      val tasks = downloadRepository.allDownloads.first()
      if (tasks.any { it.status == DownloadStatus.COMPLETED }) {
        completed = true
        break
      }
      delay(100)
    }
    assertTrue("Expected authenticated redirected download to complete", completed)

    // Verify server received Cookie and User-Agent headers on request & same-origin redirect
    assertTrue(recordedHeaders.isNotEmpty())
    assertTrue(recordedHeaders.any { it.first == secretCookie && it.second == browserUa })

    // Verify downloaded file contents
    val downloadedFile = File(downloadDir, "secret-report.pdf")
    assertTrue(downloadedFile.exists())
    assertArrayEquals(payload, downloadedFile.readBytes())

    // Verify sensitive cookie was NEVER stored in Room database tables
    val tasks = downloadRepository.allDownloads.first()
    tasks.forEach { t ->
      assertFalse(t.url.contains(secretCookie))
      assertFalse((t.errorMessage ?: "").contains(secretCookie))
    }

    coordinator.shutdown()
  }

  @Test
  fun testRoomMigration1To2PreservesDataAndCreatesBrowserHistoryTable() {
    val dbName = "migration_test_${System.nanoTime()}.db"
    val helper: SupportSQLiteOpenHelper = FrameworkSQLiteOpenHelperFactory().create(
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(dbName)
        .callback(object : SupportSQLiteOpenHelper.Callback(1) {
          override fun onCreate(db: SupportSQLiteDatabase) {
            db.execSQL(
              """
              CREATE TABLE IF NOT EXISTS `download_tasks` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `url` TEXT NOT NULL,
                `fileName` TEXT NOT NULL,
                `mimeType` TEXT NOT NULL,
                `fileSize` INTEGER NOT NULL,
                `downloadedBytes` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `downloadDirectory` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `etag` TEXT,
                `lastModified` TEXT,
                `supportsResume` INTEGER NOT NULL,
                `supportsMultiConnection` INTEGER NOT NULL,
                `connectionCount` INTEGER NOT NULL,
                `errorMessage` TEXT,
                `priority` INTEGER NOT NULL,
                `isPaused` INTEGER NOT NULL
              )
              """.trimIndent()
            )
            db.execSQL(
              """
              INSERT INTO `download_tasks` (
                `url`, `fileName`, `mimeType`, `fileSize`, `downloadedBytes`,
                `status`, `downloadDirectory`, `createdAt`, `updatedAt`,
                `supportsResume`, `supportsMultiConnection`, `connectionCount`, `priority`, `isPaused`
              ) VALUES (
                'https://example.com/old.zip', 'old.zip', 'application/zip', 100, 100,
                'COMPLETED', '/tmp', 1, 1, 1, 1, 4, 0, 0
              )
              """.trimIndent()
            )
          }

          override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
        })
        .build()
    )

    val sqliteDb = helper.writableDatabase
    AppDatabase.MIGRATION_1_2.migrate(sqliteDb)

    // Existing row preserved
    sqliteDb.query("SELECT fileName FROM download_tasks").use { cursor ->
      assertTrue(cursor.moveToFirst())
      assertEquals("old.zip", cursor.getString(0))
    }

    // New browser_history table usable
    sqliteDb.execSQL(
      "INSERT INTO `browser_history` (`url`, `title`, `visitedAt`) VALUES ('https://example.com', 'Example', 12345)"
    )
    sqliteDb.query("SELECT url, title FROM browser_history").use { cursor ->
      assertTrue(cursor.moveToFirst())
      assertEquals("https://example.com", cursor.getString(0))
      assertEquals("Example", cursor.getString(1))
    }

    sqliteDb.close()
    context.deleteDatabase(dbName)
  }
}
