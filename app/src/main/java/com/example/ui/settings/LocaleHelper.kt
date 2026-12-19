package com.example.ui.settings

import android.content.Context
import android.content.res.Configuration
import com.example.ui.dashboard.formatSpeed
import java.util.Locale

object LocaleHelper {

  fun normalizeLanguageCode(code: String): String {
    return if (code.equals("ml", ignoreCase = true)) "ml" else "en"
  }

  fun createLocalizedContext(base: Context, languageCode: String): Context {
    val lang = normalizeLanguageCode(languageCode)
    val locale = Locale.forLanguageTag(lang)
    Locale.setDefault(locale)
    val config = Configuration(base.resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    return base.createConfigurationContext(config)
  }

  fun formatSpeedWithUnit(bytesPerSecond: Long, unit: String): String {
    return when (unit) {
      "KB_S" -> {
        if (bytesPerSecond <= 0L) "0 KB/s"
        else String.format(Locale.US, "%.1f KB/s", bytesPerSecond / 1024.0)
      }
      "MB_S" -> {
        if (bytesPerSecond <= 0L) "0.00 MB/s"
        else String.format(Locale.US, "%.2f MB/s", bytesPerSecond / (1024.0 * 1024.0))
      }
      else -> formatSpeed(bytesPerSecond)
    }
  }
}
