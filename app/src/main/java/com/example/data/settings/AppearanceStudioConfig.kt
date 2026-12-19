package com.example.data.settings

import org.json.JSONObject
import java.util.Locale

enum class AppBackgroundType(val id: String, val label: String) {
  AMOLED_BLACK("AMOLED_BLACK", "AMOLED Black"),
  SOLID_COLOR("SOLID_COLOR", "Solid Color"),
  GRADIENT("GRADIENT", "Gradient"),
  CUSTOM_IMAGE("CUSTOM_IMAGE", "Gallery Image"),
  PRESET("PRESET", "Preset");

  companion object {
    fun fromId(id: String?): AppBackgroundType {
      return entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: AMOLED_BLACK
    }
  }
}

enum class BackgroundScaleMode(val id: String, val label: String) {
  FILL("FILL", "Fill"),
  FIT("FIT", "Fit"),
  CROP("CROP", "Crop");

  companion object {
    fun fromId(id: String?): BackgroundScaleMode {
      return entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: FILL
    }
  }
}

enum class BackgroundPreset(
  val id: String,
  val label: String,
  val startHex: String,
  val endHex: String,
  val isDark: Boolean
) {
  OBSIDIAN_VIOLET("OBSIDIAN_VIOLET", "Obsidian Violet", "#000000", "#240A42", true),
  MIDNIGHT_AURORA("MIDNIGHT_AURORA", "Midnight Aurora", "#040716", "#1E1B4B", true),
  NEBULA_PLUM("NEBULA_PLUM", "Nebula Plum", "#0B0314", "#3B0764", true),
  CYBER_TEAL("CYBER_TEAL", "Cyber Teal", "#020B10", "#0F3D4C", true),
  EMBER_NOIR("EMBER_NOIR", "Ember Noir", "#0C0404", "#3B1018", true),
  PEARL_MIST("PEARL_MIST", "Pearl Mist", "#FBF8FF", "#E6DCFA", false);

  companion object {
    fun fromId(id: String?): BackgroundPreset {
      return entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: OBSIDIAN_VIOLET
    }
  }
}

data class SuggestedAccentColors(
  val primaryHex: String,
  val secondaryHex: String,
  val backgroundHex: String
)

/**
 * Dynamic Background & Extended Color Studio configuration stored safely inside
 * the existing `DownloadSettingsEntity.glassComponentOverridesJson` column
 * (zero Room migrations and automatic backup/restore preservation).
 */
