package com.example

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.database.AppDatabase
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.model.DownloadStatus
import com.example.data.repository.DownloadRepository
import com.example.engine.FileMerger
import com.example.engine.HttpDownloadEngine
import com.example.engine.SegmentManager
import com.example.service.DownloadCoordinator
import com.example.service.DownloadForegroundService
import com.example.service.DownloadNotificationHelper
import com.example.service.DownloadRecoveryWorker
import com.example.service.NetworkConnectivityMonitor
import com.example.service.NetworkState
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ForegroundServiceAndCoordinatorTest {

  private lateinit var context: JaasApplication
  private lateinit var server: MockWebServer
  private lateinit var db: AppDatabase
  private lateinit var repository: DownloadRepository
  private lateinit var notificationHelper: DownloadNotificationHelper
  private lateinit var networkMonitor: NetworkConnectivityMonitor
  private lateinit var downloadDir: File
  private val serviceStartCount = AtomicInteger(0)
  private val recoveryScheduledCount = AtomicInteger(0)
  private var lastRecoveryWifiOnly: Boolean? = null

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    server = MockWebServer()
    server.start()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = DownloadRepository(db.downloadDao())
    notificationHelper = DownloadNotificationHelper(context)
    notificationHelper.createNotificationChannels()
    networkMonitor = NetworkConnectivityMonitor(context)
    networkMonitor.setTestNetworkState(NetworkState(hasNetwork = true, isInternetAvailable = true, isWifiConnected = true))
    downloadDir = File(context.cacheDir, "phase5_tests_${System.nanoTime()}").apply { mkdirs() }

    serviceStartCount.set(0)
    recoveryScheduledCount.set(0)
    lastRecoveryWifiOnly = null

    val config = Configuration.Builder().setMinimumLoggingLevel(android.util.Log.DEBUG).build()
    WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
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
      repository = repository,
      downloadEngine = HttpDownloadEngine(minSegmentBytes = 256L, maxSegmentRetries = 2),
      notificationHelper = notificationHelper,
      networkMonitor = networkMonitor,
      destinationDirProvider = { downloadDir },
      serviceStarter = {
        serviceStartCount.incrementAndGet()
        true
      },
      recoveryScheduler = { wifiOnly ->
        recoveryScheduledCount.incrementAndGet()
        lastRecoveryWifiOnly = wifiOnly
      }
    )
  }

  private fun deterministicPayload(size: Int, seed: Int = 11): ByteArray {
    return ByteArray(size) { i -> ((i * 17 + seed) % 256).toByte() }
  }

  private fun sha256(bytes: ByteArray): String {
    return MessageDigest.getInstance("SHA-256")
      .digest(bytes)
      .joinToString("") { "%02x".format(it) }
  }

  private fun rangeDispatcher(payload: ByteArray, throttlePerKbMs: Long = 0L): Dispatcher {
    return object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        val rangeHeader = request.getHeader("Range")
        if (rangeHeader == null) {
          return MockResponse()
            .setResponseCode(200)
            .setHeader("Accept-Ranges", "bytes")
            .setHeader("ETag", "\"p5-etag\"")
            .setHeader("Content-Length", payload.size)
            .setBody(Buffer().write(payload))
        }
        val match = Regex("""bytes=(\d+)-(\d*)""").find(rangeHeader)
          ?: return MockResponse().setResponseCode(400)
        val start = match.groupValues[1].toLong()
        val end = match.groupValues[2].toLongOrNull() ?: (payload.size.toLong() - 1L)
        val slice = payload.copyOfRange(start.toInt(), end.toInt() + 1)
        val resp = MockResponse()
          .setResponseCode(206)
          .setHeader("Accept-Ranges", "bytes")
          .setHeader("ETag", "\"p5-etag\"")
          .setHeader("Content-Range", "bytes $start-$end/${payload.size}")
          .setHeader("Content-Length", slice.size)
          .setBody(Buffer().write(slice))
        if (throttlePerKbMs > 0L && rangeHeader != "bytes=0-0") {
          resp.throttleBody(1024, throttlePerKbMs, TimeUnit.MILLISECONDS)
        }
        return resp
      }
    }
  }

  @Test
  fun testManifestDeclaresForegroundServiceDataSyncAndPermissions() {
    val pm = context.packageManager
    val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES)
    val requestedPerms = pkgInfo.requestedPermissions?.toSet().orEmpty()

    assertTrue(requestedPerms.contains(Manifest.permission.INTERNET))
    assertTrue(requestedPerms.contains(Manifest.permission.ACCESS_NETWORK_STATE))
    assertTrue(requestedPerms.contains(Manifest.permission.FOREGROUND_SERVICE))
    assertTrue(requestedPerms.contains(Manifest.permission.FOREGROUND_SERVICE_DATA_SYNC))
    assertTrue(requestedPerms.contains(Manifest.permission.POST_NOTIFICATIONS))

    val serviceInfo = pm.getServiceInfo(
      ComponentName(context, DownloadForegroundService::class.java),
      PackageManager.GET_META_DATA
    )
    assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, serviceInfo.foregroundServiceType)
    assertFalse(serviceInfo.exported)
  }

  @Test
  fun testNotificationChannelsAndPermissionDeniedSafety() {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    assertNotNull(nm.getNotificationChannel(DownloadNotificationHelper.CHANNEL_ACTIVE_DOWNLOADS))
    assertNotNull(nm.getNotificationChannel(DownloadNotificationHelper.CHANNEL_DOWNLOAD_STATUS))

    // Without POST_NOTIFICATIONS granted on API 33+, calling notify helpers must not throw
    assertFalse(notificationHelper.canPostNotifications())
    val summary = notificationHelper.buildForegroundSummaryNotification(2, 1024L, 50)
    assertNotNull(summary)

    val pendingPause = notificationHelper.createServiceActionPendingIntent(DownloadNotificationHelper.ACTION_PAUSE, 42L)
    assertNotNull(pendingPause)
    assertEquals(context.packageName, pendingPause.creatorPackage)
  }

  @Test
  fun testForegroundServiceStartActionsAndAndroid15Timeout() {
    val controller = Robolectric.buildService(DownloadForegroundService::class.java)
    val service = controller.create().get()

    val startIntent = Intent(context, DownloadForegroundService::class.java).apply {
      action = DownloadNotificationHelper.ACTION_START_SERVICE
    }
    service.onStartCommand(startIntent, 0, 1)

    val shadowService = Shadows.shadowOf(service)
    assertNotNull(shadowService.lastForegroundNotification)
    assertEquals(DownloadNotificationHelper.SUMMARY_NOTIFICATION_ID, shadowService.lastForegroundNotificationId)
    assertTrue(context.coordinator.isServiceRunning.value)

    // Test Android 15+ timeout stops foreground cleanly and stops service
    service.onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    assertTrue(shadowService.isStoppedBySelf)
    assertFalse(context.coordinator.isServiceRunning.value)
    controller.destroy()
  }

  @Test
  fun testMultipleSimultaneousDownloadsWithSha256ViaCoordinator() = runBlocking {
    val payload1 = deterministicPayload(16 * 1024, seed = 1)
    val payload2 = deterministicPayload(20 * 1024, seed = 2)
    val hash1 = sha256(payload1)
    val hash2 = sha256(payload2)

    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        val payload = if (request.path?.contains("file1") == true) payload1 else payload2
        return rangeDispatcher(payload).dispatch(request)
      }
    }

    val coordinator = createCoordinator()
    coordinator.enqueueDownload(server.url("/file1.bin").toString(), "file1.bin")
    coordinator.enqueueDownload(server.url("/file2.bin").toString(), "file2.bin")

    val deadline = System.currentTimeMillis() + 8000L
    while (System.currentTimeMillis() < deadline) {
      val completed = db.downloadDao().getDownloadByUrl(server.url("/file1.bin").toString())?.status == DownloadStatus.COMPLETED &&
        db.downloadDao().getDownloadByUrl(server.url("/file2.bin").toString())?.status == DownloadStatus.COMPLETED
      if (completed) break
      delay(50)
    }

    val t1 = db.downloadDao().getDownloadByUrl(server.url("/file1.bin").toString())!!
    val t2 = db.downloadDao().getDownloadByUrl(server.url("/file2.bin").toString())!!
    assertEquals(DownloadStatus.COMPLETED, t1.status)
    assertEquals(DownloadStatus.COMPLETED, t2.status)
    assertEquals(hash1, FileMerger.computeSha256(File(downloadDir, "file1.bin")))
    assertEquals(hash2, FileMerger.computeSha256(File(downloadDir, "file2.bin")))
    assertTrue(serviceStartCount.get() >= 1)
    coordinator.shutdown()
  }

  @Test
  fun testCoordinatorPauseResumeCancelAndStaleActions() = runBlocking {
    val payload = deterministicPayload(64 * 1024, seed = 5)
    val expectedHash = sha256(payload)
    server.dispatcher = rangeDispatcher(payload, throttlePerKbMs = 40L)

    val coordinator = createCoordinator()
    val url = server.url("/actions.bin").toString()
    coordinator.enqueueDownload(url, "actions.bin")

    // Wait until downloading starts and writes partial bytes
    delay(250)
    val task = db.downloadDao().getDownloadByUrl(url)!!
    coordinator.pauseTask(task.id)
    delay(150)

    val paused = db.downloadDao().getDownloadById(task.id)!!
    assertEquals(DownloadStatus.PAUSED, paused.status)

    // Stale action on nonexistent ID must not crash
    coordinator.pauseTask(999999L)
    coordinator.resumeTask(999999L)
    coordinator.cancelTask(999999L)

    // Speed up server for resume completion
    server.dispatcher = rangeDispatcher(payload, throttlePerKbMs = 0L)
    coordinator.resumeTask(task.id)

    val deadline = System.currentTimeMillis() + 8000L
    while (System.currentTimeMillis() < deadline) {
      if (db.downloadDao().getDownloadById(task.id)?.status == DownloadStatus.COMPLETED) break
      delay(50)
    }

    val done = db.downloadDao().getDownloadById(task.id)!!
    assertEquals(DownloadStatus.COMPLETED, done.status)
    assertEquals(expectedHash, FileMerger.computeSha256(File(downloadDir, "actions.bin")))
    coordinator.shutdown()
  }

  @Test
  fun testNetworkLossAndWifiOnlyRecovery() = runBlocking {
    val payload = deterministicPayload(128 * 1024, seed = 9)
    val expectedHash = sha256(payload)
    server.dispatcher = rangeDispatcher(payload, throttlePerKbMs = 60L)

    repository.updateSettings(DownloadSettingsEntity(wifiOnly = true, autoRetry = true, defaultConnectionCount = 4))
    val coordinator = createCoordinator()
    val url = server.url("/wifi_only.bin").toString()
    coordinator.enqueueDownload(url, "wifi_only.bin")

    var task = db.downloadDao().getDownloadByUrl(url)
    val waitStart = System.currentTimeMillis() + 3000L
    while (System.currentTimeMillis() < waitStart) {
      task = db.downloadDao().getDownloadByUrl(url)
      if (task?.status == DownloadStatus.DOWNLOADING) break
      delay(30)
    }
    assertNotNull(task)
    assertEquals(DownloadStatus.DOWNLOADING, task!!.status)

    // Simulate switching from Wi-Fi to metered cellular while wifiOnly = true
    networkMonitor.setTestNetworkState(NetworkState(hasNetwork = true, isInternetAvailable = true, isWifiConnected = false))
    delay(200)

    val waitingTask = db.downloadDao().getDownloadById(task.id)!!
    assertEquals(DownloadStatus.PAUSED, waitingTask.status)
    assertTrue(waitingTask.errorMessage?.contains("Wi-Fi") == true)
    assertTrue(recoveryScheduledCount.get() >= 1)
    assertEquals(true, lastRecoveryWifiOnly)

    // Simulate Wi-Fi recovery -> auto-resumes and completes
    server.dispatcher = rangeDispatcher(payload, throttlePerKbMs = 0L)
    networkMonitor.setTestNetworkState(NetworkState(hasNetwork = true, isInternetAvailable = true, isWifiConnected = true))

    val deadline = System.currentTimeMillis() + 8000L
    while (System.currentTimeMillis() < deadline) {
      if (db.downloadDao().getDownloadById(task.id)?.status == DownloadStatus.COMPLETED) break
      delay(50)
    }

    val done = db.downloadDao().getDownloadById(task.id)!!
    assertEquals(DownloadStatus.COMPLETED, done.status)
    assertEquals(expectedHash, FileMerger.computeSha256(File(downloadDir, "wifi_only.bin")))
    coordinator.shutdown()
  }

  @Test
  fun testProcessTerminationAndRecoveryWorkerExecution() = runBlocking {
    val payload = deterministicPayload(16 * 1024, seed = 21)
    val expectedHash = sha256(payload)
    server.dispatcher = rangeDispatcher(payload)

    val url = server.url("/recovered.bin").toString()
    val id = repository.addDownload(url, "recovered.bin", connectionCount = 4)
    val task = repository.getDownloadById(id)!!

    // Simulate process death mid-download with partial seg0 on disk
    val segs = SegmentManager.calculateSegments(id, payload.size.toLong(), 4, downloadDir, "recovered.bin")
    File(segs[0].temporaryFilePath).writeBytes(payload.copyOfRange(0, 1024))
    repository.updateDownload(
      task.copy(
        status = DownloadStatus.DOWNLOADING,
        fileSize = payload.size.toLong(),
        etag = "\"p5-etag\"",
        supportsMultiConnection = true
      )
    )
    repository.replaceSegmentsForTask(id, segs)

    val coordinator = createCoordinator()
    coordinator.recoverInterruptedInternal(autoResume = true)

    val deadline = System.currentTimeMillis() + 8000L
    while (System.currentTimeMillis() < deadline) {
      if (db.downloadDao().getDownloadById(id)?.status == DownloadStatus.COMPLETED) break
      delay(50)
    }

    val done = db.downloadDao().getDownloadById(id)!!
    assertEquals(DownloadStatus.COMPLETED, done.status)
    assertEquals(expectedHash, FileMerger.computeSha256(File(downloadDir, "recovered.bin")))

    // Also verify WorkManager DownloadRecoveryWorker succeeds cleanly
    val worker = TestListenableWorkerBuilder<DownloadRecoveryWorker>(context).build()
    val workResult = worker.doWork()
    assertTrue(workResult is ListenableWorker.Result.Success)
    coordinator.shutdown()
  }
}
