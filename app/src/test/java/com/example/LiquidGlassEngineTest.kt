package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.example.ui.components.PremiumButtonStyle
import com.example.ui.components.PremiumGlassButton
import com.example.ui.components.PremiumGlassCard
import com.example.ui.components.PremiumStatusChip
import com.example.ui.components.PremiumStatusTone
import com.example.ui.navigation.FloatingGlassOvalNavBar
import com.example.ui.navigation.Screen
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkSurfaceContainer
import com.example.ui.theme.ExpressiveBackground
import com.example.ui.theme.ExpressiveSurfaceContainer
import com.example.ui.theme.GlassContrastResolver
import com.example.ui.theme.JaasBackdropController
import com.example.ui.theme.JaasBackdropSlot
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.LocalGlassNestingDepth
import com.example.ui.theme.LocalJaasBackdropController
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ResolvedGlassTextColors
import com.example.ui.theme.computeGlassSurfaceAlpha
import com.example.ui.theme.dampenNestedBorderAlpha
import com.example.ui.theme.dampenNestedGlassAlpha
import com.example.ui.theme.ensureContainerTextContrast
import com.example.ui.theme.glassTransparencyToOpacityFraction
import com.example.ui.theme.recordJaasBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiquidGlassEngineTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun glassContrastResolverEnsuresWcagComplianceAcrossThemesAndAccents() {
    val lightFg = GlassContrastResolver.resolveReadableForeground(ExpressiveBackground, isDarkSurface = false)
    val darkFg = GlassContrastResolver.resolveReadableForeground(DarkBackground, isDarkSurface = true)
    assertTrue(GlassContrastResolver.contrastRatio(lightFg, ExpressiveBackground) >= 4.5f)
    assertTrue(GlassContrastResolver.contrastRatio(darkFg, DarkBackground) >= 4.5f)

    // Translucent glass composited atop bright Pearl and AMOLED Black backdrops
    val translucentLightSurface = ExpressiveSurfaceContainer.copy(alpha = 0.45f)
    val effectiveLight = GlassContrastResolver.compositeOver(translucentLightSurface, ExpressiveBackground)
    val adjustedOnLight = GlassContrastResolver.ensureWcagContrast(
      candidate = Color(0xFFB0A8C0),
      background = effectiveLight,
      minRatio = 4.5f
    )
    assertTrue(GlassContrastResolver.contrastRatio(adjustedOnLight, effectiveLight) >= 4.5f)

    val translucentDarkSurface = DarkSurfaceContainer.copy(alpha = 0.45f)
    val effectiveDark = GlassContrastResolver.compositeOver(translucentDarkSurface, DarkBackground)
    val adjustedOnDark = GlassContrastResolver.ensureWcagContrast(
      candidate = Color(0xFF423A52),
      background = effectiveDark,
      minRatio = 4.5f
    )
    assertTrue(GlassContrastResolver.contrastRatio(adjustedOnDark, effectiveDark) >= 4.5f)

    // Custom bright yellow accent on Pearl Light must be adjusted to meet contrast
    val brightYellow = Color(0xFFFFEA00)
    val readableYellowOnLight = GlassContrastResolver.resolveAccentForBackdrop(
      accent = brightYellow,
      background = ExpressiveBackground,
      minRatio = 4.5f
    )
    assertTrue(GlassContrastResolver.contrastRatio(readableYellowOnLight, ExpressiveBackground) >= 4.5f)

    // Very dark accent on AMOLED Black must be lifted to meet contrast
    val deepNavy = Color(0xFF0A1128)
    val readableNavyOnBlack = GlassContrastResolver.resolveAccentForBackdrop(
      accent = deepNavy,
      background = DarkBackground,
      minRatio = 4.5f
    )
    assertTrue(GlassContrastResolver.contrastRatio(readableNavyOnBlack, DarkBackground) >= 4.5f)

    // Existing ensureContainerTextContrast preserved & reused
    val containerAccentLight = ensureContainerTextContrast(
      accent = Color(0xFF00E5FF),
      container = ExpressiveSurfaceContainer,
      darkTheme = false
    )
    val resolverContainerLight = GlassContrastResolver.resolveContainerText(
      accent = Color(0xFF00E5FF),
      container = ExpressiveSurfaceContainer,
      darkTheme = false
    )
    assertEquals(containerAccentLight, resolverContainerLight)
    assertTrue(GlassContrastResolver.contrastRatio(containerAccentLight, ExpressiveSurfaceContainer) >= 4.5f)

    // ResolvedGlassTextColors full resolution
    val resolved = ResolvedGlassTextColors.resolve(
      backdropColor = DarkBackground,
      cardSurfaceColor = DarkSurfaceContainer.copy(alpha = 0.65f),
      navSurfaceColor = DarkSurfaceContainer.copy(alpha = 0.55f),
      primaryAccent = deepNavy,
      darkTheme = true,
      isGlassTheme = true
    )
    assertTrue(GlassContrastResolver.contrastRatio(resolved.primary, resolved.effectiveCardSurface) >= 4.5f)
    assertTrue(GlassContrastResolver.contrastRatio(resolved.navSelected, resolved.effectiveNavSurface) >= 4.5f)
    assertTrue(GlassContrastResolver.contrastRatio(resolved.navUnselected, resolved.effectiveNavSurface) >= 4.5f)
    assertTrue(GlassContrastResolver.contrastRatio(resolved.onPrimaryFill, deepNavy) >= 4.5f)
  }

  @Test
  fun glassAlphaCurveCoversFullRangeMonotonicallyAndDampensNestedDepth() {
    val samples = listOf(0.0f, 0.05f, 0.10f, 0.25f, 0.50f, 0.75f, 0.95f, 1.0f)

    val darkAlphas = samples.map { computeGlassSurfaceAlpha(it, isDark = true) }
    val lightAlphas = samples.map { computeGlassSurfaceAlpha(it, isDark = false) }

    assertEquals(0.0f, darkAlphas.first(), 0.0001f)
    assertEquals(0.0f, lightAlphas.first(), 0.0001f)
    assertEquals(0.99f, darkAlphas.last(), 0.001f)
    assertEquals(0.99f, lightAlphas.last(), 0.001f)

    for (i in 1 until samples.size) {
      assertTrue("Dark alpha must be monotonic at ${samples[i]}", darkAlphas[i] > darkAlphas[i - 1])
      assertTrue("Light alpha must be monotonic at ${samples[i]}", lightAlphas[i] > lightAlphas[i - 1])
    }

    assertEquals(0.0f, computeGlassSurfaceAlpha(-0.5f, isDark = true), 0.0001f)
    assertEquals(0.99f, computeGlassSurfaceAlpha(1.5f, isDark = false), 0.001f)

    assertEquals(0.85f, glassTransparencyToOpacityFraction(0.15f), 0.001f)
    assertTrue(dampenNestedGlassAlpha(0.80f, nestingDepth = 1) < 0.80f)
    assertTrue(dampenNestedGlassAlpha(0.80f, nestingDepth = 2) <= dampenNestedGlassAlpha(0.80f, nestingDepth = 1))
    assertTrue(dampenNestedBorderAlpha(0.60f, nestingDepth = 1) < 0.60f)
  }

  @Test
  fun nestedGlassCardsIncrementLocalGlassNestingDepthSafely() {
    var rootDepth = -1
    var firstCardChildDepth = -1
    var secondCardChildDepth = -1

    composeRule.setContent {
      MyApplicationTheme(
        darkTheme = true,
        themeMode = "TRANSPARENT_GLASS",
        primaryColorHex = "#00D2FF",
        glassTransparency = 0.25f,
        backgroundBlur = 14f,
        glassBorderIntensity = 0.40f
      ) {
        rootDepth = LocalGlassNestingDepth.current
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
          PremiumGlassCard(elevated = true) {
            firstCardChildDepth = LocalGlassNestingDepth.current
            Text("Outer Glass Card", color = JaasTheme.glassTextColors.primary)
            PremiumGlassCard(highlighted = true) {
              secondCardChildDepth = LocalGlassNestingDepth.current
              Text("Nested Glass Card")
              PremiumGlassButton(
                text = "Nested Glass Button",
                onClick = {},
                style = PremiumButtonStyle.Glass
              )
              PremiumStatusChip(label = "Nested Chip", tone = PremiumStatusTone.Neutral)
            }
          }
        }
      }
    }

    assertEquals(0, rootDepth)
    assertEquals(1, firstCardChildDepth)
    assertEquals(2, secondCardChildDepth)
    composeRule.onNodeWithText("Outer Glass Card").assertIsDisplayed()
    composeRule.onNodeWithText("Nested Glass Card").assertIsDisplayed()
    composeRule.onNodeWithText("Nested Glass Button").assertIsDisplayed()
    composeRule.onNodeWithText("Nested Chip").assertIsDisplayed()
  }

  @Test
  @Config(sdk = [29])
  fun api24To30UsesLightweightTranslucentFallbackWithoutCrashing() {
    val navItems = listOf(Screen.Home, Screen.Downloads, Screen.Browser, Screen.Files, Screen.Settings)
    composeRule.setContent {
      MyApplicationTheme(
        darkTheme = false,
        themeMode = "TRANSPARENT_GLASS",
        primaryColorHex = "#4B0082",
        glassTransparency = 0.30f,
        backgroundBlur = 18f,
        glassBorderIntensity = 0.45f
      ) {
        Box(modifier = Modifier.fillMaxSize()) {
          Column(
            modifier = Modifier
              .fillMaxSize()
              .recordJaasBackdrop(JaasBackdropSlot.CONTENT, enabled = true)
              .background(Color(0xFFFBF8FF))
              .padding(16.dp)
          ) {
            PremiumGlassCard(elevated = true) {
              Text("API 29 Fallback Card")
            }
          }
          FloatingGlassOvalNavBar(
            items = navItems,
            currentRoute = Screen.Home.route,
            onSelectRoute = {}
          )
        }
      }
    }

    composeRule.onNodeWithText("API 29 Fallback Card").assertIsDisplayed()
    composeRule.onNodeWithTag("floating_nav_capsule").assertIsDisplayed()
  }

  @Test
  fun backdropRecordingBypassesWhenDisabledForBrowserAndSupportsApi31Plus() {
    val navItems = listOf(Screen.Home, Screen.Downloads, Screen.Browser, Screen.Files, Screen.Settings)
    var capturedController: JaasBackdropController? = null

    composeRule.setContent {
      MyApplicationTheme(
        darkTheme = true,
        themeMode = "TRANSPARENT_GLASS",
        primaryColorHex = "#9D4EDD",
        glassTransparency = 0.25f,
        backgroundBlur = 20f
      ) {
        capturedController = LocalJaasBackdropController.current
        Box(modifier = Modifier.fillMaxSize()) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .recordJaasBackdrop(JaasBackdropSlot.CONTENT, enabled = false)
              .testTag("browser_bypass_content")
          ) {
            Text("WebView Route Content")
          }
          FloatingGlassOvalNavBar(
            items = navItems,
            currentRoute = Screen.Browser.route,
            onSelectRoute = {}
          )
        }
      }
    }

    assertNotNull(capturedController)
    assertNull(capturedController!!.layerFor(JaasBackdropSlot.CONTENT))
    composeRule.onNodeWithTag("browser_bypass_content").assertIsDisplayed()
    composeRule.onNodeWithTag("floating_nav_capsule").assertIsDisplayed()
  }
}
