package com.example.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "download_history",
  foreignKeys = [
    ForeignKey(
      entity = DownloadTaskEntity::class,
      parentColumns = ["id"],
      childColumns = ["downloadTaskId"],
      onDelete = ForeignKey.CASCADE
    )
  ],
  indices = [Index(value = ["downloadTaskId"])]
)
data class DownloadHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val downloadTaskId: Long,
  val fileName: String,
  val fileSize: Long,
  val completedAt: Long = System.currentTimeMillis(),
  val filePath: String,
  val downloadDuration: Long
)
