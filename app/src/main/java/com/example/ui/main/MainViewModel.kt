package com.example.ui.main

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class DownloadTaskUi(
  val id: String,
  val fileName: String,
  val url: String,
  val progress: Float, // 0.0 to 1.0
  val speed: String,
  val size: String,
  val status: DownloadStatus
)

enum class DownloadStatus {
  DOWNLOADING, PAUSED, COMPLETED, FAILED, QUEUED
}

data class DashboardState(
  val totalDownloads: Int = 12,
  val activeDownloads: Int = 2,
  val completedDownloads: Int = 9,
  val failedDownloads: Int = 1,
  val totalStorage: String = "4.2 GB",
  val currentSpeed: String = "3.8 MB/s",
  val isDarkMode: Boolean = false,
  val downloadQueue: List<DownloadTaskUi> = listOf(
    DownloadTaskUi("1", "Ubuntu_24.04_LTS.iso", "https://releases.ubuntu.com/24.04/ubuntu.iso", 0.65f, "2.4 MB/s", "2.8 GB", DownloadStatus.DOWNLOADING),
    DownloadTaskUi("2", "Android_Studio_Koala.tar.gz", "https://redirector.gvt1.com/android/studio.tar.gz", 0.28f, "1.4 MB/s", "1.1 GB", DownloadStatus.DOWNLOADING),
    DownloadTaskUi("3", "Big_Buck_Bunny_1080p.mp4", "https://test-videos.co.uk/vids/big_buck_bunny.mp4", 0.0f, "0 KB/s", "640 MB", DownloadStatus.QUEUED)
  ),
  val isAddDialogVisible: Boolean = false
)

class MainViewModel : ViewModel() {
  private val _state = MutableStateFlow(DashboardState())
  val state: StateFlow<DashboardState> = _state.asStateFlow()

  fun toggleTheme() {
    _state.update { it.copy(isDarkMode = !it.isDarkMode) }
  }

  fun showAddDialog(show: Boolean) {
    _state.update { it.copy(isAddDialogVisible = show) }
  }

  fun addNewDownload(url: String, fileName: String) {
    val newTask = DownloadTaskUi(
      id = System.currentTimeMillis().toString(),
      fileName = fileName.ifBlank { "Download_${System.currentTimeMillis()}" },
      url = url,
      progress = 0.0f,
      speed = "1.2 MB/s",
      size = "150 MB",
      status = DownloadStatus.QUEUED
    )
    _state.update {
      it.copy(
        downloadQueue = listOf(newTask) + it.downloadQueue,
        totalDownloads = it.totalDownloads + 1,
        activeDownloads = it.activeDownloads + 1,
        isAddDialogVisible = false
      )
    }
  }

  fun pauseResumeDownload(id: String) {
    _state.update { currentState ->
      val updated = currentState.downloadQueue.map { task ->
        if (task.id == id) {
          val newStatus = if (task.status == DownloadStatus.DOWNLOADING) DownloadStatus.PAUSED else DownloadStatus.DOWNLOADING
          task.copy(status = newStatus)
        } else task
      }
      currentState.copy(downloadQueue = updated)
    }
  }

  fun cancelDownload(id: String) {
    _state.update { currentState ->
      val updated = currentState.downloadQueue.filter { it.id != id }
      currentState.copy(downloadQueue = updated, activeDownloads = maxOf(0, currentState.activeDownloads - 1))
    }
  }
}
