package com.example.data.settings

import com.example.data.entity.DownloadSettingsEntity
import com.example.data.repository.DownloadRepository
import org.json.JSONObject
import java.util.Locale

object SettingsValidator {

  val ALLOWED_SPEED_UNITS = setOf("AUTO", "KB_S", "MB_S")
  val ALLOWED_CONFLICT_POLICIES = setOf("RENAME", "OVERWRITE", "SKIP")
  val ALLOWED_COMPLETION_ACTIONS = setOf("NOTIFY", "NONE")
  val ALLOWED_LANGUAGES = setOf("en", "ml")
  val ALLOWED_THEME_MODES = setOf("SINGLE", "DUAL", "TRANSPARENT_GLASS", "AMOLED_DARK", "PEARL_LIGHT", "SYSTEM_DEFAULT")

  const val DEFAULT_PRIMARY_HEX = "#4B0082"
  const val DEFAULT_SECONDARY_HEX = "#6B2EB8"

  fun normalizeHexColorOrNull(hex: String?): String? {
    val stripped = hex?.trim()?.removePrefix("#") ?: return null
    if (stripped.length != 6) return null
    val isValid = stripped.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    return if (isValid) "#${stripped.uppercase(Locale.US)}" else null
  }

  fun normalizeHexColor(hex: String?, defaultHex: String): String {
    return normalizeHexColorOrNull(hex) ?: defaultHex
  }

  private fun sanitizeFloat(value: Float, defaultValue: Float, min: Float, max: Float): Float {
    return if (value.isFinite()) value.coerceIn(min, max) else defaultValue
  }

  fun validate(settings: DownloadSettingsEntity): DownloadSettingsEntity {
    val sanitizedConnections = DownloadRepository.sanitizeConnectionCount(settings.defaultConnectionCount)
    val normalizedThemeMode = settings.themeMode.trim().uppercase(Locale.US)
    return settings.copy(
      id = 1,
      maxSimultaneousDownloads = settings.maxSimultaneousDownloads.coerceIn(1, 10),
      defaultConnectionCount = sanitizedConnections,
      retryInterval = settings.retryInterval.coerceIn(2, 300),
      speedLimit = settings.speedLimit.coerceAtLeast(0L),
      perDownloadSpeedLimit = settings.perDownloadSpeedLimit.coerceAtLeast(0L),
      scheduledStartDelayMinutes = settings.scheduledStartDelayMinutes.coerceIn(0, 1440),
      defaultPriority = settings.defaultPriority.coerceIn(-1, 1),
      speedDisplayUnit = if (settings.speedDisplayUnit in ALLOWED_SPEED_UNITS) settings.speedDisplayUnit else "AUTO",
      fileNameConflictPolicy = if (settings.fileNameConflictPolicy in ALLOWED_CONFLICT_POLICIES) settings.fileNameConflictPolicy else "RENAME",
      completionAction = if (settings.completionAction in ALLOWED_COMPLETION_ACTIONS) settings.completionAction else "NOTIFY",
      languageCode = if (settings.languageCode in ALLOWED_LANGUAGES) settings.languageCode else "en",
      defaultDownloadDirectory = settings.defaultDownloadDirectory.trim(),
      torrentDownloadLimitBps = settings.torrentDownloadLimitBps.coerceAtLeast(0),
      torrentUploadLimitBps = settings.torrentUploadLimitBps.coerceAtLeast(0),
      torrentDefaultStopRatio = sanitizeFloat(settings.torrentDefaultStopRatio, 0f, 0f, 100f),
      torrentDefaultStopMinutes = settings.torrentDefaultStopMinutes.coerceIn(0L, 43_200L),
      storageUri = settings.storageUri.trim(),
      storageDisplayName = settings.storageDisplayName.trim(),
      themeMode = if (normalizedThemeMode in ALLOWED_THEME_MODES) normalizedThemeMode else "SINGLE",
      primaryColorHex = normalizeHexColor(settings.primaryColorHex, DEFAULT_PRIMARY_HEX),
      secondaryColorHex = normalizeHexColor(settings.secondaryColorHex, DEFAULT_SECONDARY_HEX),
      glassTransparency = sanitizeFloat(settings.glassTransparency, 0.15f, 0.05f, 0.45f),
      backgroundBlur = sanitizeFloat(settings.backgroundBlur, 12f, 0f, 30f),
      glassBorderIntensity = sanitizeFloat(settings.glassBorderIntensity, 0.32f, 0.1f, 0.8f),
      backgroundTintIntensity = sanitizeFloat(settings.backgroundTintIntensity, 0.0f, 0.0f, 0.5f),
      accentSaturation = sanitizeFloat(settings.accentSaturation, 1.0f, 0.5f, 2.0f),
      accentVibrance = sanitizeFloat(settings.accentVibrance, 1.0f, 0.5f, 2.0f),
      adaptiveGlassAccent = settings.adaptiveGlassAccent,
      glassComponentOverridesJson = NavigationStudioConfig.sanitizeOverridesJson(
        AppearanceStudioConfig.sanitizeOverridesJson(settings.glassComponentOverridesJson)
      ),
      glassGlowStrength = sanitizeFloat(settings.glassGlowStrength, 0.65f, 0f, 1f),
      glassReflectionIntensity = sanitizeFloat(settings.glassReflectionIntensity, 0.36f, 0f, 1f),
      glassCornerRadiusDp = sanitizeFloat(settings.glassCornerRadiusDp, 24f, 8f, 36f),
      fileManagerViewMode = if (settings.fileManagerViewMode in setOf("GRID", "LIST", "COMPACT", "DETAILED")) settings.fileManagerViewMode else "LIST",
      pinnedFoldersJson = settings.pinnedFoldersJson.ifBlank { "[]" },
      scanExclusionsJson = settings.scanExclusionsJson.ifBlank { "[]" },
      showHiddenFiles = settings.showHiddenFiles
    )
  }

