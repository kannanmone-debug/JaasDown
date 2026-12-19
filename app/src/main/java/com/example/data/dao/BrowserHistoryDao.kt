package com.example.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.entity.BrowserHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BrowserHistoryDao {

  @Query("SELECT * FROM browser_history ORDER BY visitedAt DESC LIMIT 200")
  fun observeHistory(): Flow<List<BrowserHistoryEntity>>

  @Query("SELECT * FROM browser_history WHERE title LIKE '%' || :query || '%' OR url LIKE '%' || :query || '%' ORDER BY visitedAt DESC LIMIT 200")
  fun searchHistory(query: String): Flow<List<BrowserHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHistory(entry: BrowserHistoryEntity): Long

  @Query("DELETE FROM browser_history WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM browser_history")
  suspend fun clearHistory()
}