data class AppearanceStudioConfig(
  val backgroundType: String = AppBackgroundType.AMOLED_BLACK.id,
  val backgroundColorHex: String = "",
  val gradientStartHex: String = BackgroundPreset.OBSIDIAN_VIOLET.startHex,
  val gradientEndHex: String = BackgroundPreset.OBSIDIAN_VIOLET.endHex,
  val presetId: String = BackgroundPreset.OBSIDIAN_VIOLET.id,
  val customImagePath: String = "",
  val imageScaleMode: String = BackgroundScaleMode.FILL.id,
  val imageOffsetX: Float = 0f,
  val imageOffsetY: Float = 0f,
  val imageBlurDp: Float = 0f,
  val imageDimming: Float = 0.35f,
  val imageBrightness: Float = 1.0f,
  val glassTintColorHex: String = "",
  val navActiveColorHex: String = "",
  val iconColorHex: String = "",
  val textColorHex: String = ""
) {
  fun sanitize(): AppearanceStudioConfig {
    return copy(
      backgroundType = AppBackgroundType.fromId(backgroundType).id,
      backgroundColorHex = normalizeOptionalHex(backgroundColorHex),
      gradientStartHex = SettingsValidator.normalizeHexColor(
        gradientStartHex,
        BackgroundPreset.OBSIDIAN_VIOLET.startHex
      ),
      gradientEndHex = SettingsValidator.normalizeHexColor(
        gradientEndHex,
        BackgroundPreset.OBSIDIAN_VIOLET.endHex
      ),
      presetId = BackgroundPreset.fromId(presetId).id,
      customImagePath = customImagePath.trim(),
      imageScaleMode = BackgroundScaleMode.fromId(imageScaleMode).id,
      imageOffsetX = sanitizeFloat(imageOffsetX, 0f, -1f, 1f),
      imageOffsetY = sanitizeFloat(imageOffsetY, 0f, -1f, 1f),
      imageBlurDp = sanitizeFloat(imageBlurDp, 0f, 0f, 25f),
      imageDimming = sanitizeFloat(imageDimming, 0.35f, 0f, 0.85f),
      imageBrightness = sanitizeFloat(imageBrightness, 1.0f, 0.4f, 1.5f),
      glassTintColorHex = normalizeOptionalHex(glassTintColorHex),
      navActiveColorHex = normalizeOptionalHex(navActiveColorHex),
      iconColorHex = normalizeOptionalHex(iconColorHex),
      textColorHex = normalizeOptionalHex(textColorHex)
    )
  }

  /**
   * Merges these appearance fields into an existing `glassComponentOverridesJson`
   * string while preserving any unrelated keys (e.g. future navigation config).
   */
  fun mergeIntoOverridesJson(existingJson: String?): String {
    val clean = sanitize()
    val root = try {
      if (existingJson.isNullOrBlank()) JSONObject() else JSONObject(existingJson)
    } catch (_: Throwable) {
      JSONObject()
    }
    val appearanceObj = JSONObject().apply {
      put(KEY_BG_TYPE, clean.backgroundType)
      put(KEY_BG_COLOR, clean.backgroundColorHex)
      put(KEY_GRADIENT_START, clean.gradientStartHex)
      put(KEY_GRADIENT_END, clean.gradientEndHex)
      put(KEY_PRESET_ID, clean.presetId)
      put(KEY_CUSTOM_IMAGE_PATH, clean.customImagePath)
      put(KEY_IMAGE_SCALE_MODE, clean.imageScaleMode)
      put(KEY_IMAGE_OFFSET_X, clean.imageOffsetX.toDouble())
      put(KEY_IMAGE_OFFSET_Y, clean.imageOffsetY.toDouble())
      put(KEY_IMAGE_BLUR_DP, clean.imageBlurDp.toDouble())
      put(KEY_IMAGE_DIMMING, clean.imageDimming.toDouble())
      put(KEY_IMAGE_BRIGHTNESS, clean.imageBrightness.toDouble())
      put(KEY_GLASS_TINT_COLOR, clean.glassTintColorHex)
      put(KEY_NAV_ACTIVE_COLOR, clean.navActiveColorHex)
      put(KEY_ICON_COLOR, clean.iconColorHex)
      put(KEY_TEXT_COLOR, clean.textColorHex)
    }
    root.put(SECTION_KEY, appearanceObj)
    return root.toString()
  }

  companion object {
    const val SECTION_KEY = "appearanceStudio"

    private const val KEY_BG_TYPE = "backgroundType"
    private const val KEY_BG_COLOR = "backgroundColorHex"
    private const val KEY_GRADIENT_START = "gradientStartHex"
    private const val KEY_GRADIENT_END = "gradientEndHex"
    private const val KEY_PRESET_ID = "presetId"
    private const val KEY_CUSTOM_IMAGE_PATH = "customImagePath"
    private const val KEY_IMAGE_SCALE_MODE = "imageScaleMode"
    private const val KEY_IMAGE_OFFSET_X = "imageOffsetX"
    private const val KEY_IMAGE_OFFSET_Y = "imageOffsetY"
    private const val KEY_IMAGE_BLUR_DP = "imageBlurDp"
    private const val KEY_IMAGE_DIMMING = "imageDimming"
    private const val KEY_IMAGE_BRIGHTNESS = "imageBrightness"
    private const val KEY_GLASS_TINT_COLOR = "glassTintColorHex"
    private const val KEY_NAV_ACTIVE_COLOR = "navActiveColorHex"
    private const val KEY_ICON_COLOR = "iconColorHex"
    private const val KEY_TEXT_COLOR = "textColorHex"

    fun fromOverridesJson(json: String?): AppearanceStudioConfig {
      if (json.isNullOrBlank()) return AppearanceStudioConfig()
      return try {
        val root = JSONObject(json)
        val obj = root.optJSONObject(SECTION_KEY) ?: return AppearanceStudioConfig()
        val defaults = AppearanceStudioConfig()
        AppearanceStudioConfig(
          backgroundType = obj.optString(KEY_BG_TYPE, defaults.backgroundType),
          backgroundColorHex = obj.optString(KEY_BG_COLOR, defaults.backgroundColorHex),
          gradientStartHex = obj.optString(KEY_GRADIENT_START, defaults.gradientStartHex),
          gradientEndHex = obj.optString(KEY_GRADIENT_END, defaults.gradientEndHex),
          presetId = obj.optString(KEY_PRESET_ID, defaults.presetId),
          customImagePath = obj.optString(KEY_CUSTOM_IMAGE_PATH, defaults.customImagePath),
          imageScaleMode = obj.optString(KEY_IMAGE_SCALE_MODE, defaults.imageScaleMode),
          imageOffsetX = optFloat(obj, KEY_IMAGE_OFFSET_X, defaults.imageOffsetX),
          imageOffsetY = optFloat(obj, KEY_IMAGE_OFFSET_Y, defaults.imageOffsetY),
          imageBlurDp = optFloat(obj, KEY_IMAGE_BLUR_DP, defaults.imageBlurDp),
          imageDimming = optFloat(obj, KEY_IMAGE_DIMMING, defaults.imageDimming),
          imageBrightness = optFloat(obj, KEY_IMAGE_BRIGHTNESS, defaults.imageBrightness),
          glassTintColorHex = obj.optString(KEY_GLASS_TINT_COLOR, defaults.glassTintColorHex),
          navActiveColorHex = obj.optString(KEY_NAV_ACTIVE_COLOR, defaults.navActiveColorHex),
          iconColorHex = obj.optString(KEY_ICON_COLOR, defaults.iconColorHex),
          textColorHex = obj.optString(KEY_TEXT_COLOR, defaults.textColorHex)
        ).sanitize()
      } catch (_: Throwable) {
        AppearanceStudioConfig()
      }
    }

    fun sanitizeOverridesJson(json: String?): String {
      if (json.isNullOrBlank()) return "{}"
      return try {
        val root = JSONObject(json)
        if (root.has(SECTION_KEY)) {
          val parsed = fromOverridesJson(json)
          parsed.mergeIntoOverridesJson(json)
        } else {
          root.toString()
        }
      } catch (_: Throwable) {
        "{}"
      }
    }

    private fun normalizeOptionalHex(hex: String?): String {
      val trimmed = hex?.trim().orEmpty()
      if (trimmed.isEmpty()) return ""
      return SettingsValidator.normalizeHexColorOrNull(trimmed)?.uppercase(Locale.US) ?: ""
    }

    private fun sanitizeFloat(value: Float, defaultValue: Float, min: Float, max: Float): Float {
      return if (value.isFinite()) value.coerceIn(min, max) else defaultValue
    }

    private fun optFloat(obj: JSONObject, key: String, default: Float): Float {
      if (!obj.has(key) || obj.isNull(key)) return default
      val raw = obj.opt(key)
      val value = when (raw) {
        is Number -> raw.toFloat()
        is String -> raw.trim().toFloatOrNull() ?: default
        else -> default
      }
      return if (value.isFinite()) value else default
    }
  }
}
