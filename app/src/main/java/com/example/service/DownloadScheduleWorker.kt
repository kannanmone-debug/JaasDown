package com.example.service

import android.content.Context
import androidx.work.*
import com.example.JaasApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class DownloadScheduleWorker(
  appContext: Context,
  workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    const val KEY_SCHEDULE_ID = "schedule_id"
    const val KEY_URL = "schedule_url"
    const val KEY_FILENAME = "schedule_filename"
    const val KEY_DESTINATION = "schedule_destination"

    fun scheduleWork(
      context: Context,
      scheduleId: Long,
      url: String,
      filename: String,
      destination: String,
      delayMillis: Long,
      networkConstraint: String,
      chargingRequired: Boolean
    ): String {
      val constraints = Constraints.Builder().apply {
        when (networkConstraint) {
          "WIFI" -> setRequiredNetworkType(NetworkType.UNMETERED)
          "UNMETERED" -> setRequiredNetworkType(NetworkType.UNMETERED)
          else -> setRequiredNetworkType(NetworkType.CONNECTED)
        }
        if (chargingRequired) {
          setRequiresCharging(true)
        }
      }.build()

      val inputData = workDataOf(
        KEY_SCHEDULE_ID to scheduleId,
        KEY_URL to url,
        KEY_FILENAME to filename,
        KEY_DESTINATION to destination
      )

      val workName = "download_schedule_$scheduleId"
      val request = OneTimeWorkRequestBuilder<DownloadScheduleWorker>()
        .setConstraints(constraints)
        .setInitialDelay(delayMillis.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
        .setInputData(inputData)
        .addTag("download_schedule")
        .build()

      WorkManager.getInstance(context).enqueueUniqueWork(
        workName,
        ExistingWorkPolicy.REPLACE,
        request
      )

      return workName
    }

    fun cancelWork(context: Context, workName: String) {
      if (workName.isNotBlank()) {
        WorkManager.getInstance(context).cancelUniqueWork(workName)
      }
    }
  }

  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    val scheduleId = inputData.getLong(KEY_SCHEDULE_ID, -1L)
    val url = inputData.getString(KEY_URL) ?: return@withContext Result.failure()
    val filename = inputData.getString(KEY_FILENAME) ?: "download"
    val destination = inputData.getString(KEY_DESTINATION) ?: ""

    val app = applicationContext as? JaasApplication ?: return@withContext Result.failure()
    val scheduleRepo = app.scheduleRepository
    val schedule = scheduleRepo.getScheduleById(scheduleId) ?: return@withContext Result.success()

    if (schedule.status == "CANCELLED" || schedule.status == "COMPLETED") {
      return@withContext Result.success()
    }

    scheduleRepo.updateStatus(scheduleId, "QUEUED")

    try {
      app.coordinator.enqueueDownload(url, filename)
      scheduleRepo.updateStatus(scheduleId, "COMPLETED")
      Result.success()
    } catch (e: Exception) {
      val newRetryCount = schedule.retryCount + 1
      if (newRetryCount <= schedule.retryLimit) {
        scheduleRepo.updateSchedule(schedule.copy(retryCount = newRetryCount, status = "WAITING_NETWORK"))
        Result.retry()
      } else {
        scheduleRepo.updateStatus(scheduleId, "FAILED")
        Result.failure()
      }
    }
  }
}
