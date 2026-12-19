package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.ui.components.PremiumButtonStyle
import com.example.ui.components.PremiumGlassButton
import com.example.ui.components.PremiumGlassCard
import com.example.ui.components.PremiumGlassIconButton
import com.example.ui.components.PremiumSectionHeader
import com.example.ui.components.PremiumStatusChip
import com.example.ui.components.PremiumStatusTone
import com.example.ui.theme.*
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
class Phase1LiquidGlassThemeTest {

  @get:Rule
  val composeRule = createComposeRule()

  private fun contrastRatio(foreground: Color, background: Color): Float {
    val l1 = foreground.luminance() + 0.05f
    val l2 = background.luminance() + 0.05f
    return max(l1, l2) / min(l1, l2)
  }

  @Test
  fun lightAndDarkThemeColorsMeetContrastAndAmoledSpecs() {
    // Pure AMOLED black background
    assertEquals(Color.Black, DarkBackground)

    // Light Theme AA contrast (>= 4.5:1)
    assertTrue(contrastRatio(ExpressiveOnBackground, ExpressiveBackground) >= 4.5f)
    assertTrue(contrastRatio(ExpressiveOnSurfaceVariant, ExpressiveSurfaceContainer) >= 4.5f)
    assertTrue(contrastRatio(ExpressivePrimary, ExpressiveBackground) >= 4.5f)
    assertTrue(contrastRatio(ExpressiveOnPrimaryContainer, ExpressivePrimaryContainer) >= 4.5f)
    assertTrue(contrastRatio(OnSuccessContainerLight, SuccessContainerLight) >= 4.5f)
    assertTrue(contrastRatio(OnErrorContainerLight, ErrorContainerLight) >= 4.5f)
    assertTrue(contrastRatio(TealWaitingLight, TealWaitingContainerLight) >= 4.5f)

    // AMOLED Dark Theme AA contrast (>= 4.5:1)
    assertTrue(contrastRatio(DarkOnBackground, DarkBackground) >= 4.5f)
    assertTrue(contrastRatio(DarkOnSurfaceVariant, DarkSurfaceContainer) >= 4.5f)
    assertTrue(contrastRatio(DarkPrimary, DarkBackground) >= 4.5f)
    assertTrue(contrastRatio(DarkPrimary, DarkSurfaceContainer) >= 4.5f)
    assertTrue(contrastRatio(DarkOnPrimaryContainer, DarkPrimaryContainer) >= 4.5f)
    assertTrue(contrastRatio(OnSuccessContainerDark, SuccessContainerDark) >= 4.5f)
    assertTrue(contrastRatio(OnErrorContainerDark, ErrorContainerDark) >= 4.5f)
    assertTrue(contrastRatio(TealWaitingDark, TealWaitingContainerDark) >= 4.5f)
  }

  @Test
  fun designTokensHaveExpectedValues() {
    val spacing = JaasSpacingTokens()
    val radius = JaasRadiusTokens()
    val iconSize = JaasIconSizeTokens()
    val elevation = JaasElevationTokens()

    assertEquals(20.dp, radius.card)
    assertEquals(24.dp, radius.heroCard)
    assertEquals(14.dp, radius.button)
    assertEquals(10.dp, radius.chip)
    assertEquals(14.dp, spacing.screenHorizontal)
    assertEquals(20.dp, iconSize.lg)
    assertEquals(0.75.dp, elevation.glassBorderWidth)
  }

  @Test
  fun liquidGlassComponentsRenderInLightTheme() {
    var clicked = 0
    composeRule.setContent {
      MyApplicationTheme(darkTheme = false) {
        Column {
          PremiumSectionHeader(
            title = "Active Queue",
            subtitle = "High-speed engine",
            leadingIcon = Icons.Default.Bolt
          )
          PremiumGlassCard(onClick = { clicked++ }) {
            Text("Sample Download", style = MaterialTheme.typography.titleMedium)
          }
          PremiumGlassButton(
            text = "Start Now",
            onClick = { clicked++ },
            style = PremiumButtonStyle.Primary,
            leadingIcon = Icons.Default.Download
          )
          PremiumGlassIconButton(
            onClick = { clicked++ },
            icon = Icons.Default.Settings,
            contentDescription = "Settings Glass Button"
          )
          PremiumStatusChip(label = "Completed", tone = PremiumStatusTone.Success)
        }
      }
    }

    composeRule.onNodeWithText("Active Queue").assertIsDisplayed()
    composeRule.onNodeWithText("Sample Download").assertIsDisplayed().performClick()
    composeRule.onNodeWithText("Start Now").assertIsDisplayed().performClick()
    composeRule.onNodeWithContentDescription("Settings Glass Button").assertIsDisplayed().performClick()
    composeRule.onNodeWithText("Completed").assertIsDisplayed()
    assertEquals(3, clicked)
  }

  @Test
  fun liquidGlassComponentsRenderInAmoledDarkTheme() {
    composeRule.setContent {
      MyApplicationTheme(darkTheme = true) {
        Column {
          PremiumGlassCard(elevated = true, highlighted = true) {
            Text("AMOLED Glass Surface")
          }
          PremiumGlassButton(
            text = "Glass Action",
            onClick = {},
            style = PremiumButtonStyle.Glass
          )
          PremiumStatusChip(label = "Waiting", tone = PremiumStatusTone.Waiting, showDot = true)
        }
      }
    }

    composeRule.onNodeWithText("AMOLED Glass Surface").assertIsDisplayed()
    composeRule.onNodeWithText("Glass Action").assertIsDisplayed()
    composeRule.onNodeWithText("Waiting").assertIsDisplayed()
  }
}
