package com.example.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "download_segments",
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
data class DownloadSegmentEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val downloadTaskId: Long,
  val segmentIndex: Int,
  val startByte: Long,
  val endByte: Long,
  val downloadedBytes: Long = 0L,
  val status: String = "QUEUED",
  val temporaryFilePath: String = ""
)
