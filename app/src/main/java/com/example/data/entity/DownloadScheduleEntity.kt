package com.example.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "download_schedules",
  indices = [Index(value = ["status", "scheduledAt"])]
)
data class DownloadScheduleEntity(
  @PrimaryKey(autoGenerate = true)
  val id: Long = 0L,
  val sourceUrl: String,
  val filename: String,
  val destinationUri: String = "",
  val scheduledAt: Long,
  val createdAt: Long = System.currentTimeMillis(),
  val priority: Int = 0,
  val networkConstraint: String = "ANY", // ANY, WIFI, UNMETERED
  val chargingRequired: Boolean = false,
  val retryLimit: Int = 3,
  val retryCount: Int = 0,
  val status: String = "SCHEDULED", // SCHEDULED, WAITING_NETWORK, WAITING_WIFI, WAITING_CHARGING, QUEUED, DOWNLOADING, COMPLETED, FAILED, PAUSED, CANCELLED
  val uniqueWorkName: String = "",
  val relatedDownloadTaskId: Long = 0L
)
