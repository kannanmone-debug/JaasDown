package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.DocumentsContract
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.repository.DownloadRepository
import com.example.files.FileCategorizer
import com.example.files.FileCategory
import com.example.files.FileDiscoveryManager
import com.example.files.FileOperationResult
import com.example.files.FileSortField
import com.example.files.FileSource
import com.example.files.ManagedFileItem
import com.example.files.SortOrder
import com.example.ui.files.FilesFilterParams
import com.example.ui.files.FilesViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FileManagerTest {

  private lateinit var context: JaasApplication
  private lateinit var db: AppDatabase
  private lateinit var downloadRepository: DownloadRepository
  private lateinit var jaasDir: File
  private lateinit var manager: FileDiscoveryManager

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    downloadRepository = DownloadRepository(db.downloadDao())
    jaasDir = File(context.cacheDir, "phase7_tests_${System.nanoTime()}").apply { mkdirs() }
    manager = FileDiscoveryManager(
      context = context,
      jaasDownloadsDirProvider = { jaasDir }
    )
  }

  @After
  fun tearDown() {
    db.close()
    jaasDir.deleteRecursively()
  }

  private fun createTestFile(relativePath: String, content: ByteArray, lastModified: Long? = null): File {
    val target = File(jaasDir, relativePath)
    target.parentFile?.mkdirs()
    target.writeBytes(content)
    if (lastModified != null) {
      target.setLastModified(lastModified)
    }
    return target
  }

  private suspend fun waitUntilIdleAnd(predicate: () -> Boolean) {
    for (i in 0 until 40) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (predicate()) return
      delay(50)
    }
  }

  @Test
  fun testFileDiscoverySkipsTempFilesAndHandlesEmptyStorage() = runBlocking {
    // Empty storage first
    val emptyFiles = manager.discoverAllFiles()
    assertTrue(emptyFiles.isEmpty())
    val emptySummary = manager.computeStorageSummary(emptyFiles)
    assertEquals(0L, emptySummary.jaasDownloadsBytes)
    assertEquals(0, emptySummary.categoryCounts[FileCategory.ALL])

    // Populate real files + temp artifacts that must be ignored
    createTestFile("movie.mp4", ByteArray(400))
    createTestFile("SubFolder/guide.pdf", ByteArray(250))
    createTestFile("partial_download_1.tmp", ByteArray(100))
    createTestFile("archive.zip.merging_12345.tmp", ByteArray(100))

    val discovered = manager.discoverAllFiles()
    assertEquals(2, discovered.size)
    assertTrue(discovered.any { it.name == "movie.mp4" && it.storageLocation == "JAAS Downloads" })
    assertTrue(discovered.any { it.name == "guide.pdf" && it.storageLocation == "JAAS Downloads / SubFolder" })
    assertFalse(discovered.any { it.name.endsWith(".tmp") })
  }

  @Test
  fun testAllCategoriesSearchAndSorting() = runBlocking {
    val now = System.currentTimeMillis()
    createTestFile("clip.mp4", ByteArray(500), now - 5000)
    createTestFile("track.mp3", ByteArray(200), now - 4000)
    createTestFile("notes.docx", ByteArray(300), now - 3000)
    createTestFile("spec.pdf", ByteArray(800), now - 2000)
    createTestFile("installer.apk", ByteArray(900), now - 1000)
    createTestFile("bundle.zip", ByteArray(400), now - 6000)
    createTestFile("photo.png", ByteArray(150), now - 7000)
    createTestFile("firmware.bin", ByteArray(600), now - 8000)

    val discovered = manager.discoverAllFiles()
    assertEquals(8, discovered.size)

    // Verify all 10 category filters
    assertEquals(8, FileCategorizer.filterAndSort(discovered, FileCategory.ALL, "", FileSortField.NAME, SortOrder.ASCENDING).size)
    assertEquals(8, FileCategorizer.filterAndSort(discovered, FileCategory.DOWNLOADS, "", FileSortField.NAME, SortOrder.ASCENDING).size)
    assertEquals(1, FileCategorizer.filterAndSort(discovered, FileCategory.VIDEOS, "", FileSortField.NAME, SortOrder.ASCENDING).size)
    assertEquals(1, FileCategorizer.filterAndSort(discovered, FileCategory.MUSIC, "", FileSortField.NAME, SortOrder.ASCENDING).size)
    assertEquals(1, FileCategorizer.filterAndSort(discovered, FileCategory.DOCUMENTS, "", FileSortField.NAME, SortOrder.ASCENDING).size)
    assertEquals(1, FileCategorizer.filterAndSort(discovered, FileCategory.PDF, "", FileSortField.NAME, SortOrder.ASCENDING).size)
    assertEquals(1, FileCategorizer.filterAndSort(discovered, FileCategory.APK, "", FileSortField.NAME, SortOrder.ASCENDING).size)
    assertEquals(1, FileCategorizer.filterAndSort(discovered, FileCategory.ARCHIVES, "", FileSortField.NAME, SortOrder.ASCENDING).size)
    assertEquals(1, FileCategorizer.filterAndSort(discovered, FileCategory.IMAGES, "", FileSortField.NAME, SortOrder.ASCENDING).size)
    assertEquals(1, FileCategorizer.filterAndSort(discovered, FileCategory.OTHER, "", FileSortField.NAME, SortOrder.ASCENDING).size)

    // Search by filename & by extension
    val byName = FileCategorizer.filterAndSort(discovered, FileCategory.ALL, "install", FileSortField.NAME, SortOrder.ASCENDING)
    assertEquals(listOf("installer.apk"), byName.map { it.name })

    val byExt = FileCategorizer.filterAndSort(discovered, FileCategory.ALL, ".pdf", FileSortField.NAME, SortOrder.ASCENDING)
    assertEquals(listOf("spec.pdf"), byExt.map { it.name })

    // Sort by Size DESC
    val bySizeDesc = FileCategorizer.filterAndSort(discovered, FileCategory.ALL, "", FileSortField.SIZE, SortOrder.DESCENDING)
    assertEquals("installer.apk", bySizeDesc.first().name)
    assertEquals("photo.png", bySizeDesc.last().name)

    // Sort by Date DESC
    val byDateDesc = FileCategorizer.filterAndSort(discovered, FileCategory.ALL, "", FileSortField.DATE, SortOrder.DESCENDING)
    assertEquals("installer.apk", byDateDesc.first().name)
    assertEquals("firmware.bin", byDateDesc.last().name)

    // Sort by Type ASC
    val byTypeAsc = FileCategorizer.filterAndSort(discovered, FileCategory.ALL, "", FileSortField.TYPE, SortOrder.ASCENDING)
    assertEquals(8, byTypeAsc.size)
  }

  @Test
  fun testFileOperationsRenameCopyMoveCreateFolderDeleteAndFileProviderShare() = runBlocking {
    val appFilesDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "Downloads").apply { mkdirs() }
    val providerManager = FileDiscoveryManager(context, jaasDownloadsDirProvider = { appFilesDir })
    val shareableFile = File(appFilesDir, "report_share.pdf").apply { writeBytes("PDFDATA".toByteArray()) }

    try {
      val items = providerManager.discoverAllFiles()
      val item = items.first { it.name == "report_share.pdf" }

      // FileProvider URI — must NEVER expose raw file:// URI
      val uri = providerManager.getShareableUri(item)
      assertNotNull(uri)
      assertEquals("content", uri?.scheme)
      assertTrue(uri.toString().contains(providerManager.fileProviderAuthority))

      val openIntent = providerManager.buildOpenIntent(item)
      assertNotNull(openIntent)
      assertEquals(Intent.ACTION_VIEW, openIntent?.action)
      assertTrue((openIntent!!.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

      val singleShare = providerManager.buildShareIntent(listOf(item))
      assertEquals(Intent.ACTION_SEND, singleShare?.action)

      val multiShare = providerManager.buildShareIntent(listOf(item, item))
      assertEquals(Intent.ACTION_SEND_MULTIPLE, multiShare?.action)

      // Create folder
      val folderRes = providerManager.createFolder("SortedDocs", appFilesDir)
      assertTrue(folderRes is FileOperationResult.Success)
      val destFolder = File(appFilesDir, "SortedDocs")
      assertTrue(destFolder.exists() && destFolder.isDirectory)

      // Copy into SortedDocs
      val copyRes = providerManager.copyFile(item, targetLocalDir = destFolder)
      assertTrue(copyRes is FileOperationResult.Success)
      val copied = File(destFolder, "report_share.pdf")
      assertTrue(copied.exists())
      assertTrue(shareableFile.exists())

      // Rename copied file
      val copiedItem = providerManager.discoverAllFiles().first { it.localFile?.absolutePath == copied.absolutePath }
      val renameRes = providerManager.renameFile(copiedItem, "renamed_report.pdf")
      assertTrue(renameRes is FileOperationResult.Success)
      assertTrue(File(destFolder, "renamed_report.pdf").exists())

      // Move back to root
      val renamedItem = providerManager.discoverAllFiles().first { it.name == "renamed_report.pdf" }
      val moveRes = providerManager.moveFile(renamedItem, targetLocalDir = appFilesDir)
      assertTrue(moveRes is FileOperationResult.Success)
      assertTrue(File(appFilesDir, "renamed_report.pdf").exists())
      assertFalse(File(destFolder, "renamed_report.pdf").exists())

      // Delete both
      val toDelete = providerManager.discoverAllFiles().filter {
        it.name == "report_share.pdf" || it.name == "renamed_report.pdf"
      }
      val deleteRes = providerManager.deleteFiles(toDelete)
      assertTrue(deleteRes is FileOperationResult.Success)
      assertFalse(shareableFile.exists())
    } finally {
      appFilesDir.deleteRecursively()
    }
  }

  @Test
  fun testViewModelMultiSelectionSelectAllBulkRenameAndConfirmedDelete() = runBlocking {
    createTestFile("alpha.txt", "AAA".toByteArray())
    createTestFile("beta.txt", "BBB".toByteArray())
    createTestFile("gamma.pdf", "CCC".toByteArray())

    val vm = FilesViewModel(context, manager, downloadRepository)
    waitUntilIdleAnd { !vm.uiState.value.isLoading && vm.uiState.value.visibleFiles.size == 3 }

    // Select single, select all, deselect all
    val firstId = vm.uiState.value.visibleFiles.first().id
    vm.toggleSelection(firstId)
    waitUntilIdleAnd { vm.uiState.value.selectedIds.size == 1 }
    assertEquals(1, vm.uiState.value.selectedIds.size)
    assertTrue(vm.uiState.value.isSelectionMode)

    vm.selectAll()
    waitUntilIdleAnd { vm.uiState.value.selectedIds.size == 3 }
    assertEquals(3, vm.uiState.value.selectedIds.size)

    vm.deselectAll()
    waitUntilIdleAnd { vm.uiState.value.selectedIds.isEmpty() }
    assertTrue(vm.uiState.value.selectedIds.isEmpty())
    assertFalse(vm.uiState.value.isSelectionMode)

    // Bulk rename only the 2 .txt files
    val txtItems = vm.uiState.value.visibleFiles.filter { it.extension == "txt" }
    txtItems.forEach { vm.toggleSelection(it.id) }
    waitUntilIdleAnd { vm.uiState.value.selectedIds.size == 2 }
    vm.requestBulkRename()
    waitUntilIdleAnd { vm.uiState.value.bulkRenameTargets.size == 2 }
    assertEquals(2, vm.uiState.value.bulkRenameTargets.size)
    vm.confirmBulkRename("note")
    waitUntilIdleAnd { vm.uiState.value.visibleFiles.any { it.name == "note_1.txt" } }
    assertTrue(vm.uiState.value.visibleFiles.any { it.name == "note_2.txt" })

    // Confirmed delete — requesting delete stages pendingDeleteItems without deleting yet
    val toDelete = vm.uiState.value.visibleFiles.filter { it.name.startsWith("note_") }
    vm.requestDelete(toDelete)
    waitUntilIdleAnd { vm.uiState.value.pendingDeleteItems.size == 2 }
    assertEquals(2, vm.uiState.value.pendingDeleteItems.size)
    assertEquals(3, vm.uiState.value.visibleFiles.size)

    vm.confirmDelete()
    waitUntilIdleAnd { vm.uiState.value.visibleFiles.size == 1 }
    assertEquals(listOf("gamma.pdf"), vm.uiState.value.visibleFiles.map { it.name })
  }

  @Test
  fun testDuplicateDetectionBySizeAndSha256NeverAutoDeletes() = runBlocking {
    val identicalBytes = "Duplicate payload content 1234567890".toByteArray()
    val sameSizeDifferentBytes = "Different payload content 1234567890".toByteArray()
    assertEquals(identicalBytes.size, sameSizeDifferentBytes.size)

    val dupA = createTestFile("dup_a.bin", identicalBytes)
    val dupB = createTestFile("Sub/dup_b.bin", identicalBytes)
    createTestFile("same_size_unique.bin", sameSizeDifferentBytes)
    createTestFile("unique_size.bin", "Short".toByteArray())

    val items = manager.discoverAllFiles()
    assertEquals(4, items.size)

    val groups = manager.findDuplicates(items)
    assertEquals(1, groups.size)
    assertEquals(2, groups[0].files.size)
    assertEquals(identicalBytes.size.toLong(), groups[0].fileSize)
    // Verify original files still exist (never auto-deleted)
    assertTrue(dupA.exists() && dupB.exists())
  }

  @Test
  fun testLargeFileStreamingSha256AndCopyWithoutMemoryOom() = runBlocking {
    val largeSize = 10 * 1024 * 1024 // 10 MB
    val largeFile = File(jaasDir, "large_archive.zip")
    val chunk = ByteArray(65536) { 0x5A }
    FileOutputStream(largeFile).use { out ->
      repeat(largeSize / chunk.size) { out.write(chunk) }
    }

    val expectedHash = FileCategorizer.computeSha256Streaming(ByteArrayInputStream(ByteArray(largeSize) { 0x5A }))
    val discovered = manager.discoverAllFiles().first { it.name == "large_archive.zip" }
    val actualHash = manager.computeFileSha256(discovered)
    assertEquals(expectedHash, actualHash)

    val backupDir = File(jaasDir, "Backup").apply { mkdirs() }
    val copyRes = manager.copyFile(discovered, targetLocalDir = backupDir)
    assertTrue(copyRes is FileOperationResult.Success)
    val copied = File(backupDir, "large_archive.zip")
    assertEquals(largeSize.toLong(), copied.length())
  }

  @Test
  fun testSafDiscoveryAndPermissionDenialGuidance() = runBlocking {
    val authority = "com.test.saf.provider"
    val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root_tree")

    val mockProvider = object : ContentProvider() {
      override fun onCreate(): Boolean = true
      override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
      ): Cursor {
        val cursor = MatrixCursor(
          arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS
          )
        )
        if (uri.toString().contains("/children")) {
          cursor.addRow(
            arrayOf<Any?>(
              "doc_1",
              "saf_manual.pdf",
              "application/pdf",
              2048L,
              System.currentTimeMillis(),
              DocumentsContract.Document.FLAG_SUPPORTS_RENAME or DocumentsContract.Document.FLAG_SUPPORTS_DELETE
            )
          )
        }
        return cursor
      }

      override fun getType(uri: Uri): String? = null
      override fun insert(uri: Uri, values: ContentValues?): Uri? = null
      override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        throw SecurityException("Permission revoked by user")
      }
      override fun call(method: String, arg: String?, extras: android.os.Bundle?): android.os.Bundle? {
        if (method.contains("delete", ignoreCase = true)) {
          throw SecurityException("Permission revoked by user")
        }
        return super.call(method, arg, extras)
      }
      override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    mockProvider.attachInfo(context, android.content.pm.ProviderInfo().apply {
      this.authority = authority
    })
    org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(authority, mockProvider)

    val safManager = FileDiscoveryManager(
      context = context,
      jaasDownloadsDirProvider = { jaasDir },
      safTreeProvider = { listOf(treeUri) }
    )

    val discovered = safManager.discoverAllFiles()
    val safItem = discovered.firstOrNull { it.source == FileSource.SAF_FOLDER && it.name == "saf_manual.pdf" }
    assertNotNull(safItem)
    assertEquals(FileCategory.PDF, safItem?.category)
    assertTrue(safItem?.canRename == true)

    // Permission denial on delete returns PermissionRequired
    val deleteResult = safManager.deleteFiles(listOf(safItem!!))
    assertTrue(deleteResult is FileOperationResult.PermissionRequired)

    // SAF cancellation guidance in ViewModel
    val vm = FilesViewModel(context, safManager, downloadRepository)
    waitUntilIdleAnd { !vm.uiState.value.isLoading }
    vm.onSafFolderGranted(null)
    waitUntilIdleAnd { vm.uiState.value.permissionGuidanceMessage != null }
    assertNotNull(vm.uiState.value.permissionGuidanceMessage)
    vm.dismissPermissionGuidance()
    waitUntilIdleAnd { vm.uiState.value.permissionGuidanceMessage == null }
    assertNull(vm.uiState.value.permissionGuidanceMessage)
  }

  @Test
  fun testPagingWindowExpandsOnLoadMore() = runBlocking {
    val totalCreated = FilesFilterParams.PAGE_SIZE + 15
    for (i in 1..totalCreated) {
      createTestFile("item_${i.toString().padStart(3, '0')}.txt", byteArrayOf(i.toByte()))
    }

    val vm = FilesViewModel(context, manager, downloadRepository)
    waitUntilIdleAnd { !vm.uiState.value.isLoading && vm.uiState.value.totalFilteredCount == totalCreated }

    assertEquals(FilesFilterParams.PAGE_SIZE, vm.uiState.value.visibleFiles.size)
    assertTrue(vm.uiState.value.hasMorePages)

    vm.loadMore()
    waitUntilIdleAnd { vm.uiState.value.visibleFiles.size == totalCreated }
    assertEquals(totalCreated, vm.uiState.value.visibleFiles.size)
    assertFalse(vm.uiState.value.hasMorePages)
  }
}
