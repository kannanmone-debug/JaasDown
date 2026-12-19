package com.example.ui.torrent

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.JaasApplication
import com.example.data.entity.DownloadTaskEntity
import com.example.data.entity.TorrentFileEntity
import com.example.data.repository.DownloadRepository
import com.example.ui.main.DownloadRuntimeInfo
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TorrentDetailsUiState(
  val task: DownloadTaskEntity? = null,
  val files: List<TorrentFileEntity> = emptyList(),
  val runtimeInfo: DownloadRuntimeInfo? = null
)

class TorrentDetailsViewModel(
  application: Application,
  private val taskId: Long
) : AndroidViewModel(application) {

  private val app = application as JaasApplication
  private val repository: DownloadRepository = app.repository
  private val coordinator = app.coordinator

  val uiState: StateFlow<TorrentDetailsUiState> = combine(
    repository.observeDownloadById(taskId),
    repository.observeFilesForTorrent(taskId),
    coordinator.runtimeInfo
  ) { task, files, runtimeMap ->
    TorrentDetailsUiState(
      task = task,
      files = files,
      runtimeInfo = runtimeMap[taskId]
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = TorrentDetailsUiState()
  )

  fun updateFilePriority(fileIndex: Int, priority: Int) {
    coordinator.updateTorrentFilePriority(taskId, fileIndex, priority)
  }

  fun setDownloadLimit(limitBps: Int) {
    coordinator.setTorrentDownloadLimit(taskId, limitBps)
  }

  fun setUploadLimit(limitBps: Int) {
    coordinator.setTorrentUploadLimit(taskId, limitBps)
  }

  fun setSequentialDownload(enabled: Boolean) {
    coordinator.setSequentialDownload(taskId, enabled)
  }

  fun forceRecheck() {
    coordinator.verifyTorrentPieces(taskId)
  }

  fun forceReannounce() {
    coordinator.forceReannounce(taskId)
  }

  fun updateSeedingPolicies(stopRatio: Float, stopMinutes: Long, uploadLimitBps: Int) {
    coordinator.updateSeedingPolicies(taskId, stopRatio, stopMinutes, uploadLimitBps)
  }

  fun startSeeding() {
    coordinator.startSeeding(taskId)
  }

  fun stopSeeding() {
    coordinator.stopSeeding(taskId)
  }

  fun pauseResume(isPaused: Boolean) {
    if (isPaused) {
      coordinator.resumeTask(taskId)
    } else {
      coordinator.pauseTask(taskId)
    }
  }

  fun cancelTask() {
    coordinator.cancelTask(taskId)
  }

  class Factory(
    private val application: Application,
    private val taskId: Long
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return TorrentDetailsViewModel(application, taskId) as T
    }
  }
}
