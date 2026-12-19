package com.example.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.entity.TorrentFileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TorrentDao {

  @Query("SELECT * FROM torrent_files WHERE taskId = :taskId ORDER BY fileIndex ASC")
  fun observeFilesForTask(taskId: Long): Flow<List<TorrentFileEntity>>

  @Query("SELECT * FROM torrent_files ORDER BY taskId ASC, fileIndex ASC")
  fun observeAllTorrentFiles(): Flow<List<TorrentFileEntity>>

  @Query("SELECT * FROM torrent_files WHERE taskId = :taskId ORDER BY fileIndex ASC")
  suspend fun getFilesForTask(taskId: Long): List<TorrentFileEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertFiles(files: List<TorrentFileEntity>)

  @Query("UPDATE torrent_files SET priority = :priority WHERE taskId = :taskId AND fileIndex = :fileIndex")
  suspend fun updateFilePriority(taskId: Long, fileIndex: Int, priority: Int)

  @Query("UPDATE torrent_files SET downloadedBytes = :downloadedBytes WHERE taskId = :taskId AND fileIndex = :fileIndex")
  suspend fun updateFileProgress(taskId: Long, fileIndex: Int, downloadedBytes: Long)

  @Query("DELETE FROM torrent_files WHERE taskId = :taskId")
  suspend fun deleteFilesForTask(taskId: Long)

  @Transaction
  suspend fun replaceFilesForTask(taskId: Long, files: List<TorrentFileEntity>) {
    deleteFilesForTask(taskId)
    if (files.isNotEmpty()) {
      insertFiles(files)
    }
  }
}
