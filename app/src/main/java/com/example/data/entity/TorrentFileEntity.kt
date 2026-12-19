package com.example.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "torrent_files",
  indices = [
    Index(value = ["taskId", "fileIndex"], unique = true)
  ]
)
data class TorrentFileEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val taskId: Long,
  val fileIndex: Int,
  val relativePath: String,
  val sizeBytes: Long,
  val downloadedBytes: Long = 0L,
  val priority: Int = 4 // 0=IGNORE, 1=LOW, 4=DEFAULT, 7=TOP_PRIORITY
) {
  val isSelected: Boolean
    get() = priority > 0
}
