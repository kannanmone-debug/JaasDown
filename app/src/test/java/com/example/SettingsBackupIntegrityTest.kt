package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.repository.DownloadRepository
import com.example.data.settings.SettingsValidator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsBackupIntegrityTest {

  private lateinit var db: AppDatabase
  private lateinit var repository: DownloadRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<JaasApplication>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = DownloadRepository(db.downloadDao(), db.torrentDao())
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun exportAndImportPreservesAllThemeAndGlassSettingsAcrossAllModes() {
    val modes = listOf("SINGLE", "DUAL", "TRANSPARENT_GLASS")
    modes.forEachIndexed { index, mode ->
      val configured = DownloadSettingsEntity(
        maxSimultaneousDownloads = 6,
        defaultConnectionCount = 16,
        isDarkMode = index % 2 == 1,
        languageCode = if (index == 1) "ml" else "en",
        themeMode = mode,
        primaryColorHex = "#0056B3",
        secondaryColorHex = "#E85D04",
        glassTransparency = 0.28f,
        backgroundBlur = 22.5f,
        glassBorderIntensity = 0.64f,
        backgroundTintIntensity = 0.35f
      )

      val json = SettingsValidator.exportToJson(configured)
      val root = JSONObject(json)
      assertEquals(mode, root.getString("themeMode"))
      assertEquals("#0056B3", root.getString("primaryColorHex"))
      assertEquals("#E85D04", root.getString("secondaryColorHex"))
      assertEquals(0.28, root.getDouble("glassTransparency"), 0.001)
      assertEquals(22.5, root.getDouble("backgroundBlur"), 0.001)
      assertEquals(0.64, root.getDouble("glassBorderIntensity"), 0.001)
      assertEquals(0.35, root.getDouble("backgroundTintIntensity"), 0.001)

      val restored = SettingsValidator.importFromJson(json)
      assertNotNull(restored)
      assertEquals(configured.themeMode, restored!!.themeMode)
      assertEquals(configured.primaryColorHex, restored.primaryColorHex)
      assertEquals(configured.secondaryColorHex, restored.secondaryColorHex)
      assertEquals(configured.glassTransparency, restored.glassTransparency, 0.001f)
      assertEquals(configured.backgroundBlur, restored.backgroundBlur, 0.001f)
      assertEquals(configured.glassBorderIntensity, restored.glassBorderIntensity, 0.001f)
      assertEquals(configured.backgroundTintIntensity, restored.backgroundTintIntensity, 0.001f)
      assertEquals(configured.isDarkMode, restored.isDarkMode)
      assertEquals(configured.languageCode, restored.languageCode)
      assertEquals(configured.maxSimultaneousDownloads, restored.maxSimultaneousDownloads)
      assertEquals(configured.defaultConnectionCount, restored.defaultConnectionCount)
    }
  }

  @Test
  fun importOldV3BackupWithoutThemeAndGlassKeysAppliesSafeDefaults() {
    val legacyJson = JSONObject().apply {
      put("version", 3)
      put("maxSimultaneousDownloads", 5)
      put("defaultConnectionCount", 8)
      put("wifiOnly", true)
      put("isDarkMode", true)
      put("languageCode", "ml")
      put("fileNameConflictPolicy", "OVERWRITE")
      put("storageUri", "content://tree/primary%3ADownloads")
      put("storageDisplayName", "Downloads")
    }.toString()

    val restored = SettingsValidator.importFromJson(legacyJson)
    assertNotNull(restored)
    val defaults = DownloadSettingsEntity()

    assertEquals(5, restored!!.maxSimultaneousDownloads)
    assertEquals(8, restored.defaultConnectionCount)
    assertTrue(restored.wifiOnly)
    assertTrue(restored.isDarkMode)
    assertEquals("ml", restored.languageCode)
    assertEquals("OVERWRITE", restored.fileNameConflictPolicy)
    assertEquals("content://tree/primary%3ADownloads", restored.storageUri)
    assertEquals("Downloads", restored.storageDisplayName)

    // Missing theme/glass keys safely default without failing
    assertEquals(defaults.themeMode, restored.themeMode)
    assertEquals(defaults.primaryColorHex, restored.primaryColorHex)
    assertEquals(defaults.secondaryColorHex, restored.secondaryColorHex)
    assertEquals(defaults.glassTransparency, restored.glassTransparency, 0.0001f)
    assertEquals(defaults.backgroundBlur, restored.backgroundBlur, 0.0001f)
    assertEquals(defaults.glassBorderIntensity, restored.glassBorderIntensity, 0.0001f)
    assertEquals(defaults.backgroundTintIntensity, restored.backgroundTintIntensity, 0.0001f)
  }

  @Test
  fun validateAndImportSanitizeHexColorsThemeModesAndGlassRanges() {
    val dirty = DownloadSettingsEntity(
      themeMode = "system_default", // unsupported must fall back to SINGLE
      primaryColorHex = "not-a-hex",
      secondaryColorHex = "ff9900", // missing # and lowercase -> normalized
      glassTransparency = 0.99f, // > max 0.45f
      backgroundBlur = Float.NaN, // non-finite -> default 12f
      glassBorderIntensity = -2.0f, // < min 0.1f
      backgroundTintIntensity = 3.0f // > max 0.5f
    )
    val clean = SettingsValidator.validate(dirty)
    assertEquals("SYSTEM_DEFAULT", clean.themeMode)
    assertEquals("#4B0082", clean.primaryColorHex)
    assertEquals("#FF9900", clean.secondaryColorHex)
    assertEquals(0.45f, clean.glassTransparency, 0.0001f)
    assertEquals(12f, clean.backgroundBlur, 0.0001f)
    assertEquals(0.1f, clean.glassBorderIntensity, 0.0001f)
    assertEquals(0.5f, clean.backgroundTintIntensity, 0.0001f)

    // Import JSON with mixed invalid types, nulls, lowercase modes, and out-of-range values
    val corruptJson = """
      {
        "version": 4,
        "themeMode": " dual ",
        "primaryColorHex": "198754",
        "secondaryColorHex": "#ZZZZZZ",
        "glassTransparency": "not-a-number",
        "backgroundBlur": 150,
        "glassBorderIntensity": null,
        "backgroundTintIntensity": -0.75,
        "isDarkMode": true
      }
    """.trimIndent()
    val imported = SettingsValidator.importFromJson(corruptJson)
    assertNotNull(imported)
    assertEquals("DUAL", imported!!.themeMode)
    assertEquals("#198754", imported.primaryColorHex)
    assertEquals("#6B2EB8", imported.secondaryColorHex)
    assertEquals(0.15f, imported.glassTransparency, 0.0001f)
    assertEquals(30f, imported.backgroundBlur, 0.0001f)
    assertEquals(0.32f, imported.glassBorderIntensity, 0.0001f)
    assertEquals(0.0f, imported.backgroundTintIntensity, 0.0001f)
    assertTrue(imported.isDarkMode)

    // Malformed / empty JSON must return null safely
    assertNull(SettingsValidator.importFromJson(""))
    assertNull(SettingsValidator.importFromJson("   "))
    assertNull(SettingsValidator.importFromJson("{broken"))
    assertNull(SettingsValidator.importFromJson("[1,2,3]"))
  }

  @Test
  fun resetSettingsRestoresAllThemeAndGlassDefaultsWithoutDeletingDownloadTasks() = runBlocking {
    val taskId = repository.addDownload(
      url = "https://example.com/archive.zip",
      fileName = "archive.zip"
    )
    val custom = DownloadSettingsEntity(
      isDarkMode = true,
      themeMode = "TRANSPARENT_GLASS",
      primaryColorHex = "#C84B31",
      secondaryColorHex = "#E85D04",
      glassTransparency = 0.40f,
      backgroundBlur = 24f,
      glassBorderIntensity = 0.72f,
      backgroundTintIntensity = 0.42f,
      maxSimultaneousDownloads = 8
    )
    repository.updateSettings(custom)
    assertEquals("TRANSPARENT_GLASS", repository.getSettings().themeMode)

    val reset = repository.resetSettings()
    val defaults = DownloadSettingsEntity()
    assertEquals(defaults, reset)
    assertEquals(defaults, repository.getSettings())
    assertFalse(reset.isDarkMode)
    assertEquals("SINGLE", reset.themeMode)
    assertEquals("#4B0082", reset.primaryColorHex)
    assertEquals("#6B2EB8", reset.secondaryColorHex)
    assertEquals(0.15f, reset.glassTransparency, 0.0001f)
    assertEquals(12f, reset.backgroundBlur, 0.0001f)
    assertEquals(0.32f, reset.glassBorderIntensity, 0.0001f)
    assertEquals(0.0f, reset.backgroundTintIntensity, 0.0001f)

    // Existing download tasks must remain untouched
    val tasks = repository.allDownloads.first()
    assertEquals(1, tasks.size)
    assertEquals(taskId, tasks.first().id)
    assertEquals("archive.zip", tasks.first().fileName)
  }
}
