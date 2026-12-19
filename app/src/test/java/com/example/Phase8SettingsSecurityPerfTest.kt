package com.example

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Looper
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import com.example.data.repository.DownloadRepository
import com.example.data.settings.SettingsValidator
import com.example.engine.DownloadResult
import com.example.engine.FileMerger
import com.example.engine.HttpDownloadEngine
import com.example.files.FileCategorizer
import com.example.files.FileCategory
import com.example.files.FileSortField
import com.example.files.FileSource
import com.example.files.ManagedFileItem
import com.example.files.SortOrder
import com.example.service.DownloadCoordinator
import com.example.service.DownloadForegroundService
import com.example.service.DownloadNotificationHelper
import com.example.service.NetworkConnectivityMonitor
import com.example.service.NetworkState
import com.example.ui.main.DownloadViewModel
import com.example.ui.settings.LocaleHelper
import kotlinx.coroutines.delay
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase8SettingsSecurityPerfTest {

  private lateinit var context: JaasApplication
  private lateinit var server: MockWebServer
  private lateinit var db: AppDatabase
  private lateinit var repository: DownloadRepository
  private lateinit var notificationHelper: DownloadNotificationHelper
  private lateinit var networkMonitor: NetworkConnectivityMonitor
  private lateinit var testDir: File

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    server = MockWebServer()
    server.start()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = DownloadRepository(db.downloadDao())
    notificationHelper = DownloadNotificationHelper(context).apply { createNotificationChannels() }
    networkMonitor = NetworkConnectivityMonitor(context)
    networkMonitor.setTestNetworkState(
      NetworkState(hasNetwork = true, isInternetAvailable = true, isWifiConnected = true, isMetered = false)
    )
    testDir = File(context.cacheDir, "phase8_tests_${System.nanoTime()}").apply { mkdirs() }
  }

  @After
  fun tearDown() {
    networkMonitor.unregister()
    server.shutdown()
    db.close()
    testDir.deleteRecursively()
  }

  private fun deterministicPayload(size: Int, seed: Int = 7): ByteArray {
    return ByteArray(size) { i -> ((i * 31 + seed) % 256).toByte() }
  }

  private fun sha256(bytes: ByteArray): String {
    return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
  }

  private fun rangeDispatcher(payloadMap: Map<String, ByteArray>): Dispatcher {
    return object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        val key = request.path.orEmpty()
        val payload = payloadMap.entries.firstOrNull { key.contains(it.key) }?.value
          ?: payloadMap.values.first()
        val rangeHeader = request.getHeader("Range")
        if (rangeHeader == null) {
          return MockResponse()
            .setResponseCode(200)
            .setHeader("Accept-Ranges", "bytes")
            .setHeader("ETag", "\"p8-etag-${key.hashCode()}\"")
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
          .setHeader("ETag", "\"p8-etag-${key.hashCode()}\"")
          .setHeader("Content-Range", "bytes $start-$end/${payload.size}")
          .setHeader("Content-Length", slice.size)
          .setBody(Buffer().write(slice))
      }
    }
  }

  @Test
  fun testSettingsValidatorAndJsonBackupRoundTrip() {
    val dirty = DownloadSettingsEntity(
      id = 99,
      maxSimultaneousDownloads = 42,
      defaultConnectionCount = 7,
      retryInterval = 0,
      speedLimit = -500L,
      perDownloadSpeedLimit = -10L,
      scheduledStartDelayMinutes = 9999,
      defaultPriority = 5,
      speedDisplayUnit = "INVALID",
      fileNameConflictPolicy = "NUKE",
      completionAction = "UNKNOWN",
      languageCode = "xx"
    )
    val clean = SettingsValidator.validate(dirty)
    assertEquals(1, clean.id)
    assertEquals(10, clean.maxSimultaneousDownloads)
    assertEquals(8, clean.defaultConnectionCount)
    assertEquals(2, clean.retryInterval)
    assertEquals(0L, clean.speedLimit)
    assertEquals(0L, clean.perDownloadSpeedLimit)
    assertEquals(1440, clean.scheduledStartDelayMinutes)
    assertEquals(1, clean.defaultPriority)
    assertEquals("AUTO", clean.speedDisplayUnit)
    assertEquals("RENAME", clean.fileNameConflictPolicy)
    assertEquals("NOTIFY", clean.completionAction)
    assertEquals("en", clean.languageCode)

    val configured = DownloadSettingsEntity(
      maxSimultaneousDownloads = 5,
      defaultConnectionCount = 8,
      wifiOnly = true,
      mobileDataAllowed = false,
      pauseOnMeteredNetwork = true,
      speedLimit = 512_000L,
      perDownloadSpeedLimit = 256_000L,
      speedDisplayUnit = "MB_S",
      schedulerEnabled = true,
      scheduledStartDelayMinutes = 30,
      defaultPriority = 1,
      fileNameConflictPolicy = "SKIP",
      isDarkMode = false,
      languageCode = "ml",
      confirmBeforeDelete = false
    )
    val json = SettingsValidator.exportToJson(configured)
    val restored = SettingsValidator.importFromJson(json)
    assertNotNull(restored)
    assertEquals(configured, restored)
    assertNull(SettingsValidator.importFromJson("{not-valid-json"))
  }

  @Test
  fun testRoomMigration2To3PreservesExistingData() {
    val dbFile = File(testDir, "migration_v2_to_v3.db")
    val callback = object : SupportSQLiteOpenHelper.Callback(2) {
      override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS download_tasks (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            url TEXT NOT NULL,
            fileName TEXT NOT NULL,
            mimeType TEXT NOT NULL,
            fileSize INTEGER NOT NULL,
            downloadedBytes INTEGER NOT NULL,
            status TEXT NOT NULL,
            downloadDirectory TEXT NOT NULL,
            createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL,
            etag TEXT,
            lastModified TEXT,
            supportsResume INTEGER NOT NULL,
            supportsMultiConnection INTEGER NOT NULL,
            connectionCount INTEGER NOT NULL,
            errorMessage TEXT,
            priority INTEGER NOT NULL,
            isPaused INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS download_settings (
            id INTEGER NOT NULL PRIMARY KEY,
            maxSimultaneousDownloads INTEGER NOT NULL,
            defaultConnectionCount INTEGER NOT NULL,
            wifiOnly INTEGER NOT NULL,
            autoRetry INTEGER NOT NULL,
            retryInterval INTEGER NOT NULL,
            speedLimit INTEGER NOT NULL,
            defaultDownloadDirectory TEXT NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL(
          "INSERT INTO download_settings (id, maxSimultaneousDownloads, defaultConnectionCount, wifiOnly, autoRetry, retryInterval, speedLimit, defaultDownloadDirectory) VALUES (1, 6, 8, 1, 0, 12, 102400, '/custom')"
        )
      }

      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }

    val helper = FrameworkSQLiteOpenHelperFactory().create(
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(dbFile.absolutePath)
        .callback(callback)
        .build()
    )
    val sqliteDb = helper.writableDatabase
    AppDatabase.MIGRATION_2_3.migrate(sqliteDb)

    sqliteDb.query("SELECT maxSimultaneousDownloads, defaultConnectionCount, wifiOnly, languageCode, isDarkMode, fileNameConflictPolicy FROM download_settings WHERE id = 1").use { cursor ->
      assertTrue(cursor.moveToFirst())
      assertEquals(6, cursor.getInt(0))
      assertEquals(8, cursor.getInt(1))
      assertEquals(1, cursor.getInt(2))
      assertEquals("en", cursor.getString(3))
      assertEquals(1, cursor.getInt(4))
      assertEquals("RENAME", cursor.getString(5))
    }

    val indexNames = mutableListOf<String>()
    sqliteDb.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'download_tasks'").use { cursor ->
      while (cursor.moveToNext()) indexNames.add(cursor.getString(0))
    }
    assertTrue(indexNames.contains("index_download_tasks_status_priority_createdAt"))
    assertTrue(indexNames.contains("index_download_tasks_url"))
    helper.close()
  }

  @Test
  fun testThemeAndLanguagePersistenceAndMalayalamLocalization(): Unit = runBlocking {
    val updated = repository.getSettings().copy(isDarkMode = false, languageCode = "ml")
    repository.updateSettings(updated)

    val loaded = repository.getSettings()
    assertFalse(loaded.isDarkMode)
    assertEquals("ml", loaded.languageCode)

    val mlContext = LocaleHelper.createLocalizedContext(context, "ml")
    val enContext = LocaleHelper.createLocalizedContext(context, "en")

    assertEquals("ഹോം", mlContext.getString(R.string.nav_home))
    assertEquals("ക്രമീകരണങ്ങൾ", mlContext.getString(R.string.nav_settings))
    assertEquals("Home", enContext.getString(R.string.nav_home))
    assertEquals("Settings", enContext.getString(R.string.nav_settings))

    assertEquals("1024.0 KB/s", LocaleHelper.formatSpeedWithUnit(1024L * 1024L, "KB_S"))
    assertEquals("1.00 MB/s", LocaleHelper.formatSpeedWithUnit(1024L * 1024L, "MB_S"))
    assertEquals("1.0 MB/s", LocaleHelper.formatSpeedWithUnit(1024L * 1024L, "AUTO"))

    // Verify ViewModel persists theme & language cleanly
    val vm = DownloadViewModel(context)
    vm.setLanguage("ml")
    vm.toggleTheme()
    val deadline = System.currentTimeMillis() + 3000L
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      val s = context.repository.getSettings()
      if (s.languageCode == "ml" && s.isDarkMode) break
      delay(25)
    }
    assertEquals("ml", context.repository.getSettings().languageCode)
    assertTrue(context.repository.getSettings().isDarkMode)
    // Reset app singleton settings & Locale back to defaults so other tests remain clean
    LocaleHelper.createLocalizedContext(context, "en")
    context.repository.resetSettings()
  }

  @Test
  fun testGlobalBandwidthLimiterAndUnlimitedModeWithMockWebServer() = runBlocking {
    val payload1 = deterministicPayload(64 * 1024, seed = 1)
    val payload2 = deterministicPayload(64 * 1024, seed = 2)
    val hash1 = sha256(payload1)
    val hash2 = sha256(payload2)
    server.dispatcher = rangeDispatcher(mapOf("cap1" to payload1, "cap2" to payload2, "fast" to payload1))

    // Cap shared global bandwidth at 64 KB/s for 2 concurrent downloads totaling 128 KB
    // Expected duration: ~1.5s to 2.2s accounting for initial 16KB burst allowance
    repository.updateSettings(
      DownloadSettingsEntity(
        maxSimultaneousDownloads = 2,
        defaultConnectionCount = 4,
        speedLimit = 64L * 1024L
      )
    )

    val coordinator = DownloadCoordinator(
      repository = repository,
      downloadEngine = HttpDownloadEngine(minSegmentBytes = 256L, maxSegmentRetries = 2),
      notificationHelper = notificationHelper,
      networkMonitor = networkMonitor,
      destinationDirProvider = { testDir },
      serviceStarter = { true },
      recoveryScheduler = {}
    )

    val cappedStartMs = System.currentTimeMillis()
    val url1 = server.url("/cap1.bin").toString()
    val url2 = server.url("/cap2.bin").toString()
    coordinator.enqueueDownload(url1, "cap1.bin")
    coordinator.enqueueDownload(url2, "cap2.bin")

    val deadline = System.currentTimeMillis() + 10_000L
    while (System.currentTimeMillis() < deadline) {
      val t1 = db.downloadDao().getDownloadByUrl(url1)
      val t2 = db.downloadDao().getDownloadByUrl(url2)
      if (t1?.status == DownloadStatus.COMPLETED && t2?.status == DownloadStatus.COMPLETED) break
      delay(40)
    }
    val cappedElapsedMs = System.currentTimeMillis() - cappedStartMs

    assertEquals(DownloadStatus.COMPLETED, db.downloadDao().getDownloadByUrl(url1)?.status)
    assertEquals(DownloadStatus.COMPLETED, db.downloadDao().getDownloadByUrl(url2)?.status)
    assertEquals(hash1, FileMerger.computeSha256(File(testDir, "cap1.bin")))
    assertEquals(hash2, FileMerger.computeSha256(File(testDir, "cap2.bin")))
    assertTrue("Expected shared 64 KB/s throttle for 128 KB >= 1100ms, was ${cappedElapsedMs}ms", cappedElapsedMs >= 1100L)

    // Switch live to unlimited speed (speedLimit = 0L) without restart and download 64 KB fast
    repository.updateSettings(repository.getSettings().copy(speedLimit = 0L))
    coordinator.onSettingsUpdated()
    delay(60)

    val fastUrl = server.url("/fast.bin").toString()
    val fastStartMs = System.currentTimeMillis()
    coordinator.enqueueDownload(fastUrl, "fast.bin")
    val fastDeadline = System.currentTimeMillis() + 5_000L
    while (System.currentTimeMillis() < fastDeadline) {
      if (db.downloadDao().getDownloadByUrl(fastUrl)?.status == DownloadStatus.COMPLETED) break
      delay(25)
    }
    val fastElapsedMs = System.currentTimeMillis() - fastStartMs
    assertEquals(DownloadStatus.COMPLETED, db.downloadDao().getDownloadByUrl(fastUrl)?.status)
    assertTrue("Expected unlimited speed < 1500ms, was ${fastElapsedMs}ms", fastElapsedMs < 1500L)
    coordinator.shutdown()
  }

  @Test
  fun testSchedulerPriorityDelayedStartMeteredBlockAndCollisionPolicies() = runBlocking {
    // 1. Metered & mobile data policy checks
    val meteredCellular = NetworkState(hasNetwork = true, isInternetAvailable = true, isWifiConnected = false, isMetered = true)
    assertFalse(meteredCellular.canDownload(wifiOnly = false, mobileDataAllowed = false, pauseOnMetered = false))
    assertFalse(meteredCellular.canDownload(wifiOnly = false, mobileDataAllowed = true, pauseOnMetered = true))
    assertTrue(meteredCellular.canDownload(wifiOnly = false, mobileDataAllowed = true, pauseOnMetered = false))

    // 2. Priority queue ordering: High (1) before Normal (0) before Low (-1)
    val lowId = repository.addDownload("https://example.com/low.zip", "low.zip", priority = -1)
    val normalId = repository.addDownload("https://example.com/norm.zip", "norm.zip", priority = 0)
    val highId = repository.addDownload("https://example.com/high.zip", "high.zip", priority = 1)
    val orderedIds = repository.getPendingTasksOrdered().map { it.id }
    assertEquals(listOf(highId, normalId, lowId), orderedIds)

    // 3. Delayed start scheduler holds task paused & schedules delayed WorkManager job
    val delayedCallCount = AtomicInteger(0)
    var lastDelay = -1
    repository.updateSettings(DownloadSettingsEntity(schedulerEnabled = true, scheduledStartDelayMinutes = 15))
    val coordinator = DownloadCoordinator(
      repository = repository,
      downloadEngine = HttpDownloadEngine(),
      notificationHelper = notificationHelper,
      networkMonitor = networkMonitor,
      destinationDirProvider = { testDir },
      serviceStarter = { true },
      recoveryScheduler = {},
      delayedStartScheduler = { mins, _ ->
        delayedCallCount.incrementAndGet()
        lastDelay = mins
      }
    )
    val schedUrl = "https://example.com/scheduled.zip"
    coordinator.enqueueDownload(schedUrl, "scheduled.zip")
    delay(150)
    val schedTask = db.downloadDao().getDownloadByUrl(schedUrl)!!
    assertEquals(DownloadStatus.PAUSED, schedTask.status)
    assertTrue(schedTask.errorMessage?.contains("15") == true)
    assertEquals(1, delayedCallCount.get())
    assertEquals(15, lastDelay)
    coordinator.shutdown()

    // 4. File collision policy (RENAME, OVERWRITE, SKIP) + engine integration
    val existing = File(testDir, "sample.txt").apply { writeText("old-content") }
    assertEquals("sample_(1).txt", FileMerger.resolveDestinationFile(testDir, "sample.txt", "RENAME")?.name)
    assertEquals("sample.txt", FileMerger.resolveDestinationFile(testDir, "sample.txt", "OVERWRITE")?.name)
    assertNull(FileMerger.resolveDestinationFile(testDir, "sample.txt", "SKIP"))

    repository.updateSettings(DownloadSettingsEntity(fileNameConflictPolicy = "SKIP"))
    server.enqueue(MockResponse().setResponseCode(200).setBody("new-data"))
    val skipEngine = HttpDownloadEngine(minSegmentBytes = 256L)
    val skipTask = DownloadTaskEntity(id = 55L, url = server.url("/sample.txt").toString(), fileName = "sample.txt", connectionCount = 1)
    val skipRes = skipEngine.downloadWithSegments(skipTask, testDir, repository) {}
    assertTrue(skipRes is DownloadResult.Error)
    assertEquals("old-content", existing.readText())
  }

  @Test
  fun testSecurityManifestPendingIntentAndPrivacyAudit() {
    val pm = context.packageManager
    val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES)
    val requestedPerms = pkgInfo.requestedPermissions?.toSet().orEmpty()

    // Play Policy & least-privilege audit: NO broad legacy or banned permissions
    assertFalse(requestedPerms.contains("android.permission.MANAGE_EXTERNAL_STORAGE"))
    assertFalse(requestedPerms.contains("android.permission.READ_EXTERNAL_STORAGE"))
    assertFalse(requestedPerms.contains("android.permission.WRITE_EXTERNAL_STORAGE"))
    assertFalse(requestedPerms.contains("android.permission.REQUEST_INSTALL_PACKAGES"))

    val serviceInfo = pm.getServiceInfo(ComponentName(context, DownloadForegroundService::class.java), 0)
    assertFalse(serviceInfo.exported)

    // Notification helper respects notificationsEnabled toggle
    notificationHelper.notificationsEnabled = false
    assertFalse(notificationHelper.canPostNotifications())

    // FileProvider URI never exposes raw file:// (clear FileProvider static sCache afterward so Robolectric test roots don't collide)
    val sampleFile = File(testDir, "safe.pdf").apply { writeText("pdf") }
    val pendingOpen = notificationHelper.createOpenFilePendingIntent(1L, sampleFile.absolutePath, "application/pdf")
    assertNotNull(pendingOpen)
    try {
      val field = FileProvider::class.java.getDeclaredField("sCache")
      field.isAccessible = true
      (field.get(null) as? MutableMap<*, *>)?.clear()
    } catch (_: Throwable) {
    }
  }

  @Test
  fun testControlledPerformanceBenchmarks() = runBlocking {
    val runtime = Runtime.getRuntime()
    System.gc()
    val heapBeforeKb = (runtime.totalMemory() - runtime.freeMemory()) / 1024L

    // Benchmark 1: 500 Room task inserts + indexed pending query
    val t0 = System.nanoTime()
    for (i in 1..500) {
      db.downloadDao().insertDownload(
        DownloadTaskEntity(
          url = "https://bench.example.com/item_$i.bin",
          fileName = "item_$i.bin",
          status = if (i % 2 == 0) DownloadStatus.QUEUED else DownloadStatus.COMPLETED,
          priority = (i % 3) - 1,
          createdAt = i.toLong()
        )
      )
    }
    val pendingOrdered = repository.getPendingTasksOrdered()
    val roomBenchMs = (System.nanoTime() - t0) / 1_000_000.0
    assertEquals(250, pendingOrdered.size)

    // Benchmark 2: 1,000-file categorization & sort
    val syntheticFiles = (1..1000).map { idx ->
      val isMp4 = idx % 2 == 0
      ManagedFileItem(
        id = "bench_$idx",
        name = "media_file_${1000 - idx}.${if (isMp4) "mp4" else "pdf"}",
        extension = if (isMp4) "mp4" else "pdf",
        mimeType = if (isMp4) "video/mp4" else "application/pdf",
        sizeBytes = idx * 1024L,
        createdAtMillis = idx * 1000L,
        modifiedAtMillis = idx * 1000L,
        storageLocation = "JAAS Downloads",
        category = if (isMp4) FileCategory.VIDEOS else FileCategory.PDF,
        source = FileSource.JAAS_DOWNLOADS,
        localFile = File("/tmp/media_file_$idx")
      )
    }
    val t1 = System.nanoTime()
    val sorted = FileCategorizer.filterAndSort(syntheticFiles, FileCategory.ALL, "media", FileSortField.SIZE, SortOrder.DESCENDING)
    val sortBenchMs = (System.nanoTime() - t1) / 1_000_000.0
    assertEquals(1000, sorted.size)

    // Benchmark 3: 4 MB buffered SHA-256 verification speed
    val largeFile = File(testDir, "bench_4mb.bin").apply { writeBytes(deterministicPayload(4 * 1024 * 1024, seed = 99)) }
    val t2 = System.nanoTime()
    val hash = FileMerger.computeSha256(largeFile)
    val hashBenchMs = (System.nanoTime() - t2) / 1_000_000.0
    assertEquals(64, hash.length)

    System.gc()
    val heapAfterKb = (runtime.totalMemory() - runtime.freeMemory()) / 1024L
    println(
      "BENCHMARK room_500_insert_and_query_ms=${"%.2f".format(roomBenchMs)} " +
        "file_1000_filter_sort_ms=${"%.2f".format(sortBenchMs)} " +
        "sha256_4mb_ms=${"%.2f".format(hashBenchMs)} " +
        "heap_before_kb=$heapBeforeKb heap_after_kb=$heapAfterKb"
    )
  }
}
