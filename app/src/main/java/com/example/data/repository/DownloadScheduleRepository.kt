package com.example.data.repository

import com.example.data.dao.DownloadScheduleDao
import com.example.data.entity.DownloadScheduleEntity
import kotlinx.coroutines.flow.Flow

class DownloadScheduleRepository(private val dao: DownloadScheduleDao) {
  val allSchedules: Flow<List<DownloadScheduleEntity>> = dao.getAllSchedules()

  suspend fun getScheduleById(id: Long): DownloadScheduleEntity? = dao.getScheduleById(id)

  suspend fun insertSchedule(schedule: DownloadScheduleEntity): Long = dao.insertSchedule(schedule)

  suspend fun updateSchedule(schedule: DownloadScheduleEntity) = dao.updateSchedule(schedule)

  suspend fun deleteSchedule(id: Long) = dao.deleteSchedule(id)

  suspend fun updateStatus(id: Long, status: String) = dao.updateStatus(id, status)
}
