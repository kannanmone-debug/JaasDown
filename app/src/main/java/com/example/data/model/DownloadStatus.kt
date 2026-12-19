package com.example.data.model

enum class DownloadStatus {
  QUEUED,
  INITIALIZING,
  DOWNLOADING,
  PAUSED,
  COMPLETED,
  FAILED,
  CANCELLED,
  RETRYING
}
