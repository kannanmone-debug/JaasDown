package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.entity.TorrentFileEntity
import com.example.data.model.DownloadStatus
import com.example.data.repository.DownloadRepository
import com.example.engine.HttpDownloadEngine
import com.example.service.DownloadCoordinator
import com.example.service.DownloadNotificationHelper
import com.example.service.NetworkConnectivityMonitor
import com.example.torrent.TorrentSecurityUtils
import com.example.ui.main.DownloadRuntimeInfo
import com.example.ui.main.TorrentTrackerInfo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TorrentControlsAndManagementTest {

  private lateinit var context: JaasApplication
  private lateinit var db: AppDatabase
  private lateinit var repository: DownloadRepository
  private lateinit var coordinator: DownloadCoordinator
  private lateinit var testDir: File

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = DownloadRepository(db.downloadDao(), db.torrentDao())
    testDir = File(context.cacheDir, "torrent_test_${System.nanoTime()}").apply { mkdirs() }

    val notificationHelper = DownloadNotificationHelper(context)
    val networkMonitor = NetworkConnectivityMonitor(context).apply {
      setTestNetworkState(
        com.example.service.NetworkState(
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
  }

  @After
  fun tearDown() {
    runBlocking {
      coordinator.shutdown()
      kotlinx.coroutines.delay(100)
      db.close()
      testDir.deleteRecursively()
    }
  }

  @Test
  fun testSpeedLimitApplicationAndReset() = runBlocking {
    val initialSettings = repository.getSettings()
    assertEquals(0, initialSettings.torrentDownloadLimitBps)
    assertEquals(0, initialSettings.torrentUploadLimitBps)

    // Apply global torrent limits
    val updatedSettings = initialSettings.copy(
      torrentDownloadLimitBps = 1024 * 1024,
      torrentUploadLimitBps = 256 * 1024
    )
    repository.updateSettings(updatedSettings)
    coordinator.onSettingsUpdated()

    val persisted = repository.getSettings()
    assertEquals(1024 * 1024, persisted.torrentDownloadLimitBps)
    assertEquals(256 * 1024, persisted.torrentUploadLimitBps)

    // Reset to unlimited (0)
    repository.updateSettings(persisted.copy(torrentDownloadLimitBps = 0, torrentUploadLimitBps = 0))
    coordinator.onSettingsUpdated()

    val reset = repository.getSettings()
    assertEquals(0, reset.torrentDownloadLimitBps)
    assertEquals(0, reset.torrentUploadLimitBps)
  }

  @Test
  fun testPerTorrentControlIsolation() = runBlocking {
    val id1 = repository.addTorrentDownload(
      urlOrMagnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=Ubuntu",
      fileName = "Ubuntu.iso",
      infoHash = "0123456789abcdef0123456789abcdef01234567",
      taskType = DownloadTaskEntity.TYPE_MAGNET,
      fileSize = 1000L,
      downloadDirectory = testDir.absolutePath,
      torrentSourcePath = "",
      fastResumePath = "",
      autoSeedEnabled = true,
      stopRatio = 1.5f,
      stopSeedingMinutes = 60L,
      uploadLimitBps = 100 * 1024
    )

    val id2 = repository.addTorrentDownload(
      urlOrMagnet = "magnet:?xt=urn:btih:fedcba9876543210fedcba9876543210fedcba98&dn=Arch",
      fileName = "Arch.iso",
      infoHash = "fedcba9876543210fedcba9876543210fedcba98",
      taskType = DownloadTaskEntity.TYPE_MAGNET,
      fileSize = 2000L,
      downloadDirectory = testDir.absolutePath,
      torrentSourcePath = "",
      fastResumePath = "",
      autoSeedEnabled = false,
      stopRatio = 0f,
      stopSeedingMinutes = 0L,
      uploadLimitBps = 0
    )

    val task1 = repository.getDownloadById(id1)!!
    val task2 = repository.getDownloadById(id2)!!

    assertEquals(100 * 1024, task1.uploadLimitBps)
    assertEquals(1.5f, task1.stopRatio, 0.01f)
    assertTrue(task1.autoSeedEnabled)

    assertEquals(0, task2.uploadLimitBps)
    assertEquals(0f, task2.stopRatio, 0.01f)
    assertFalse(task2.autoSeedEnabled)

    // Update Task 1 only
    coordinator.updateSeedingPolicies(id1, stopRatio = 2.0f, stopMinutes = 120L, uploadLimitBps = 500 * 1024)
    kotlinx.coroutines.delay(50)

    val updatedTask1 = repository.getDownloadById(id1)!!
    val unchangedTask2 = repository.getDownloadById(id2)!!

    assertEquals(2.0f, updatedTask1.stopRatio, 0.01f)
    assertEquals(120L, updatedTask1.stopSeedingMinutes)
    assertEquals(500 * 1024, updatedTask1.uploadLimitBps)

    // Confirm Task 2 is completely isolated and unmodified
    assertEquals(0, unchangedTask2.uploadLimitBps)
    assertEquals(0f, unchangedTask2.stopRatio, 0.01f)
  }

  @Test
  fun testFilePriorityUpdates() = runBlocking {
    val taskId = 100L
    val files = listOf(
      TorrentFileEntity(taskId = taskId, fileIndex = 0, relativePath = "video.mp4", sizeBytes = 5000L, priority = 4),
      TorrentFileEntity(taskId = taskId, fileIndex = 1, relativePath = "sample.mp4", sizeBytes = 500L, priority = 4),
      TorrentFileEntity(taskId = taskId, fileIndex = 2, relativePath = "readme.txt", sizeBytes = 100L, priority = 4)
    )
    repository.replaceTorrentFiles(taskId, files)

    var stored = repository.getFilesForTorrent(taskId)
    assertEquals(3, stored.size)
    assertEquals(4, stored[0].priority)
    assertEquals(4, stored[1].priority)

    // Skip file 1, make file 0 High priority
    coordinator.updateTorrentFilePriority(taskId, fileIndex = 1, priority = 0)
    coordinator.updateTorrentFilePriority(taskId, fileIndex = 0, priority = 7)
    kotlinx.coroutines.delay(50)

    stored = repository.getFilesForTorrent(taskId)
    assertEquals(7, stored.find { it.fileIndex == 0 }?.priority)
    assertEquals(0, stored.find { it.fileIndex == 1 }?.priority)
    assertFalse(stored.find { it.fileIndex == 1 }!!.isSelected)
    assertTrue(stored.find { it.fileIndex == 0 }!!.isSelected)
  }

  @Test
  fun testSequentialDownloadAndReannounce() {
    // Calling setSequentialDownload and forceReannounce on non-attached handle should be safe
    coordinator.setSequentialDownload(999L, true)
    coordinator.setSequentialDownload(999L, false)
    coordinator.forceReannounce(999L)
    coordinator.verifyTorrentPieces(999L)
  }

  @Test
  fun testAutoSeedRatioAndDuration() {
    val task = DownloadTaskEntity(
      id = 1L,
      url = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567",
      fileName = "Test",
      fileSize = 1000L,
      downloadedBytes = 1000L,
      uploadBytes = 1500L,
      seedingDurationSeconds = 3600L,
      taskType = DownloadTaskEntity.TYPE_MAGNET,
      isSeeding = true,
      autoSeedEnabled = true,
      stopRatio = 2.0f,
      stopSeedingMinutes = 120L
    )

    assertEquals(1.5f, task.seedingRatio, 0.01f)
    assertTrue(task.isTorrent)
    assertTrue(task.isSeeding)
  }

  @Test
  fun testTrackerErrorHandling() {
    val trackers = listOf(
      TorrentTrackerInfo(url = "udp://tracker.openbittorrent.com:80", status = "Working", message = "Announce successful", numFails = 0),
      TorrentTrackerInfo(url = "http://bad.tracker.org/announce", status = "Error", message = "Connection timed out", numFails = 3),
      TorrentTrackerInfo(url = "udp://tracker.opentrackr.org:1337", status = "Updating", message = null, numFails = 0)
    )

    assertEquals(3, trackers.size)
    assertEquals("Working", trackers[0].status)
    assertEquals("Error", trackers[1].status)
    assertEquals(3, trackers[1].numFails)
    assertEquals("Connection timed out", trackers[1].message)

    val runtime = DownloadRuntimeInfo(
      speedBps = 1024L,
      uploadSpeedBps = 512L,
      activeConnections = 12,
      peerCount = 10,
      seedCount = 2,
      availability = 2.45f,
      connectionStatus = "Downloading",
      trackers = trackers
    )

    assertEquals(2.45f, runtime.availability, 0.01f)
    assertEquals("Downloading", runtime.connectionStatus)
    assertEquals(3, runtime.trackers.size)
  }

  @Test
  fun testPauseResumeTorrent() = runBlocking {
    val id = repository.addTorrentDownload(
      urlOrMagnet = "magnet:?xt=urn:btih:1111111111111111111111111111111111111111",
      fileName = "PauseResumeTest",
      infoHash = "1111111111111111111111111111111111111111",
      taskType = DownloadTaskEntity.TYPE_MAGNET,
      fileSize = 5000L,
      downloadDirectory = testDir.absolutePath,
      torrentSourcePath = "",
      fastResumePath = "",
      autoSeedEnabled = true,
      stopRatio = 1.0f,
      stopSeedingMinutes = 60L,
      uploadLimitBps = 0,
      initialPaused = false
    )

    val task = repository.getDownloadById(id)!!
    assertEquals(DownloadStatus.QUEUED, task.status)
    assertFalse(task.isPaused)

    coordinator.pauseTask(id)
    kotlinx.coroutines.delay(50)

    val pausedTask = repository.getDownloadById(id)!!
    assertEquals(DownloadStatus.PAUSED, pausedTask.status)
    assertTrue(pausedTask.isPaused)

    coordinator.resumeTask(id)
    kotlinx.coroutines.delay(50)

    val resumedTask = repository.getDownloadById(id)!!
    assertEquals(DownloadStatus.QUEUED, resumedTask.status)
    assertFalse(resumedTask.isPaused)
  }

  @Test
  fun testMagnetAndTorrentImportRegression() {
    val magnetUri = "magnet:?xt=urn:btih:c12074d0e653f81f92c676b89c64e375d69162a1&dn=TestTorrent&tr=udp%3A%2F%2Ftracker.example.com%3A80"
    assertTrue(TorrentSecurityUtils.isMagnetUri(magnetUri))

    val parsed = TorrentSecurityUtils.parseMagnetUri(magnetUri)
    assertNotNull(parsed)
    assertEquals("c12074d0e653f81f92c676b89c64e375d69162a1", parsed!!.infoHash)
    assertEquals("TestTorrent", parsed.displayName)
    assertTrue(parsed.uri.isNotEmpty())
  }
}