  fun exportToJson(settings: DownloadSettingsEntity): String {
    val valid = validate(settings)
    return JSONObject().apply {
      put("version", 4)
      put("maxSimultaneousDownloads", valid.maxSimultaneousDownloads)
      put("defaultConnectionCount", valid.defaultConnectionCount)
      put("wifiOnly", valid.wifiOnly)
      put("autoRetry", valid.autoRetry)
      put("retryInterval", valid.retryInterval)
      put("speedLimit", valid.speedLimit)
      put("perDownloadSpeedLimit", valid.perDownloadSpeedLimit)
      put("mobileDataAllowed", valid.mobileDataAllowed)
      put("pauseOnMeteredNetwork", valid.pauseOnMeteredNetwork)
      put("autoResumeOnNetworkRecovery", valid.autoResumeOnNetworkRecovery)
      put("speedDisplayUnit", valid.speedDisplayUnit)
      put("schedulerEnabled", valid.schedulerEnabled)
      put("scheduledStartDelayMinutes", valid.scheduledStartDelayMinutes)
      put("defaultPriority", valid.defaultPriority)
      put("autoQueueDownloads", valid.autoQueueDownloads)
      put("duplicateUrlWarning", valid.duplicateUrlWarning)
      put("fileNameConflictPolicy", valid.fileNameConflictPolicy)
      put("autoCategorizeFiles", valid.autoCategorizeFiles)
      put("completionAction", valid.completionAction)
      put("notificationsEnabled", valid.notificationsEnabled)
      put("completionSoundEnabled", valid.completionSoundEnabled)
      put("isDarkMode", valid.isDarkMode)
      put("languageCode", valid.languageCode)
      put("confirmBeforeDelete", valid.confirmBeforeDelete)
      put("torrentDownloadLimitBps", valid.torrentDownloadLimitBps)
      put("torrentUploadLimitBps", valid.torrentUploadLimitBps)
      put("torrentAutoSeed", valid.torrentAutoSeed)
      put("torrentDefaultStopRatio", valid.torrentDefaultStopRatio.toDouble())
      put("torrentDefaultStopMinutes", valid.torrentDefaultStopMinutes)
      put("torrentDhtEnabled", valid.torrentDhtEnabled)
      put("storageUri", valid.storageUri)
      put("storageDisplayName", valid.storageDisplayName)
      put("themeMode", valid.themeMode)
      put("primaryColorHex", valid.primaryColorHex)
      put("secondaryColorHex", valid.secondaryColorHex)
      put("glassTransparency", valid.glassTransparency.toDouble())
      put("backgroundBlur", valid.backgroundBlur.toDouble())
      put("glassBorderIntensity", valid.glassBorderIntensity.toDouble())
      put("backgroundTintIntensity", valid.backgroundTintIntensity.toDouble())
      put("accentSaturation", valid.accentSaturation.toDouble())
      put("accentVibrance", valid.accentVibrance.toDouble())
      put("adaptiveGlassAccent", valid.adaptiveGlassAccent)
      put("glassStylePreset", valid.glassStylePreset)
      put("customGlassProfilesJson", valid.customGlassProfilesJson)
      put("glassComponentOverridesJson", valid.glassComponentOverridesJson)
      put("glassGlowEnabled", valid.glassGlowEnabled)
      put("glassGlowStrength", valid.glassGlowStrength.toDouble())
      put("glassReflectionEnabled", valid.glassReflectionEnabled)
      put("glassReflectionIntensity", valid.glassReflectionIntensity.toDouble())
      put("glassCornerRadiusDp", valid.glassCornerRadiusDp.toDouble())
      put("glassReducedEffects", valid.glassReducedEffects)
      put("glassHighContrastEnabled", valid.glassHighContrastEnabled)
      put("activeCustomGlassProfileId", valid.activeCustomGlassProfileId)
      put("fileManagerViewMode", valid.fileManagerViewMode)
      put("pinnedFoldersJson", valid.pinnedFoldersJson)
      put("scanExclusionsJson", valid.scanExclusionsJson)
      put("showHiddenFiles", valid.showHiddenFiles)
    }.toString(2)
  }

