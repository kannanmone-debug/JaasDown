package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.foundation.isSystemInDarkTheme
import java.util.Locale

object ThemePriorityResolver {
  @Composable
  fun resolveEffectiveDarkTheme(
    themeMode: String,
    isDarkModeSetting: Boolean
  ): Boolean {
    val systemDark = isSystemInDarkTheme()
    val upper = themeMode.trim().uppercase(Locale.US)
    return when (upper) {
      "AMOLED_DARK" -> true
      "PEARL_LIGHT" -> false
      "SYSTEM_DEFAULT" -> systemDark
      "SINGLE", "DUAL", "TRANSPARENT_GLASS" -> true
      else -> if (upper.contains("LIGHT")) false else true
    }
  }

  fun resolveEffectiveThemeMode(themeMode: String): String {
    val upper = themeMode.trim().uppercase(Locale.US)
    return if (upper in setOf("AMOLED_DARK", "PEARL_LIGHT", "SYSTEM_DEFAULT", "SINGLE", "DUAL", "TRANSPARENT_GLASS")) {
      upper
    } else {
      "AMOLED_DARK"
    }
  }
}
