package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.entity.DownloadHistoryEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import com.example.data.repository.DownloadRepository
import com.example.engine.DownloadResult
import com.example.engine.HttpDownloadEngine
import com.example.files.AvailabilityCheckResult
import com.example.files.DownloadFileResolver
import com.example.files.FileResult
import com.example.files.RenameTargetResult
import com.example.files.ResolvedDownloadTarget
import com.example.files.SafStorageHelper
import com.example.service.DownloadCoordinator
import com.example.service.DownloadNotificationHelper
import com.example.service.NetworkConnectivityMonitor
import com.example.service.NetworkState
import com.example.ui.downloads.DownloadsScreen
import com.example.ui.downloads.FileActionHelper
import com.example.ui.main.DownloadUiState
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompletedFileAccessRecoveryTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var repository: DownloadRepository
  private lateinit var appDownloadDir: File
  private lateinit var networkMonitor: NetworkConnectivityMonitor
  private val tempFilesToClean = mutableListOf<File>()

  @Before
  fun setUp() {
    clearFileProviderCache()
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = DownloadRepository(db.downloadDao(), db.torrentDao())
    val baseExt = context.getExternalFilesDir(null) ?: context.filesDir
    appDownloadDir = File(baseExt, "Downloads_Test_${System.nanoTime()}").apply { mkdirs() }
    tempFilesToClean.add(appDownloadDir)
    networkMonitor = NetworkConnectivityMonitor(context)
    networkMonitor.setTestNetworkState(NetworkState(hasNetwork = true, isInternetAvailable = true, isWifiConnected = true))
  }

  @After
  fun tearDown() {
    networkMonitor.unregister()
    db.close()
    tempFilesToClean.forEach { it.deleteRecursively() }
    clearFileProviderCache()
  }

  private fun clearFileProviderCache() {
    try {
      val field = FileProvider::class.java.getDeclaredField("sCache")
      field.isAccessible = true
      val cache = field.get(null) as? MutableMap<*, *>
      cache?.clear()
    } catch (_: Throwable) {
    }
  }

  @Test
  fun testRoomMigration7To8PreservesExistingCompletedRowsAndAddsFinalUri() = runBlocking {
    val dbName = "migration_7_8_test_${System.nanoTime()}.db"
    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()

    val callback = object : SupportSQLiteOpenHelper.Callback(7) {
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
            `isPaused` INTEGER NOT NULL,
            `taskType` TEXT NOT NULL,
            `infoHash` TEXT NOT NULL,
            `torrentSourcePath` TEXT NOT NULL,
            `fastResumePath` TEXT NOT NULL,
            `uploadBytes` INTEGER NOT NULL,
            `seedingDurationSeconds` INTEGER NOT NULL,
            `isSeeding` INTEGER NOT NULL,
            `autoSeedEnabled` INTEGER NOT NULL,
            `stopRatio` REAL NOT NULL,
            `stopSeedingMinutes` INTEGER NOT NULL,
            `uploadLimitBps` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_status_priority_createdAt` ON `download_tasks` (`status`, `priority`, `createdAt`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_url` ON `download_tasks` (`url`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_infoHash` ON `download_tasks` (`infoHash`)")
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `download_segments` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `downloadTaskId` INTEGER NOT NULL,
            `segmentIndex` INTEGER NOT NULL,
            `startByte` INTEGER NOT NULL,
            `endByte` INTEGER NOT NULL,
            `downloadedBytes` INTEGER NOT NULL,
            `status` TEXT NOT NULL,
            `temporaryFilePath` TEXT NOT NULL,
            FOREIGN KEY(`downloadTaskId`) REFERENCES `download_tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_segments_downloadTaskId` ON `download_segments` (`downloadTaskId`)")
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `download_history` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `downloadTaskId` INTEGER NOT NULL,
            `fileName` TEXT NOT NULL,
            `fileSize` INTEGER NOT NULL,
            `completedAt` INTEGER NOT NULL,
            `filePath` TEXT NOT NULL,
            `downloadDuration` INTEGER NOT NULL,
            FOREIGN KEY(`downloadTaskId`) REFERENCES `download_tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_history_downloadTaskId` ON `download_history` (`downloadTaskId`)")
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `download_settings` (
            `id` INTEGER NOT NULL,
            `maxSimultaneousDownloads` INTEGER NOT NULL,
            `defaultConnectionCount` INTEGER NOT NULL,
            `wifiOnly` INTEGER NOT NULL,
            `autoRetry` INTEGER NOT NULL,
            `retryInterval` INTEGER NOT NULL,
            `speedLimit` INTEGER NOT NULL,
            `defaultDownloadDirectory` TEXT NOT NULL,
            `mobileDataAllowed` INTEGER NOT NULL,
            `pauseOnMeteredNetwork` INTEGER NOT NULL,
            `autoResumeOnNetworkRecovery` INTEGER NOT NULL,
            `perDownloadSpeedLimit` INTEGER NOT NULL,
            `speedDisplayUnit` TEXT NOT NULL,
            `schedulerEnabled` INTEGER NOT NULL,
            `scheduledStartDelayMinutes` INTEGER NOT NULL,
            `defaultPriority` INTEGER NOT NULL,
            `autoQueueDownloads` INTEGER NOT NULL,
            `duplicateUrlWarning` INTEGER NOT NULL,
            `fileNameConflictPolicy` TEXT NOT NULL,
            `autoCategorizeFiles` INTEGER NOT NULL,
            `completionAction` TEXT NOT NULL,
            `notificationsEnabled` INTEGER NOT NULL,
            `completionSoundEnabled` INTEGER NOT NULL,
            `isDarkMode` INTEGER NOT NULL,
            `languageCode` TEXT NOT NULL,
            `confirmBeforeDelete` INTEGER NOT NULL,
            `torrentDownloadLimitBps` INTEGER NOT NULL,
            `torrentUploadLimitBps` INTEGER NOT NULL,
            `torrentAutoSeed` INTEGER NOT NULL,
            `torrentDefaultStopRatio` REAL NOT NULL,
            `torrentDefaultStopMinutes` INTEGER NOT NULL,
            `torrentDhtEnabled` INTEGER NOT NULL,
            `storageUri` TEXT NOT NULL,
            `storageDisplayName` TEXT NOT NULL,
            `themeMode` TEXT NOT NULL,
            `primaryColorHex` TEXT NOT NULL,
            `secondaryColorHex` TEXT NOT NULL,
            `glassTransparency` REAL NOT NULL,
            `backgroundBlur` REAL NOT NULL,
            `glassBorderIntensity` REAL NOT NULL,
            `backgroundTintIntensity` REAL NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `browser_history` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `url` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `visitedAt` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_browser_history_visitedAt` ON `browser_history` (`visitedAt`)")
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `torrent_files` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `taskId` INTEGER NOT NULL,
            `fileIndex` INTEGER NOT NULL,
            `relativePath` TEXT NOT NULL,
            `sizeBytes` INTEGER NOT NULL,
            `downloadedBytes` INTEGER NOT NULL,
            `priority` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_torrent_files_taskId_fileIndex` ON `torrent_files` (`taskId`, `fileIndex`)")
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `download_schedules` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `sourceUrl` TEXT NOT NULL,
            `filename` TEXT NOT NULL,
            `destinationUri` TEXT NOT NULL,
            `scheduledAt` INTEGER NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `priority` INTEGER NOT NULL,
            `networkConstraint` TEXT NOT NULL,
            `chargingRequired` INTEGER NOT NULL,
            `retryLimit` INTEGER NOT NULL,
            `retryCount` INTEGER NOT NULL,
            `status` TEXT NOT NULL,
            `uniqueWorkName` TEXT NOT NULL,
            `relatedDownloadTaskId` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_schedules_status_scheduledAt` ON `download_schedules` (`status`, `scheduledAt`)")

        db.execSQL(
          """
          INSERT INTO `download_tasks` (
            `id`, `url`, `fileName`, `mimeType`, `fileSize`, `downloadedBytes`, `status`,
            `downloadDirectory`, `createdAt`, `updatedAt`, `etag`, `lastModified`,
            `supportsResume`, `supportsMultiConnection`, `connectionCount`, `errorMessage`,
            `priority`, `isPaused`, `taskType`, `infoHash`, `torrentSourcePath`,
            `fastResumePath`, `uploadBytes`, `seedingDurationSeconds`, `isSeeding`,
            `autoSeedEnabled`, `stopRatio`, `stopSeedingMinutes`, `uploadLimitBps`
          ) VALUES (
            77, 'magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567',
            'Mookuthi_Amman_2.mkv', 'video/x-matroska', 3425236418, 3425236418, 'COMPLETED',
            '', 1700000000000, 1700000900000, NULL, NULL,
            1, 1, 1, NULL,
            1, 0, 'TORRENT_FILE', '0123456789abcdef0123456789abcdef01234567', '',
            '', 0, 0, 0,
            1, 0.0, 0, 0
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          INSERT INTO `download_history` (`id`, `downloadTaskId`, `fileName`, `fileSize`, `completedAt`, `filePath`, `downloadDuration`)
          VALUES (12, 77, 'Mookuthi_Amman_2.mkv', 3425236418, 1700000900000, '/storage/emulated/0/Download/Mookuthi_Amman_2.mkv', 45000)
          """.trimIndent()
        )
      }

      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    val helper = FrameworkSQLiteOpenHelperFactory().create(
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(dbName)
        .callback(callback)
        .build()
    )
    helper.writableDatabase.close()
    helper.close()

    val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
      .addMigrations(AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10, AppDatabase.MIGRATION_10_11)
      .allowMainThreadQueries()
      .build()
    try {
      val migratedTask = migratedDb.downloadDao().getDownloadById(77L)
      assertNotNull(migratedTask)
      assertEquals("Mookuthi_Amman_2.mkv", migratedTask!!.fileName)
      assertEquals(3425236418L, migratedTask.fileSize)
      assertEquals(DownloadStatus.COMPLETED, migratedTask.status)
      assertEquals("", migratedTask.finalUri)

      val history = migratedDb.downloadDao().getHistoryForTask(77L)
      assertNotNull(history)
      assertEquals("/storage/emulated/0/Download/Mookuthi_Amman_2.mkv", history!!.filePath)
    } finally {
      migratedDb.close()
      dbFile.delete()
    }
  }

  @Test
  fun testSingleConnectionInternalDownloadPersistsFinalUriAndSupportsOpenShareRenameRemoveDelete() = runBlocking {
    val realAppDownloads = File(context.getExternalFilesDir(null) ?: context.filesDir, "Downloads").apply { mkdirs() }
    val server = MockWebServer()
    val payload = "MKV_SINGLE_CONN_PAYLOAD_TEST_BYTES".repeat(64).toByteArray()
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Length", payload.size)
        .setHeader("Content-Type", "video/x-matroska")
        .setBody(Buffer().write(payload))
    )
    server.start()
    try {
      val taskId = repository.addDownload(
        url = server.url("/movie_sample.mkv").toString(),
        fileName = "movie_sample.mkv",
        connectionCount = 1
      )
      val task = repository.getDownloadById(taskId)!!
      val engine = HttpDownloadEngine()
      val result = engine.downloadWithSegments(task, realAppDownloads, repository) {}
      assertTrue(result is DownloadResult.Success)
      val success = result as DownloadResult.Success
      val actualParent = File(success.filePath).parentFile?.absolutePath ?: realAppDownloads.absolutePath

      val updatedAfterSingleConn = repository.getDownloadById(taskId)!!
      assertEquals(realAppDownloads.absolutePath, updatedAfterSingleConn.downloadDirectory)

      repository.completeDownload(taskId, success.history, actualParent)
      val completedTask = repository.getDownloadById(taskId)!!
      assertEquals(DownloadStatus.COMPLETED, completedTask.status)
      assertEquals(success.filePath, completedTask.finalUri)
      assertEquals(actualParent, completedTask.downloadDirectory)

      // Verify FileProvider Open & Share intent
      val check = DownloadFileResolver.resolveAndVerifyTask(
        context = context,
        task = completedTask,
        history = repository.getHistoryForTask(taskId),
        defaultDownloadDir = realAppDownloads
      )
      assertTrue(check is AvailabilityCheckResult.Available)
      val target = (check as AvailabilityCheckResult.Available).target as ResolvedDownloadTarget.LocalFile
      assertEquals(payload.size.toLong(), target.sizeBytes)

      val openIntent = FileActionHelper.buildOpenIntent(context, target)
      assertNotNull(openIntent)
      assertEquals(Intent.ACTION_VIEW, openIntent!!.action)
      assertEquals("content", openIntent.data?.scheme)
      assertTrue(openIntent.data.toString().contains("${context.packageName}.fileprovider"))
      assertEquals("video/x-matroska", openIntent.type)
      assertTrue((openIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

      val shareIntent = FileActionHelper.buildShareIntent(context, target)
      assertNotNull(shareIntent)
      assertEquals(Intent.ACTION_SEND, shareIntent!!.action)
      assertTrue((shareIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

      // Rename preserves extension, updates disk + re-resolves
      val renameRes = DownloadFileResolver.renameResolvedTarget(context, target, "Movie_Final_Renamed")
      assertTrue(renameRes is RenameTargetResult.Success)
      val renamed = renameRes as RenameTargetResult.Success
      assertEquals("Movie_Final_Renamed.mkv", renamed.newDisplayName)
      assertTrue(File(renamed.newFinalUri).exists())
      assertFalse(target.file.exists())

      repository.updateDownload(
        completedTask.copy(
          fileName = renamed.newDisplayName,
          finalUri = renamed.newFinalUri,
          downloadDirectory = renamed.newDownloadDirectory
        )
      )

      // Remove from Downloads List preserves the physical file on disk
      val coordinator = DownloadCoordinator(
        repository = repository,
        downloadEngine = engine,
        notificationHelper = DownloadNotificationHelper(context),
        networkMonitor = networkMonitor,
        destinationDirProvider = { realAppDownloads },
        serviceStarter = { true },
        recoveryScheduler = {}
      )
      coordinator.removeCompletedTaskFromList(taskId)
      for (i in 0..40) {
        if (repository.getDownloadById(taskId) == null) break
        delay(25)
      }
      assertNull(repository.getDownloadById(taskId))
      val survivingFile = File(renamed.newFinalUri)
      assertTrue("Removing from list must preserve physical file", survivingFile.exists())

      // Delete resolved target removes physical file cleanly
      val deleted = DownloadFileResolver.deleteResolvedTarget(
        context,
        ResolvedDownloadTarget.LocalFile(survivingFile, survivingFile.name, survivingFile.length(), "video/x-matroska")
      )
      assertTrue(deleted)
      assertFalse(survivingFile.exists())
    } finally {
      server.shutdown()
      File(realAppDownloads, "movie_sample.mkv").delete()
      File(realAppDownloads, "Movie_Final_Renamed.mkv").delete()
    }
  }

  @Test
  fun testSafContentUriPublishVerifyOpenShareRenameAndDelete() = runBlocking {
    val authority = "com.test.saf.completed.provider"
    val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "downloads_tree")
    val safBackingDir = File(appDownloadDir, "saf_backing").apply { mkdirs() }
    val provider = MockSafDocumentProvider(authority, safBackingDir)
    provider.attachInfo(context, ProviderInfo().apply { this.authority = authority })
    ShadowContentResolver.registerProviderInternal(authority, provider)

    context.contentResolver.takePersistableUriPermission(
      treeUri,
      Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    )

    val staged = File(appDownloadDir, "saf_movie_staging.mkv")
    val bytes = "SAF_DOCUMENT_PAYLOAD_12345".repeat(200).toByteArray()
    staged.writeBytes(bytes)

    val publishRes = SafStorageHelper.publishFile(
      context = context,
      stagedFile = staged,
      targetTreeUriString = treeUri.toString(),
      suggestedFileName = "Mookuthi_Amman_2.mkv",
      conflictPolicy = "RENAME"
    )
    assertTrue("Expected SAF publish success, got $publishRes", publishRes is FileResult.Success)
    val publishedUriStr = (publishRes as FileResult.Success).uriString
    assertTrue(publishedUriStr.startsWith("content://"))

    val task = DownloadTaskEntity(
      id = 501L,
      url = "https://example.com/Mookuthi_Amman_2.mkv",
      fileName = "Mookuthi_Amman_2.mkv",
      fileSize = bytes.size.toLong(),
      downloadedBytes = bytes.size.toLong(),
      mimeType = "video/x-matroska",
      status = DownloadStatus.COMPLETED,
      downloadDirectory = treeUri.toString(),
      finalUri = publishedUriStr
    )

    val check = DownloadFileResolver.resolveAndVerifyTask(
      context = context,
      task = task,
      defaultDownloadDir = appDownloadDir,
      defaultStorageTreeUri = treeUri.toString()
    )
    assertTrue("Expected Available, got $check", check is AvailabilityCheckResult.Available)
    val resolved = (check as AvailabilityCheckResult.Available).target
    assertTrue(resolved is ResolvedDownloadTarget.ContentUri)
    assertEquals(bytes.size.toLong(), resolved.sizeBytes)

    // Open & Share intents use the SAF content:// URI directly
    val openIntent = FileActionHelper.buildOpenIntent(context, resolved)
    assertNotNull(openIntent)
    assertEquals(publishedUriStr, openIntent!!.data.toString())
    assertTrue((openIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

    val shareIntent = FileActionHelper.buildShareIntent(context, resolved)
    assertNotNull(shareIntent)
    val sharedStreamUri = shareIntent!!.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    assertEquals(Uri.parse(publishedUriStr), sharedStreamUri)

    // Rename & Delete via SAF provider
    val renameRes = DownloadFileResolver.renameResolvedTarget(context, resolved, "Mookuthi_Renamed")
    assertTrue("Expected SAF rename success, got $renameRes", renameRes is RenameTargetResult.Success)
    val renamedUri = Uri.parse((renameRes as RenameTargetResult.Success).newFinalUri)
    val recheck = DownloadFileResolver.verifyContentUri(context, renamedUri)
    assertNotNull(recheck)
    assertEquals("Mookuthi_Renamed.mkv", recheck!!.displayName)

    val deleted = DownloadFileResolver.deleteResolvedTarget(context, recheck)
    assertTrue(deleted)
    assertNull(DownloadFileResolver.verifyContentUri(context, renamedUri))
  }

  @Test
  fun testMediaStoreContentUriOpenAndVerify() {
    val authority = MediaStore.AUTHORITY
    val mediaBackingFile = File(appDownloadDir, "ms_trailer.mp4").apply {
      writeBytes("MEDIA_STORE_MP4_BYTES".repeat(50).toByteArray())
    }
    val mediaProvider = MockMediaProvider(mediaBackingFile, "ms_trailer.mp4", "video/mp4")
    mediaProvider.attachInfo(context, ProviderInfo().apply { this.authority = authority })
    ShadowContentResolver.registerProviderInternal(authority, mediaProvider)

    val mediaUri = Uri.parse("content://media/external/downloads/42")
    val task = DownloadTaskEntity(
      id = 602L,
      url = "https://example.com/ms_trailer.mp4",
      fileName = "ms_trailer.mp4",
      fileSize = mediaBackingFile.length(),
      downloadedBytes = mediaBackingFile.length(),
      mimeType = "video/mp4",
      status = DownloadStatus.COMPLETED,
      downloadDirectory = mediaUri.toString(),
      finalUri = mediaUri.toString()
    )

    val check = DownloadFileResolver.resolveAndVerifyTask(
      context = context,
      task = task,
      defaultDownloadDir = appDownloadDir
    )
    assertTrue(check is AvailabilityCheckResult.Available)
    val resolved = (check as AvailabilityCheckResult.Available).target as ResolvedDownloadTarget.ContentUri
    assertTrue(resolved.isMediaStore)
    assertEquals(mediaBackingFile.length(), resolved.sizeBytes)

    val openIntent = FileActionHelper.buildOpenIntent(context, resolved)
    assertNotNull(openIntent)
    assertEquals(mediaUri, openIntent!!.data)
    assertEquals("video/mp4", openIntent.type)
    assertTrue((openIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
  }

  @Test
  fun testLegacySanitizedTorrentMismatchRecoversRealFileAndRejectsTempFiles() = runBlocking {
    val torrentSubfolder = File(appDownloadDir, "Mookuthi Amman 2 (2025) [1080p]").apply { mkdirs() }
    val rawMovieFile = File(torrentSubfolder, "Mookuthi Amman 2 (2025)[HDRip - x264 - Tamil].mkv").apply {
      writeBytes("TORRENT_VIDEO_DATA".repeat(120).toByteArray())
    }
    File(appDownloadDir, "Mookuthi_Amman_2_tmp_88.tmp").writeBytes("PARTIAL_TMP".toByteArray())

    val legacyTask = DownloadTaskEntity(
      id = 88L,
      url = "magnet:?xt=urn:btih:abcdefabcdefabcdefabcdefabcdefabcdefabcd",
      fileName = "Mookuthi_Amman_2_2025_HDRip_-_x264_-_Tamil_.mkv",
      fileSize = rawMovieFile.length(),
      downloadedBytes = rawMovieFile.length(),
      mimeType = "video/x-matroska",
      status = DownloadStatus.COMPLETED,
      downloadDirectory = "",
      finalUri = "",
      taskType = "TORRENT_FILE"
    )

    val check = DownloadFileResolver.resolveAndVerifyTask(
      context = context,
      task = legacyTask,
      torrentRelativePaths = listOf("Mookuthi Amman 2 (2025) [1080p]/Mookuthi Amman 2 (2025)[HDRip - x264 - Tamil].mkv"),
      defaultDownloadDir = appDownloadDir
    )
    assertTrue("Expected legacy torrent file recovery, got $check", check is AvailabilityCheckResult.Available)
    val available = check as AvailabilityCheckResult.Available
    assertTrue(available.needsRepair)
    assertEquals(rawMovieFile.absolutePath, available.target.storageReference)

    val tmpTask = DownloadTaskEntity(
      id = 89L,
      url = "https://example.com/partial.tmp",
      fileName = "Mookuthi_Amman_2_tmp_88.tmp",
      fileSize = 11L,
      downloadedBytes = 11L,
      status = DownloadStatus.COMPLETED,
      finalUri = File(appDownloadDir, "Mookuthi_Amman_2_tmp_88.tmp").absolutePath
    )
    val tmpCheck = DownloadFileResolver.resolveAndVerifyTask(
      context = context,
      task = tmpTask,
      defaultDownloadDir = appDownloadDir
    )
    assertTrue("Temp file must never verify as completed target", tmpCheck is AvailabilityCheckResult.Missing)
  }

  @Test
  fun testGenuineMissingFileDisplaysFileMissingStatusAndLocateActionNeverFakesPresence() {
    val missingTask = DownloadTaskEntity(
      id = 909L,
      url = "https://example.com/Mookuthi_Amman_2.mkv",
      fileName = "Mookuthi_Amman_2.mkv",
      fileSize = 3_425_236_418L,
      downloadedBytes = 3_425_236_418L,
      mimeType = "video/x-matroska",
      status = DownloadStatus.COMPLETED,
      downloadDirectory = appDownloadDir.absolutePath,
      finalUri = File(appDownloadDir, "does_not_exist.mkv").absolutePath
    )

    val check = DownloadFileResolver.resolveAndVerifyTask(
      context = context,
      task = missingTask,
      history = DownloadHistoryEntity(
        id = 1L,
        downloadTaskId = 909L,
        fileName = "Mookuthi_Amman_2.mkv",
        fileSize = 3_425_236_418L,
        completedAt = System.currentTimeMillis(),
        filePath = File(appDownloadDir, "also_missing.mkv").absolutePath,
        downloadDuration = 12000L
      ),
      defaultDownloadDir = appDownloadDir
    )
    assertTrue(check is AvailabilityCheckResult.Missing)

    var locatedTaskId: Long? = null
    composeRule.setContent {
      MyApplicationTheme(darkTheme = false) {
        DownloadsScreen(
          state = DownloadUiState(
            allDownloads = listOf(missingTask),
            completedDownloads = listOf(missingTask),
            missingFileTaskIds = setOf(missingTask.id)
          ),
          onPauseResume = { _, _ -> },
          onCancel = {},
          onLocateFile = { locatedTaskId = it.id }
        )
      }
    }

    composeRule.onNodeWithText("Mookuthi_Amman_2.mkv").assertIsDisplayed()
    composeRule.onNodeWithText("File missing or moved from storage").assertIsDisplayed()
    composeRule.onNodeWithTag("btn_locate_${missingTask.id}").assertIsDisplayed().performClick()
    assertEquals(missingTask.id, locatedTaskId)
  }

  private class MockSafDocumentProvider(
    private val authority: String,
    private val rootDir: File
  ) : ContentProvider() {
    private val docs = linkedMapOf<String, File>()
    private var seq = 1

    init {
      docs["downloads_tree"] = rootDir
    }

    override fun onCreate(): Boolean = true

    private fun extractDocId(uri: Uri): String {
      return try {
        DocumentsContract.getDocumentId(uri)
      } catch (_: Throwable) {
        DocumentsContract.getTreeDocumentId(uri)
      }
    }

    private fun rowValuesFor(cols: Array<out String>, docId: String, file: File): Array<Any?> {
      val flags = if (file.isDirectory) {
        DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE or
          DocumentsContract.Document.FLAG_SUPPORTS_RENAME or
          DocumentsContract.Document.FLAG_SUPPORTS_DELETE
      } else {
        DocumentsContract.Document.FLAG_SUPPORTS_WRITE or
          DocumentsContract.Document.FLAG_SUPPORTS_RENAME or
          DocumentsContract.Document.FLAG_SUPPORTS_DELETE
      }
      return Array(cols.size) { index ->
        when (cols[index]) {
          DocumentsContract.Document.COLUMN_DOCUMENT_ID -> docId
          DocumentsContract.Document.COLUMN_DISPLAY_NAME, OpenableColumns.DISPLAY_NAME -> file.name
          DocumentsContract.Document.COLUMN_MIME_TYPE ->
            if (file.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else "video/x-matroska"
          DocumentsContract.Document.COLUMN_SIZE, OpenableColumns.SIZE -> file.length()
          DocumentsContract.Document.COLUMN_FLAGS -> flags
          else -> null
        }
      }
    }

    override fun query(
      uri: Uri,
      projection: Array<out String>?,
      selection: String?,
      selectionArgs: Array<out String>?,
      sortOrder: String?
    ): Cursor {
      val cols = projection ?: arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_FLAGS,
        OpenableColumns.DISPLAY_NAME,
        OpenableColumns.SIZE
      )
      val cursor = MatrixCursor(cols)
      if (uri.toString().endsWith("/children")) {
        docs.entries.filter { it.key != "downloads_tree" && it.value.exists() }.forEach { (id, f) ->
          cursor.addRow(rowValuesFor(cols, id, f))
        }
      } else {
        val docId = extractDocId(uri)
        val file = docs[docId]
        if (file != null && file.exists()) {
          cursor.addRow(rowValuesFor(cols, docId, file))
        }
      }
      return cursor
    }

    override fun getType(uri: Uri): String? {
      val f = docs[extractDocId(uri)] ?: return null
      return if (f.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else "video/x-matroska"
    }

    override fun openAssetFile(uri: Uri, mode: String): android.content.res.AssetFileDescriptor? {
      val f = docs[extractDocId(uri)] ?: throw java.io.FileNotFoundException()
      val pfdMode = if (mode.contains("w")) {
        ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
      } else {
        ParcelFileDescriptor.MODE_READ_ONLY
      }
      val pfd = ParcelFileDescriptor.open(f, pfdMode)
      return android.content.res.AssetFileDescriptor(pfd, 0, android.content.res.AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
      val bundle = Bundle()
      when (method) {
        "android:createDocument" -> {
          val parentUri = extras?.getParcelable("uri", Uri::class.java)
          val parentFile = parentUri?.let { docs[extractDocId(it)] } ?: rootDir
          val name = extras?.getString(DocumentsContract.Document.COLUMN_DISPLAY_NAME) ?: "file.bin"
          val target = File(parentFile, name).apply { createNewFile() }
          val newDocId = "doc_${seq++}"
          docs[newDocId] = target
          val newUri = DocumentsContract.buildDocumentUriUsingTree(
            DocumentsContract.buildTreeDocumentUri(authority, "downloads_tree"),
            newDocId
          )
          bundle.putParcelable("uri", newUri)
          return bundle
        }
        "android:renameDocument" -> {
          val targetUri = extras?.getParcelable("uri", Uri::class.java) ?: return null
          val docId = extractDocId(targetUri)
          val oldFile = docs[docId] ?: return null
          val newName = extras.getString(DocumentsContract.Document.COLUMN_DISPLAY_NAME) ?: return null
          val renamed = File(oldFile.parentFile, newName)
          if (oldFile.renameTo(renamed)) {
            docs[docId] = renamed
            val newUri = DocumentsContract.buildDocumentUriUsingTree(
              DocumentsContract.buildTreeDocumentUri(authority, "downloads_tree"),
              docId
            )
            bundle.putParcelable("uri", newUri)
            return bundle
          }
        }
        "android:deleteDocument" -> {
          val targetUri = extras?.getParcelable("uri", Uri::class.java) ?: return null
          val docId = extractDocId(targetUri)
          val file = docs.remove(docId)
          file?.delete()
          return bundle
        }
      }
      return super.call(method, arg, extras)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
      val docId = extractDocId(uri)
      return if (docs.remove(docId)?.delete() == true) 1 else 0
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
  }

  private class MockMediaProvider(
    private val backingFile: File,
    private val displayName: String,
    private val mimeType: String
  ) : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
      uri: Uri,
      projection: Array<out String>?,
      selection: String?,
      selectionArgs: Array<out String>?,
      sortOrder: String?
    ): Cursor {
      val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
      val cursor = MatrixCursor(cols)
      if (backingFile.exists()) {
        cursor.addRow(
          Array<Any?>(cols.size) { index ->
            when (cols[index]) {
              OpenableColumns.DISPLAY_NAME -> displayName
              OpenableColumns.SIZE -> backingFile.length()
              MediaStore.MediaColumns.MIME_TYPE -> mimeType
              else -> null
            }
          }
        )
      }
      return cursor
    }

    override fun getType(uri: Uri): String = mimeType

    override fun openAssetFile(uri: Uri, mode: String): android.content.res.AssetFileDescriptor? {
      if (!backingFile.exists()) return null
      val pfd = ParcelFileDescriptor.open(backingFile, ParcelFileDescriptor.MODE_READ_ONLY)
      return android.content.res.AssetFileDescriptor(pfd, 0, backingFile.length())
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
  }
}