  private fun optStringSafe(obj: JSONObject, key: String, default: String): String {
    if (!obj.has(key) || obj.isNull(key)) return default
    val raw = obj.opt(key)
    return if (raw is String) raw else default
  }

  private fun optFloatSafe(obj: JSONObject, key: String, default: Float): Float {
    if (!obj.has(key) || obj.isNull(key)) return default
    val raw = obj.opt(key)
    return when (raw) {
      is Number -> raw.toFloat()
      is String -> raw.trim().toFloatOrNull() ?: default
      else -> default
    }
  }

  fun importFromJson(jsonString: String): DownloadSettingsEntity? {
    if (jsonString.isBlank()) return null
    return try {
      val obj = JSONObject(jsonString)
      val defaults = DownloadSettingsEntity()
      validate(
        DownloadSettingsEntity(
          maxSimultaneousDownloads = obj.optInt("maxSimultaneousDownloads", defaults.maxSimultaneousDownloads),
          defaultConnectionCount = obj.optInt("defaultConnectionCount", defaults.defaultConnectionCount),
          wifiOnly = obj.optBoolean("wifiOnly", defaults.wifiOnly),
          autoRetry = obj.optBoolean("autoRetry", defaults.autoRetry),
          retryInterval = obj.optInt("retryInterval", defaults.retryInterval),
          speedLimit = obj.optLong("speedLimit", defaults.speedLimit),
          perDownloadSpeedLimit = obj.optLong("perDownloadSpeedLimit", defaults.perDownloadSpeedLimit),
          mobileDataAllowed = obj.optBoolean("mobileDataAllowed", defaults.mobileDataAllowed),
          pauseOnMeteredNetwork = obj.optBoolean("pauseOnMeteredNetwork", defaults.pauseOnMeteredNetwork),
          autoResumeOnNetworkRecovery = obj.optBoolean("autoResumeOnNetworkRecovery", defaults.autoResumeOnNetworkRecovery),
          speedDisplayUnit = optStringSafe(obj, "speedDisplayUnit", defaults.speedDisplayUnit),
          schedulerEnabled = obj.optBoolean("schedulerEnabled", defaults.schedulerEnabled),
          scheduledStartDelayMinutes = obj.optInt("scheduledStartDelayMinutes", defaults.scheduledStartDelayMinutes),
          defaultPriority = obj.optInt("defaultPriority", defaults.defaultPriority),
          autoQueueDownloads = obj.optBoolean("autoQueueDownloads", defaults.autoQueueDownloads),
          duplicateUrlWarning = obj.optBoolean("duplicateUrlWarning", defaults.duplicateUrlWarning),
          fileNameConflictPolicy = optStringSafe(obj, "fileNameConflictPolicy", defaults.fileNameConflictPolicy),
          autoCategorizeFiles = obj.optBoolean("autoCategorizeFiles", defaults.autoCategorizeFiles),
          completionAction = optStringSafe(obj, "completionAction", defaults.completionAction),
          notificationsEnabled = obj.optBoolean("notificationsEnabled", defaults.notificationsEnabled),
          completionSoundEnabled = obj.optBoolean("completionSoundEnabled", defaults.completionSoundEnabled),
          isDarkMode = obj.optBoolean("isDarkMode", defaults.isDarkMode),
          languageCode = optStringSafe(obj, "languageCode", defaults.languageCode),
          confirmBeforeDelete = obj.optBoolean("confirmBeforeDelete", defaults.confirmBeforeDelete),
          torrentDownloadLimitBps = obj.optInt("torrentDownloadLimitBps", defaults.torrentDownloadLimitBps),
          torrentUploadLimitBps = obj.optInt("torrentUploadLimitBps", defaults.torrentUploadLimitBps),
          torrentAutoSeed = obj.optBoolean("torrentAutoSeed", defaults.torrentAutoSeed),
          torrentDefaultStopRatio = optFloatSafe(obj, "torrentDefaultStopRatio", defaults.torrentDefaultStopRatio),
          torrentDefaultStopMinutes = obj.optLong("torrentDefaultStopMinutes", defaults.torrentDefaultStopMinutes),
          torrentDhtEnabled = obj.optBoolean("torrentDhtEnabled", defaults.torrentDhtEnabled),
          storageUri = optStringSafe(obj, "storageUri", defaults.storageUri),
          storageDisplayName = optStringSafe(obj, "storageDisplayName", defaults.storageDisplayName),
          themeMode = optStringSafe(obj, "themeMode", defaults.themeMode),
          primaryColorHex = optStringSafe(obj, "primaryColorHex", defaults.primaryColorHex),
          secondaryColorHex = optStringSafe(obj, "secondaryColorHex", defaults.secondaryColorHex),
          glassTransparency = optFloatSafe(obj, "glassTransparency", defaults.glassTransparency),
          backgroundBlur = optFloatSafe(obj, "backgroundBlur", defaults.backgroundBlur),
          glassBorderIntensity = optFloatSafe(obj, "glassBorderIntensity", defaults.glassBorderIntensity),
          backgroundTintIntensity = optFloatSafe(obj, "backgroundTintIntensity", defaults.backgroundTintIntensity),
          accentSaturation = optFloatSafe(obj, "accentSaturation", defaults.accentSaturation),
          accentVibrance = optFloatSafe(obj, "accentVibrance", defaults.accentVibrance),
          adaptiveGlassAccent = obj.optBoolean("adaptiveGlassAccent", defaults.adaptiveGlassAccent),
          glassStylePreset = optStringSafe(obj, "glassStylePreset", defaults.glassStylePreset),
          customGlassProfilesJson = optStringSafe(obj, "customGlassProfilesJson", defaults.customGlassProfilesJson),
          glassComponentOverridesJson = optStringSafe(obj, "glassComponentOverridesJson", defaults.glassComponentOverridesJson),
          glassGlowEnabled = obj.optBoolean("glassGlowEnabled", defaults.glassGlowEnabled),
          glassGlowStrength = optFloatSafe(obj, "glassGlowStrength", defaults.glassGlowStrength),
          glassReflectionEnabled = obj.optBoolean("glassReflectionEnabled", defaults.glassReflectionEnabled),
          glassReflectionIntensity = optFloatSafe(obj, "glassReflectionIntensity", defaults.glassReflectionIntensity),
          glassCornerRadiusDp = optFloatSafe(obj, "glassCornerRadiusDp", defaults.glassCornerRadiusDp),
          glassReducedEffects = obj.optBoolean("glassReducedEffects", defaults.glassReducedEffects),
          glassHighContrastEnabled = obj.optBoolean("glassHighContrastEnabled", defaults.glassHighContrastEnabled),
          activeCustomGlassProfileId = optStringSafe(obj, "activeCustomGlassProfileId", defaults.activeCustomGlassProfileId),
          fileManagerViewMode = optStringSafe(obj, "fileManagerViewMode", defaults.fileManagerViewMode),
          pinnedFoldersJson = optStringSafe(obj, "pinnedFoldersJson", defaults.pinnedFoldersJson),
          scanExclusionsJson = optStringSafe(obj, "scanExclusionsJson", defaults.scanExclusionsJson),
          showHiddenFiles = obj.optBoolean("showHiddenFiles", defaults.showHiddenFiles)
        )
      )
    } catch (_: Exception) {
      null
    }
  }
}

