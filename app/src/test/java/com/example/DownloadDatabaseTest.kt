package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.dao.DownloadDao
import com.example.data.database.AppDatabase
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadDatabaseTest {

  private lateinit var db: AppDatabase
  private lateinit var dao: DownloadDao

  @Before
  fun createDb() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    dao = db.downloadDao()
  }

  @After
  fun closeDb() {
    db.close()
  }

  @Test
  fun insertAndReadDownloadTask() = runBlocking {
    val task = DownloadTaskEntity(
      url = "https://example.com/file.zip",
      fileName = "file.zip",
      fileSize = 1024L,
      status = DownloadStatus.QUEUED
    )
    val id = dao.insertDownload(task)
    assertTrue(id > 0)

    val fetched = dao.getDownloadById(id)
    assertNotNull(fetched)
    assertEquals("file.zip", fetched?.fileName)
    assertEquals(DownloadStatus.QUEUED, fetched?.status)
  }

  @Test
  fun testStatusTransitionsAndProgress() = runBlocking {
    val task = DownloadTaskEntity(
      url = "https://example.com/video.mp4",
      fileName = "video.mp4",
      fileSize = 5000L,
      status = DownloadStatus.QUEUED
    )
    val id = dao.insertDownload(task)

    dao.updateProgress(id, DownloadStatus.DOWNLOADING, 2500L, System.currentTimeMillis())
    val updated = dao.getDownloadById(id)
    assertEquals(DownloadStatus.DOWNLOADING, updated?.status)
    assertEquals(2500L, updated?.downloadedBytes)
  }

  @Test
  fun testDeleteDownload() = runBlocking {
    val task = DownloadTaskEntity(
      url = "https://example.com/doc.pdf",
      fileName = "doc.pdf",
      status = DownloadStatus.QUEUED
    )
    val id = dao.insertDownload(task)
    assertNotNull(dao.getDownloadById(id))

    dao.deleteDownloadById(id)
    assertNull(dao.getDownloadById(id))
  }
}
