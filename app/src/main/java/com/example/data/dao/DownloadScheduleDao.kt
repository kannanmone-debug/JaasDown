package com.example.data.dao

import androidx.room.*
import com.example.data.entity.DownloadScheduleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadScheduleDao {
  @Query("SELECT * FROM download_schedules ORDER BY scheduledAt ASC")
  fun getAllSchedules(): Flow<List<DownloadScheduleEntity>>

  @Query("SELECT * FROM download_schedules WHERE id = :id")
  suspend fun getScheduleById(id: Long): DownloadScheduleEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSchedule(schedule: DownloadScheduleEntity): Long

  @Update
  suspend fun updateSchedule(schedule: DownloadScheduleEntity)

  @Query("DELETE FROM download_schedules WHERE id = :id")
  suspend fun deleteSchedule(id: Long)

  @Query("UPDATE download_schedules SET status = :status WHERE id = :id")
  suspend fun updateStatus(id: Long, status: String)
}
