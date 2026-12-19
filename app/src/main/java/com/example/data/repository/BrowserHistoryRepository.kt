package com.example.data.repository

import com.example.data.dao.BrowserHistoryDao
import com.example.data.entity.BrowserHistoryEntity
import kotlinx.coroutines.flow.Flow

class BrowserHistoryRepository(private val dao: BrowserHistoryDao) {

  fun observeHistory(): Flow<List<BrowserHistoryEntity>> = dao.observeHistory()

  fun searchHistory(query: String): Flow<List<BrowserHistoryEntity>> = dao.searchHistory(query)

  suspend fun recordVisit(url: String, title: String) {
    if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
      return
    }
    dao.insertHistory(
      BrowserHistoryEntity(
        url = url,
        title = title.ifBlank { url },
        visitedAt = System.currentTimeMillis()
      )
    )
  }

  suspend fun deleteEntry(id: Long) {
    dao.deleteById(id)
  }

  suspend fun clearAll() {
    dao.clearHistory()
  }
}
