package com.example.ui.scheduler

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.JaasApplication
import com.example.data.entity.DownloadScheduleEntity
import com.example.service.DownloadScheduleWorker
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ScheduleUiState(
  val schedules: List<DownloadScheduleEntity> = emptyList(),
  val isAddDialogVisible: Boolean = false,
  val editScheduleTarget: DownloadScheduleEntity? = null
)

class DownloadScheduleViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as JaasApplication
  private val repository = app.scheduleRepository

  private val _isAddDialogVisible = MutableStateFlow(false)
  private val _editScheduleTarget = MutableStateFlow<DownloadScheduleEntity?>(null)

  val uiState: StateFlow<ScheduleUiState> = combine(
    repository.allSchedules,
    _isAddDialogVisible,
    _editScheduleTarget
  ) { schedules, showDialog, editTarget ->
    ScheduleUiState(
      schedules = schedules,
      isAddDialogVisible = showDialog,
      editScheduleTarget = editTarget
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = ScheduleUiState()
  )

  fun showAddDialog(show: Boolean) {
    _isAddDialogVisible.value = show
    if (!show) _editScheduleTarget.value = null
  }

  fun editSchedule(schedule: DownloadScheduleEntity) {
    _editScheduleTarget.value = schedule
    _isAddDialogVisible.value = true
  }

  fun createOrUpdateSchedule(
    id: Long = 0L,
    sourceUrl: String,
    filename: String,
    destinationUri: String,
    scheduledAt: Long,
    priority: Int,
    networkConstraint: String,
    chargingRequired: Boolean,
    retryLimit: Int
  ) {
    viewModelScope.launch {
      _isAddDialogVisible.value = false
      _editScheduleTarget.value = null

      if (id > 0L) {
        val existing = repository.getScheduleById(id)
        if (existing != null) {
          DownloadScheduleWorker.cancelWork(getApplication(), existing.uniqueWorkName)
        }
        val updated = DownloadScheduleEntity(
          id = id,
          sourceUrl = sourceUrl,
          filename = filename,
          destinationUri = destinationUri,
          scheduledAt = scheduledAt,
          priority = priority,
          networkConstraint = networkConstraint,
          chargingRequired = chargingRequired,
          retryLimit = retryLimit,
          status = "SCHEDULED"
        )
        val delay = scheduledAt - System.currentTimeMillis()
        val workName = DownloadScheduleWorker.scheduleWork(
          context = getApplication(),
          scheduleId = id,
          url = sourceUrl,
          filename = filename,
          destination = destinationUri,
          delayMillis = delay,
          networkConstraint = networkConstraint,
          chargingRequired = chargingRequired
        )
        repository.updateSchedule(updated.copy(uniqueWorkName = workName))
      } else {
        val entity = DownloadScheduleEntity(
          sourceUrl = sourceUrl,
          filename = filename,
          destinationUri = destinationUri,
          scheduledAt = scheduledAt,
          priority = priority,
          networkConstraint = networkConstraint,
          chargingRequired = chargingRequired,
          retryLimit = retryLimit,
          status = "SCHEDULED"
        )
        val newId = repository.insertSchedule(entity)
        val delay = scheduledAt - System.currentTimeMillis()
        val workName = DownloadScheduleWorker.scheduleWork(
          context = getApplication(),
          scheduleId = newId,
          url = sourceUrl,
          filename = filename,
          destination = destinationUri,
          delayMillis = delay,
          networkConstraint = networkConstraint,
          chargingRequired = chargingRequired
        )
        repository.updateSchedule(entity.copy(id = newId, uniqueWorkName = workName))
      }
    }
  }

  fun cancelSchedule(schedule: DownloadScheduleEntity) {
    viewModelScope.launch {
      DownloadScheduleWorker.cancelWork(getApplication(), schedule.uniqueWorkName)
      repository.updateStatus(schedule.id, "CANCELLED")
    }
  }

  fun deleteSchedule(schedule: DownloadScheduleEntity) {
    viewModelScope.launch {
      DownloadScheduleWorker.cancelWork(getApplication(), schedule.uniqueWorkName)
      repository.deleteSchedule(schedule.id)
    }
  }

  fun startNow(schedule: DownloadScheduleEntity) {
    viewModelScope.launch {
      DownloadScheduleWorker.cancelWork(getApplication(), schedule.uniqueWorkName)
      repository.updateStatus(schedule.id, "QUEUED")
      try {
        app.coordinator.enqueueDownload(schedule.sourceUrl, schedule.filename)
        repository.updateStatus(schedule.id, "COMPLETED")
      } catch (e: Exception) {
        repository.updateStatus(schedule.id, "FAILED")
      }
    }
  }
}
