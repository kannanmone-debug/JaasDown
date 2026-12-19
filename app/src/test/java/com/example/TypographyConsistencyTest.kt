package com.example

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.example.data.entity.DownloadSettingsEntity
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.downloads.DownloadsScreen
import com.example.ui.main.DownloadUiState
import com.example.ui.settings.LocaleHelper
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.DefaultJaasTypographyTokens
import com.example.ui.theme.ExpressiveTypography
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.JaasTypographyTokens
import com.example.ui.theme.MyApplicationTheme
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TypographyConsistencyTest {

  @get:Rule
  val composeRule = createComposeRule()

  private fun contrastRatio(foreground: Color, background: Color): Float {
    val l1 = foreground.luminance() + 0.05f
    val l2 = background.luminance() + 0.05f
    return max(l1, l2) / min(l1, l2)
  }

  @Test
  fun centralizedTypographyTokensMatchScaleAndMaterialMapping() {
    val tokens = DefaultJaasTypographyTokens

    assertEquals(22.sp, tokens.screenTitle.fontSize)
    assertEquals(FontWeight.SemiBold, tokens.screenTitle.fontWeight)

    assertEquals(15.sp, tokens.sectionHeading.fontSize)
    assertEquals(FontWeight.SemiBold, tokens.sectionHeading.fontWeight)

    assertEquals(14.5.sp, tokens.cardTitle.fontSize)
    assertEquals(FontWeight.Medium, tokens.cardTitle.fontWeight)

    assertEquals(13.5.sp, tokens.body.fontSize)
    assertEquals(FontWeight.Normal, tokens.body.fontWeight)

    assertEquals(12.5.sp, tokens.secondary.fontSize)
    assertEquals(FontWeight.Normal, tokens.secondary.fontWeight)

    assertEquals(13.5.sp, tokens.button.fontSize)
    assertEquals(FontWeight.Medium, tokens.button.fontWeight)

    assertEquals(11.sp, tokens.navLabel.fontSize)
    assertEquals(FontWeight.Medium, tokens.navLabel.fontWeight)

    assertEquals(11.5.sp, tokens.metadata.fontSize)
    assertEquals(FontWeight.Normal, tokens.metadata.fontWeight)

    assertEquals(34.sp, tokens.dashboardNumber.fontSize)
    assertEquals(FontWeight.Medium, tokens.dashboardNumber.fontWeight)

    assertEquals(24.sp, tokens.statNumber.fontSize)
    assertEquals(FontWeight.Medium, tokens.statNumber.fontWeight)

    assertEquals(tokens.screenTitle, ExpressiveTypography.headlineLarge)
    assertEquals(tokens.sectionHeading, ExpressiveTypography.headlineSmall)
    assertEquals(tokens.cardTitle, ExpressiveTypography.titleMedium)
    assertEquals(tokens.body, ExpressiveTypography.bodyLarge)
    assertEquals(tokens.body, ExpressiveTypography.bodyMedium)
    assertEquals(tokens.secondary, ExpressiveTypography.bodySmall)
    assertEquals(tokens.button, ExpressiveTypography.labelLarge)
    assertEquals(tokens.navLabel, ExpressiveTypography.labelMedium)
    assertEquals(tokens.metadata, ExpressiveTypography.labelSmall)

    var providedTokens: JaasTypographyTokens? = null
    var providedM3HeadingSize = 0f
    composeRule.setContent {
      MyApplicationTheme(darkTheme = false) {
        providedTokens = JaasTheme.typography
        providedM3HeadingSize = MaterialTheme.typography.headlineLarge.fontSize.value
      }
    }
    composeRule.waitForIdle()

    assertEquals(tokens, providedTokens)
    assertEquals(22f, providedM3HeadingSize, 0.01f)
  }

  @Test
  fun dynamicThemeModesMaintainAccessibleTextContrast() {
    val schemes = mutableListOf<Pair<String, ColorScheme>>()
    val configs = listOf(
      Triple(false, "SINGLE", "#4B0082" to "#6B2EB8"),
      Triple(true, "SINGLE", "#76FF03" to "#6B2EB8"),
      Triple(false, "DUAL", "#FFD600" to "#00E5FF"),
      Triple(true, "DUAL", "#FF6D00" to "#D500F9"),
      Triple(false, "TRANSPARENT_GLASS", "#1E88E5" to "#00ACC1")
    )

    composeRule.setContent {
      configs.forEachIndexed { idx, (dark, mode, colors) ->
        MyApplicationTheme(
          darkTheme = dark,
          themeMode = mode,
          primaryColorHex = colors.first,
          secondaryColorHex = colors.second,
          glassTransparency = 0.25f,
          backgroundTintIntensity = 0.4f
        ) {
          schemes.add("${mode}_dark=${dark}_$idx" to MaterialTheme.colorScheme)
        }
      }
    }
    composeRule.waitForIdle()

    assertEquals(configs.size, schemes.size)
    schemes.forEach { (label, cs) ->
      assertTrue(
        "$label onPrimary contrast too low",
        contrastRatio(cs.onPrimary, cs.primary) >= 4.5f
      )
      assertTrue(
        "$label onPrimaryContainer contrast too low",
        contrastRatio(cs.onPrimaryContainer, cs.primaryContainer) >= 4.5f
      )
      assertTrue(
        "$label onSecondaryContainer contrast too low",
        contrastRatio(cs.onSecondaryContainer, cs.secondaryContainer) >= 4.5f
      )
      assertTrue(
        "$label onBackground contrast too low",
        contrastRatio(cs.onBackground, cs.background) >= 4.5f
      )
    }
  }

  @Test
  fun screensRenderWithEnglishAndLargeFontScale() {
    composeRule.setContent {
      val baseDensity = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
        MyApplicationTheme(darkTheme = false, themeMode = "DUAL", primaryColorHex = "#4B0082", secondaryColorHex = "#00897B") {
          DashboardScreen(
            state = DownloadUiState(totalDownloadedBytes = 1024L * 1024L * 128L, totalSpeedBps = 0L),
            onAddClick = {},
            onPauseResume = { _, _ -> },
            onCancel = {},
            onDismissDialog = {},
            onConfirmAdd = { _, _ -> }
          )
        }
      }
    }

    composeRule.onNodeWithText("Current speed").assertIsDisplayed()
    composeRule.onNodeWithText("Total storage").assertIsDisplayed()
    composeRule.onNodeWithText("128.0 MB").assertIsDisplayed()
  }

  @Test
  fun screensRenderCleanlyInMalayalamLocale() {
    val baseContext = ApplicationProvider.getApplicationContext<JaasApplication>()
    val mlContext = LocaleHelper.createLocalizedContext(baseContext, "ml")

    composeRule.setContent {
      CompositionLocalProvider(LocalContext provides mlContext) {
        MyApplicationTheme(darkTheme = true, themeMode = "TRANSPARENT_GLASS") {
          DashboardScreen(
            state = DownloadUiState(totalDownloadedBytes = 0L, totalSpeedBps = 0L),
            onAddClick = {},
            onPauseResume = { _, _ -> },
            onCancel = {},
            onDismissDialog = {},
            onConfirmAdd = { _, _ -> }
          )
        }
      }
    }

    composeRule.onNodeWithText("നിലവിലെ വേഗത").assertIsDisplayed()
    composeRule.onNodeWithText("ആകെ സംഭരണം").assertIsDisplayed()
  }

  @Test
  fun downloadsAndSettingsHeadersRenderUnderScaledTypography() {
    composeRule.setContent {
      val baseDensity = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
        MyApplicationTheme(darkTheme = true) {
          DownloadsScreen(
            state = DownloadUiState(),
            onPauseResume = { _, _ -> },
            onCancel = {}
          )
        }
      }
    }
    composeRule.onNodeWithText("Downloads").assertIsDisplayed()
  }

  @Test
  fun settingsScreenRendersTypographyInMalayalamAndAmoledDark() {
    val baseContext = ApplicationProvider.getApplicationContext<JaasApplication>()
    val mlContext = LocaleHelper.createLocalizedContext(baseContext, "ml")

    composeRule.setContent {
      CompositionLocalProvider(LocalContext provides mlContext) {
        MyApplicationTheme(darkTheme = true) {
          SettingsScreen(
            isDarkMode = true,
            onToggleTheme = {},
            languageCode = "ml",
            settings = DownloadSettingsEntity(),
            onUpdateSettings = {}
          )
        }
      }
    }

    composeRule.onNodeWithText("ക്രമീകരണങ്ങളും മുൻഗണനകളും").assertIsDisplayed()
  }
}
