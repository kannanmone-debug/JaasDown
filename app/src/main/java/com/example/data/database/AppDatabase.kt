package com.example.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.dao.BrowserHistoryDao
import com.example.data.dao.DownloadDao
import com.example.data.dao.DownloadScheduleDao
import com.example.data.dao.TorrentDao
import com.example.data.entity.BrowserHistoryEntity
import com.example.data.entity.DownloadHistoryEntity
import com.example.data.entity.DownloadScheduleEntity
import com.example.data.entity.DownloadSegmentEntity
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.entity.TorrentFileEntity
import com.example.data.model.DownloadStatus

@Database(
  entities = [
    DownloadTaskEntity::class,
    DownloadSegmentEntity::class,
    DownloadHistoryEntity::class,
    DownloadSettingsEntity::class,
    BrowserHistoryEntity::class,
    TorrentFileEntity::class,
    DownloadScheduleEntity::class
  ],
  version = 11,
  exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

  abstract fun downloadDao(): DownloadDao
  abstract fun browserHistoryDao(): BrowserHistoryDao
  abstract fun torrentDao(): TorrentDao
  abstract fun downloadScheduleDao(): DownloadScheduleDao

  companion object {
    @Volatile
    private var INSTANCE: AppDatabase? = null

    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `browser_history` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `url` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `visitedAt` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_browser_history_visitedAt` ON `browser_history` (`visitedAt`)")
      }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        val alterStatements = listOf(
          "ALTER TABLE `download_settings` ADD COLUMN `mobileDataAllowed` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_settings` ADD COLUMN `pauseOnMeteredNetwork` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_settings` ADD COLUMN `autoResumeOnNetworkRecovery` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_settings` ADD COLUMN `perDownloadSpeedLimit` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_settings` ADD COLUMN `speedDisplayUnit` TEXT NOT NULL DEFAULT 'AUTO'",
          "ALTER TABLE `download_settings` ADD COLUMN `schedulerEnabled` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_settings` ADD COLUMN `scheduledStartDelayMinutes` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_settings` ADD COLUMN `defaultPriority` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_settings` ADD COLUMN `autoQueueDownloads` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_settings` ADD COLUMN `duplicateUrlWarning` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_settings` ADD COLUMN `fileNameConflictPolicy` TEXT NOT NULL DEFAULT 'RENAME'",
          "ALTER TABLE `download_settings` ADD COLUMN `autoCategorizeFiles` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_settings` ADD COLUMN `completionAction` TEXT NOT NULL DEFAULT 'NOTIFY'",
          "ALTER TABLE `download_settings` ADD COLUMN `notificationsEnabled` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_settings` ADD COLUMN `completionSoundEnabled` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_settings` ADD COLUMN `isDarkMode` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_settings` ADD COLUMN `languageCode` TEXT NOT NULL DEFAULT 'en'",
          "ALTER TABLE `download_settings` ADD COLUMN `confirmBeforeDelete` INTEGER NOT NULL DEFAULT 1"
        )
        alterStatements.forEach { db.execSQL(it) }
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_status_priority_createdAt` ON `download_tasks` (`status`, `priority`, `createdAt`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_url` ON `download_tasks` (`url`)")
      }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
      override fun migrate(db: SupportSQLiteDatabase) {
        val taskAlters = listOf(
          "ALTER TABLE `download_tasks` ADD COLUMN `taskType` TEXT NOT NULL DEFAULT 'HTTP'",
          "ALTER TABLE `download_tasks` ADD COLUMN `infoHash` TEXT NOT NULL DEFAULT ''",
          "ALTER TABLE `download_tasks` ADD COLUMN `torrentSourcePath` TEXT NOT NULL DEFAULT ''",
          "ALTER TABLE `download_tasks` ADD COLUMN `fastResumePath` TEXT NOT NULL DEFAULT ''",
          "ALTER TABLE `download_tasks` ADD COLUMN `uploadBytes` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_tasks` ADD COLUMN `seedingDurationSeconds` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_tasks` ADD COLUMN `isSeeding` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_tasks` ADD COLUMN `autoSeedEnabled` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_tasks` ADD COLUMN `stopRatio` REAL NOT NULL DEFAULT 0.0",
          "ALTER TABLE `download_tasks` ADD COLUMN `stopSeedingMinutes` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_tasks` ADD COLUMN `uploadLimitBps` INTEGER NOT NULL DEFAULT 0"
        )
        taskAlters.forEach { db.execSQL(it) }
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_infoHash` ON `download_tasks` (`infoHash`)")

        val settingsAlters = listOf(
          "ALTER TABLE `download_settings` ADD COLUMN `torrentDownloadLimitBps` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_settings` ADD COLUMN `torrentUploadLimitBps` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_settings` ADD COLUMN `torrentAutoSeed` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_settings` ADD COLUMN `torrentDefaultStopRatio` REAL NOT NULL DEFAULT 0.0",
          "ALTER TABLE `download_settings` ADD COLUMN `torrentDefaultStopMinutes` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_settings` ADD COLUMN `torrentDhtEnabled` INTEGER NOT NULL DEFAULT 1"
        )
        settingsAlters.forEach { db.execSQL(it) }

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `torrent_files` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `taskId` INTEGER NOT NULL,
            `fileIndex` INTEGER NOT NULL,
            `relativePath` TEXT NOT NULL,
            `sizeBytes` INTEGER NOT NULL,
            `downloadedBytes` INTEGER NOT NULL,
            `priority` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_torrent_files_taskId_fileIndex` ON `torrent_files` (`taskId`, `fileIndex`)")
      }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
      override fun migrate(db: SupportSQLiteDatabase) {
        val settingsAlters = listOf(
          "ALTER TABLE `download_settings` ADD COLUMN `storageUri` TEXT NOT NULL DEFAULT ''",
          "ALTER TABLE `download_settings` ADD COLUMN `storageDisplayName` TEXT NOT NULL DEFAULT ''"
        )
        settingsAlters.forEach { db.execSQL(it) }
      }
    }

    val MIGRATION_5_6 = object : Migration(5, 6) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `download_schedules` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `sourceUrl` TEXT NOT NULL,
            `filename` TEXT NOT NULL,
            `destinationUri` TEXT NOT NULL,
            `scheduledAt` INTEGER NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `priority` INTEGER NOT NULL,
            `networkConstraint` TEXT NOT NULL,
            `chargingRequired` INTEGER NOT NULL,
            `retryLimit` INTEGER NOT NULL,
            `retryCount` INTEGER NOT NULL,
            `status` TEXT NOT NULL,
            `uniqueWorkName` TEXT NOT NULL,
            `relatedDownloadTaskId` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_schedules_status_scheduledAt` ON `download_schedules` (`status`, `scheduledAt`)")
      }
    }

    val MIGRATION_6_7 = object : Migration(6, 7) {
      override fun migrate(db: SupportSQLiteDatabase) {
        val settingsAlters = listOf(
          "ALTER TABLE `download_settings` ADD COLUMN `themeMode` TEXT NOT NULL DEFAULT 'SINGLE'",
          "ALTER TABLE `download_settings` ADD COLUMN `primaryColorHex` TEXT NOT NULL DEFAULT '#4B0082'",
          "ALTER TABLE `download_settings` ADD COLUMN `secondaryColorHex` TEXT NOT NULL DEFAULT '#6B2EB8'",
          "ALTER TABLE `download_settings` ADD COLUMN `glassTransparency` REAL NOT NULL DEFAULT 0.15",
          "ALTER TABLE `download_settings` ADD COLUMN `backgroundBlur` REAL NOT NULL DEFAULT 12.0",
          "ALTER TABLE `download_settings` ADD COLUMN `glassBorderIntensity` REAL NOT NULL DEFAULT 0.32",
          "ALTER TABLE `download_settings` ADD COLUMN `backgroundTintIntensity` REAL NOT NULL DEFAULT 0.0"
        )
        settingsAlters.forEach { db.execSQL(it) }
      }
    }

    val MIGRATION_7_8 = object : Migration(7, 8) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `download_tasks` ADD COLUMN `finalUri` TEXT NOT NULL DEFAULT ''")
      }
    }

    val MIGRATION_8_9 = object : Migration(8, 9) {
      override fun migrate(db: SupportSQLiteDatabase) {
        val settingsAlters = listOf(
          "ALTER TABLE `download_settings` ADD COLUMN `accentSaturation` REAL NOT NULL DEFAULT 1.0",
          "ALTER TABLE `download_settings` ADD COLUMN `accentVibrance` REAL NOT NULL DEFAULT 1.0",
          "ALTER TABLE `download_settings` ADD COLUMN `adaptiveGlassAccent` INTEGER NOT NULL DEFAULT 1"
        )
        settingsAlters.forEach { db.execSQL(it) }
      }
    }

    val MIGRATION_9_10 = object : Migration(9, 10) {
      override fun migrate(db: SupportSQLiteDatabase) {
        val settingsAlters = listOf(
          "ALTER TABLE `download_settings` ADD COLUMN `glassStylePreset` TEXT NOT NULL DEFAULT 'FROSTED_SILK'",
          "ALTER TABLE `download_settings` ADD COLUMN `customGlassProfilesJson` TEXT NOT NULL DEFAULT '[]'",
          "ALTER TABLE `download_settings` ADD COLUMN `glassComponentOverridesJson` TEXT NOT NULL DEFAULT '{}'",
          "ALTER TABLE `download_settings` ADD COLUMN `glassGlowEnabled` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_settings` ADD COLUMN `glassGlowStrength` REAL NOT NULL DEFAULT 0.65",
          "ALTER TABLE `download_settings` ADD COLUMN `glassReflectionEnabled` INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE `download_settings` ADD COLUMN `glassReflectionIntensity` REAL NOT NULL DEFAULT 0.36",
          "ALTER TABLE `download_settings` ADD COLUMN `glassCornerRadiusDp` REAL NOT NULL DEFAULT 24.0",
          "ALTER TABLE `download_settings` ADD COLUMN `glassReducedEffects` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_settings` ADD COLUMN `glassHighContrastEnabled` INTEGER NOT NULL DEFAULT 0",
          "ALTER TABLE `download_settings` ADD COLUMN `activeCustomGlassProfileId` TEXT NOT NULL DEFAULT ''"
        )
        settingsAlters.forEach { db.execSQL(it) }
      }
    }

    val MIGRATION_10_11 = object : Migration(10, 11) {
      override fun migrate(db: SupportSQLiteDatabase) {
        val settingsAlters = listOf(
          "ALTER TABLE `download_settings` ADD COLUMN `fileManagerViewMode` TEXT NOT NULL DEFAULT 'LIST'",
          "ALTER TABLE `download_settings` ADD COLUMN `pinnedFoldersJson` TEXT NOT NULL DEFAULT '[]'",
          "ALTER TABLE `download_settings` ADD COLUMN `scanExclusionsJson` TEXT NOT NULL DEFAULT '[]'",
          "ALTER TABLE `download_settings` ADD COLUMN `showHiddenFiles` INTEGER NOT NULL DEFAULT 0"
        )
        settingsAlters.forEach { db.execSQL(it) }
      }
    }

    fun getDatabase(context: Context): AppDatabase {
      return INSTANCE ?: synchronized(this) {
        val instance = Room.databaseBuilder(
          context.applicationContext,
          AppDatabase::class.java,
          "jaas_download_pro.db"
        )
          .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11)
          .build()
        INSTANCE = instance
        instance
      }
    }
  }
}

class Converters {
  @TypeConverter
  fun fromDownloadStatus(status: DownloadStatus): String = status.name

  @TypeConverter
  fun toDownloadStatus(value: String): DownloadStatus = try {
    DownloadStatus.valueOf(value)
  } catch (e: Exception) {
    DownloadStatus.QUEUED
  }
}
