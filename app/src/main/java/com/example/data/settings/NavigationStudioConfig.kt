package com.example.data.settings

import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent configuration for the customizable floating bottom navigation bar
 * and tablet navigation rail.
 *
 * Stored safely under key `"navigationStudio"` inside the existing
 * `DownloadSettingsEntity.glassComponentOverridesJson` column so it requires
 * zero Room migrations and automatically round-trips through backup/restore.
 */
data class NavigationStudioConfig(
  val orderedRoutes: List<String> = DEFAULT_ORDER,
  val hiddenRoutes: Set<String> = DEFAULT_HIDDEN,
  val widthFraction: Float = DEFAULT_WIDTH_FRACTION,
  val heightDp: Float = DEFAULT_HEIGHT_DP,
  val horizontalPaddingDp: Float = DEFAULT_HORIZONTAL_PADDING_DP,
  val verticalPaddingDp: Float = DEFAULT_VERTICAL_PADDING_DP,
  val iconSizeDp: Float = DEFAULT_ICON_SIZE_DP,
  val labelSizeSp: Float = DEFAULT_LABEL_SIZE_SP,
  val itemSpacingDp: Float = DEFAULT_ITEM_SPACING_DP,
  val cornerRadiusDp: Float = DEFAULT_CORNER_RADIUS_DP
) {
  fun sanitize(): NavigationStudioConfig {
    val seen = LinkedHashSet<String>()
    for (raw in orderedRoutes) {
      val route = raw.trim()
      if (route in SUPPORTED_ROUTES_SET) {
        seen.add(route)
      }
    }
    for (route in DEFAULT_ORDER) {
      seen.add(route)
    }
    val cleanOrder = seen.toList()

    val cleanHidden = LinkedHashSet<String>()
    for (raw in hiddenRoutes) {
      val route = raw.trim()
      if (route in SUPPORTED_ROUTES_SET && route != ROUTE_SETTINGS) {
        cleanHidden.add(route)
      }
    }
    // Never allow all destinations to be hidden; guarantee at least one visible route.
    if (cleanOrder.none { it !in cleanHidden }) {
      cleanHidden.remove(ROUTE_SETTINGS)
      cleanHidden.remove(ROUTE_HOME)
    }

    return copy(
      orderedRoutes = cleanOrder,
      hiddenRoutes = cleanHidden.toSet(),
      widthFraction = clampFinite(widthFraction, DEFAULT_WIDTH_FRACTION, MIN_WIDTH_FRACTION, MAX_WIDTH_FRACTION),
      heightDp = clampFinite(heightDp, DEFAULT_HEIGHT_DP, MIN_HEIGHT_DP, MAX_HEIGHT_DP),
      horizontalPaddingDp = clampFinite(
        horizontalPaddingDp,
        DEFAULT_HORIZONTAL_PADDING_DP,
        MIN_HORIZONTAL_PADDING_DP,
        MAX_HORIZONTAL_PADDING_DP
      ),
      verticalPaddingDp = clampFinite(
        verticalPaddingDp,
        DEFAULT_VERTICAL_PADDING_DP,
        MIN_VERTICAL_PADDING_DP,
        MAX_VERTICAL_PADDING_DP
      ),
      iconSizeDp = clampFinite(iconSizeDp, DEFAULT_ICON_SIZE_DP, MIN_ICON_SIZE_DP, MAX_ICON_SIZE_DP),
      labelSizeSp = clampFinite(labelSizeSp, DEFAULT_LABEL_SIZE_SP, MIN_LABEL_SIZE_SP, MAX_LABEL_SIZE_SP),
      itemSpacingDp = clampFinite(itemSpacingDp, DEFAULT_ITEM_SPACING_DP, MIN_ITEM_SPACING_DP, MAX_ITEM_SPACING_DP),
      cornerRadiusDp = clampFinite(cornerRadiusDp, DEFAULT_CORNER_RADIUS_DP, MIN_CORNER_RADIUS_DP, MAX_CORNER_RADIUS_DP)
    )
  }

  fun visibleRoutes(): List<String> {
    val clean = sanitize()
    return clean.orderedRoutes.filter { it !in clean.hiddenRoutes }.ifEmpty { listOf(ROUTE_HOME, ROUTE_SETTINGS) }
  }

  fun isRouteVisible(route: String): Boolean = route !in sanitize().hiddenRoutes

  /**
   * Settings stays visible because no unrelated screen carries a secondary
   * Settings launcher; also prevents hiding the last remaining destination.
   */
  fun canHideRoute(route: String): Boolean {
    val clean = sanitize()
    if (route == ROUTE_SETTINGS) return false
    if (route !in SUPPORTED_ROUTES_SET) return false
    if (route in clean.hiddenRoutes) return false
    val visibleCount = clean.orderedRoutes.count { it !in clean.hiddenRoutes }
    return visibleCount > 1
  }

  fun setRouteVisible(route: String, visible: Boolean): NavigationStudioConfig {
    val clean = sanitize()
    if (route !in SUPPORTED_ROUTES_SET) return clean
    return if (visible) {
      clean.copy(hiddenRoutes = clean.hiddenRoutes - route).sanitize()
    } else {
      if (!clean.canHideRoute(route)) clean else clean.copy(hiddenRoutes = clean.hiddenRoutes + route).sanitize()
    }
  }

  fun toggleVisibility(route: String): NavigationStudioConfig {
    return setRouteVisible(route, visible = !isRouteVisible(route))
  }

  fun moveRoute(fromIndex: Int, toIndex: Int): NavigationStudioConfig {
    val clean = sanitize()
    val list = clean.orderedRoutes.toMutableList()
    if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
      return clean
    }
    val item = list.removeAt(fromIndex)
    list.add(toIndex, item)
    return clean.copy(orderedRoutes = list).sanitize()
  }

  /**
   * Merges navigation customization into `glassComponentOverridesJson` while
   * preserving unrelated keys (such as `"appearanceStudio"`).
   */
  fun mergeIntoOverridesJson(existingJson: String?): String {
    val clean = sanitize()
    val root = try {
      if (existingJson.isNullOrBlank()) JSONObject() else JSONObject(existingJson)
    } catch (_: Throwable) {
      JSONObject()
    }
    val navObj = JSONObject().apply {
      put(KEY_ORDER, JSONArray(clean.orderedRoutes))
      put(KEY_HIDDEN, JSONArray(clean.hiddenRoutes.toList()))
      put(KEY_WIDTH_FRACTION, clean.widthFraction.toDouble())
      put(KEY_HEIGHT_DP, clean.heightDp.toDouble())
      put(KEY_HORIZONTAL_PADDING_DP, clean.horizontalPaddingDp.toDouble())
      put(KEY_VERTICAL_PADDING_DP, clean.verticalPaddingDp.toDouble())
      put(KEY_ICON_SIZE_DP, clean.iconSizeDp.toDouble())
      put(KEY_LABEL_SIZE_SP, clean.labelSizeSp.toDouble())
      put(KEY_ITEM_SPACING_DP, clean.itemSpacingDp.toDouble())
      put(KEY_CORNER_RADIUS_DP, clean.cornerRadiusDp.toDouble())
    }
    root.put(SECTION_KEY, navObj)
    return root.toString()
  }

  companion object {
    const val SECTION_KEY = "navigationStudio"

    const val ROUTE_HOME = "home"
    const val ROUTE_DOWNLOADS = "downloads"
    const val ROUTE_BROWSER = "browser"
    const val ROUTE_FILES = "files"
    const val ROUTE_SETTINGS = "settings"
    const val ROUTE_SOCIAL_MEDIA = "social_media"

    val DEFAULT_ORDER: List<String> = listOf(
      ROUTE_HOME,
      ROUTE_DOWNLOADS,
      ROUTE_BROWSER,
      ROUTE_FILES,
      ROUTE_SETTINGS,
      ROUTE_SOCIAL_MEDIA
    )

    val DEFAULT_HIDDEN: Set<String> = setOf(ROUTE_SOCIAL_MEDIA)

    private val SUPPORTED_ROUTES_SET: Set<String> = DEFAULT_ORDER.toSet()

    const val DEFAULT_WIDTH_FRACTION = 1.0f
    const val MIN_WIDTH_FRACTION = 0.68f
    const val MAX_WIDTH_FRACTION = 1.0f

    const val DEFAULT_HEIGHT_DP = 58f
    const val MIN_HEIGHT_DP = 48f
    const val MAX_HEIGHT_DP = 76f

    const val DEFAULT_HORIZONTAL_PADDING_DP = 6f
    const val MIN_HORIZONTAL_PADDING_DP = 2f
    const val MAX_HORIZONTAL_PADDING_DP = 20f

    const val DEFAULT_VERTICAL_PADDING_DP = 4f
    const val MIN_VERTICAL_PADDING_DP = 0f
    const val MAX_VERTICAL_PADDING_DP = 12f

    const val DEFAULT_ICON_SIZE_DP = 20f
    const val MIN_ICON_SIZE_DP = 16f
    const val MAX_ICON_SIZE_DP = 26f

    const val DEFAULT_LABEL_SIZE_SP = 10.5f
    const val MIN_LABEL_SIZE_SP = 9.0f
    const val MAX_LABEL_SIZE_SP = 13.0f

    const val DEFAULT_ITEM_SPACING_DP = 2f
    const val MIN_ITEM_SPACING_DP = 0f
    const val MAX_ITEM_SPACING_DP = 12f

    const val DEFAULT_CORNER_RADIUS_DP = 32f
    const val MIN_CORNER_RADIUS_DP = 12f
    const val MAX_CORNER_RADIUS_DP = 38f

    private const val KEY_ORDER = "orderedRoutes"
    private const val KEY_HIDDEN = "hiddenRoutes"
    private const val KEY_WIDTH_FRACTION = "widthFraction"
    private const val KEY_HEIGHT_DP = "heightDp"
    private const val KEY_HORIZONTAL_PADDING_DP = "horizontalPaddingDp"
    private const val KEY_VERTICAL_PADDING_DP = "verticalPaddingDp"
    private const val KEY_ICON_SIZE_DP = "iconSizeDp"
    private const val KEY_LABEL_SIZE_SP = "labelSizeSp"
    private const val KEY_ITEM_SPACING_DP = "itemSpacingDp"
    private const val KEY_CORNER_RADIUS_DP = "cornerRadiusDp"

    fun compactPreset(): NavigationStudioConfig = NavigationStudioConfig(
      widthFraction = 0.86f,
      heightDp = 50f,
      horizontalPaddingDp = 4f,
      verticalPaddingDp = 2f,
      iconSizeDp = 18f,
      labelSizeSp = 9.5f,
      itemSpacingDp = 0f,
      cornerRadiusDp = 26f
    )

    fun spaciousPreset(): NavigationStudioConfig = NavigationStudioConfig(
      widthFraction = 1.0f,
      heightDp = 68f,
      horizontalPaddingDp = 10f,
      verticalPaddingDp = 6f,
      iconSizeDp = 22f,
      labelSizeSp = 11.5f,
      itemSpacingDp = 6f,
      cornerRadiusDp = 34f
    )

    fun fromOverridesJson(json: String?): NavigationStudioConfig {
      if (json.isNullOrBlank()) return NavigationStudioConfig()
      return try {
        val root = JSONObject(json)
        val obj = root.optJSONObject(SECTION_KEY) ?: return NavigationStudioConfig()
        val defaults = NavigationStudioConfig()
        val order = optStringList(obj, KEY_ORDER) ?: defaults.orderedRoutes
        val hidden = optStringList(obj, KEY_HIDDEN)?.toSet() ?: defaults.hiddenRoutes
        NavigationStudioConfig(
          orderedRoutes = order,
          hiddenRoutes = hidden,
          widthFraction = optFloat(obj, KEY_WIDTH_FRACTION, defaults.widthFraction),
          heightDp = optFloat(obj, KEY_HEIGHT_DP, defaults.heightDp),
          horizontalPaddingDp = optFloat(obj, KEY_HORIZONTAL_PADDING_DP, defaults.horizontalPaddingDp),
          verticalPaddingDp = optFloat(obj, KEY_VERTICAL_PADDING_DP, defaults.verticalPaddingDp),
          iconSizeDp = optFloat(obj, KEY_ICON_SIZE_DP, defaults.iconSizeDp),
          labelSizeSp = optFloat(obj, KEY_LABEL_SIZE_SP, defaults.labelSizeSp),
          itemSpacingDp = optFloat(obj, KEY_ITEM_SPACING_DP, defaults.itemSpacingDp),
          cornerRadiusDp = optFloat(obj, KEY_CORNER_RADIUS_DP, defaults.cornerRadiusDp)
        ).sanitize()
      } catch (_: Throwable) {
        NavigationStudioConfig()
      }
    }

    fun sanitizeOverridesJson(json: String?): String {
      if (json.isNullOrBlank()) return "{}"
      return try {
        val root = JSONObject(json)
        if (root.has(SECTION_KEY)) {
          fromOverridesJson(json).mergeIntoOverridesJson(json)
        } else {
          root.toString()
        }
      } catch (_: Throwable) {
        "{}"
      }
    }

    private fun optStringList(obj: JSONObject, key: String): List<String>? {
      if (!obj.has(key) || obj.isNull(key)) return null
      val arr = obj.optJSONArray(key) ?: return null
      val result = ArrayList<String>(arr.length())
      for (i in 0 until arr.length()) {
        val item = arr.optString(i, "")
        if (item.isNotBlank()) result.add(item)
      }
      return result
    }

    private fun clampFinite(value: Float, defaultValue: Float, min: Float, max: Float): Float {
      return if (value.isFinite()) value.coerceIn(min, max) else defaultValue
    }

    private fun optFloat(obj: JSONObject, key: String, default: Float): Float {
      if (!obj.has(key) || obj.isNull(key)) return default
      val raw: Any? = obj.opt(key)
      val value = when (raw) {
        is Number -> raw.toFloat()
        is String -> raw.trim().toFloatOrNull() ?: default
        else -> default
      }
      return if (value.isFinite()) value else default
    }
  }
}
