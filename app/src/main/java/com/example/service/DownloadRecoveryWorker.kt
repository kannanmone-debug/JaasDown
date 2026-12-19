package com.example.service

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.JaasApplication

class DownloadRecoveryWorker(
  appContext: Context,
  workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    return try {
      val app = applicationContext as? JaasApplication
      if (app == null) {
        Log.w(TAG, "Application is not JaasApplication; skipping recovery")
        return Result.success()
      }
      app.networkMonitor.updateState()
      app.coordinator.recoverInterruptedInternal(autoResume = true)
      Result.success()
    } catch (e: Exception) {
      Log.e(TAG, "Recovery worker encountered error", e)
      Result.retry()
    }
  }

  companion object {
    private const val TAG = "DownloadRecoveryWorker"
    private const val UNIQUE_WORK_NAME = "jaas_download_recovery"

    fun scheduleRecovery(context: Context, wifiOnly: Boolean) {
      val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
      val constraints = Constraints.Builder()
        .setRequiredNetworkType(networkType)
        .build()

      val request = OneTimeWorkRequestBuilder<DownloadRecoveryWorker>()
        .setConstraints(constraints)
        .build()

      WorkManager.getInstance(context).enqueueUniqueWork(
        UNIQUE_WORK_NAME,
        ExistingWorkPolicy.REPLACE,
        request
      )
    }

    fun scheduleDelayedStart(context: Context, delayMinutes: Int, wifiOnly: Boolean) {
      val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
      val constraints = Constraints.Builder()
        .setRequiredNetworkType(networkType)
        .build()

      val request = OneTimeWorkRequestBuilder<DownloadRecoveryWorker>()
        .setConstraints(constraints)
        .setInitialDelay(delayMinutes.toLong().coerceIn(1L, 1440L), java.util.concurrent.TimeUnit.MINUTES)
        .build()

      WorkManager.getInstance(context).enqueueUniqueWork(
        UNIQUE_WORK_SCHEDULED,
        ExistingWorkPolicy.REPLACE,
        request
      )
    }

    private const val UNIQUE_WORK_SCHEDULED = "jaas_download_scheduled_start"
  }
}
