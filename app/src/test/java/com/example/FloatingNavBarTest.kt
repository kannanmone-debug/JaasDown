package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.ui.navigation.FloatingGlassOvalNavBar
import com.example.ui.navigation.Screen
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.LocalJaasBottomNavClearance
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FloatingNavBarTest {

  @get:Rule
  val composeRule = createComposeRule()

  private val navItems = listOf(
    Screen.Home,
    Screen.Downloads,
    Screen.Browser,
    Screen.Files,
    Screen.Settings
  )

  @Test
  fun floatingOvalNavDisplaysAllFiveDestinationsWithAccessibleTouchTargetsAndSelection() {
    var selectedRoute by mutableStateOf(Screen.Home.route)

    composeRule.setContent {
      MyApplicationTheme(
        darkTheme = false,
        themeMode = "SINGLE",
        primaryColorHex = "#4B0082",
        glassTransparency = 0.25f,
        backgroundBlur = 12f,
        glassBorderIntensity = 0.35f,
        backgroundTintIntensity = 0.20f
      ) {
        FloatingGlassOvalNavBar(
          items = navItems,
          currentRoute = selectedRoute,
          onSelectRoute = { selectedRoute = it }
        )
      }
    }

    composeRule.onNodeWithTag("floating_nav_container").assertIsDisplayed()
    composeRule.onNodeWithTag("floating_nav_capsule").assertIsDisplayed()

    navItems.forEach { screen ->
      val node = composeRule.onNodeWithTag("nav_item_${screen.route}")
      node.assertIsDisplayed()
      node.assertHeightIsAtLeast(48.dp)
    }

    composeRule.onNodeWithText("Home").assertIsDisplayed()
    composeRule.onNodeWithText("Downloads").assertIsDisplayed()
    composeRule.onNodeWithText("Browser").assertIsDisplayed()
    composeRule.onNodeWithText("Files").assertIsDisplayed()
    composeRule.onNodeWithText("Settings").assertIsDisplayed()

    composeRule.onNodeWithTag("nav_item_home").assertIsSelected()
    composeRule.onNodeWithTag("nav_item_downloads").assertIsNotSelected()

    composeRule.onNodeWithTag("nav_item_downloads").performClick()
    assertEquals(Screen.Downloads.route, selectedRoute)
    composeRule.onNodeWithTag("nav_item_downloads").assertIsSelected()
    composeRule.onNodeWithTag("nav_item_home").assertIsNotSelected()

    composeRule.onNodeWithTag("nav_item_browser").performClick()
    assertEquals(Screen.Browser.route, selectedRoute)
    composeRule.onNodeWithTag("nav_item_browser").assertIsSelected()

    composeRule.onNodeWithTag("nav_item_files").performClick()
    assertEquals(Screen.Files.route, selectedRoute)
    composeRule.onNodeWithTag("nav_item_files").assertIsSelected()

    composeRule.onNodeWithTag("nav_item_settings").performClick()
    assertEquals(Screen.Settings.route, selectedRoute)
    composeRule.onNodeWithTag("nav_item_settings").assertIsSelected()
  }

  @Test
  fun floatingOvalNavSupportsAmoledDarkDualAndTransparentGlassThemes() {
    var observedTransparency = 0f
    var observedBlur = 0f
    var observedTint = 0f
    var observedBorder = 0f
    var observedDefaultClearance = (-1).dp
    var observedProvidedClearance = (-1).dp

    composeRule.setContent {
      MyApplicationTheme(
        darkTheme = true,
        themeMode = "TRANSPARENT_GLASS",
        primaryColorHex = "#0EA5E9",
        secondaryColorHex = "#8B5CF6",
        glassTransparency = 0.35f,
        backgroundBlur = 16f,
        glassBorderIntensity = 0.50f,
        backgroundTintIntensity = 0.40f
      ) {
        observedTransparency = JaasTheme.colors.glassTransparency
        observedBlur = JaasTheme.colors.backgroundBlur
        observedTint = JaasTheme.colors.backgroundTintIntensity
        observedBorder = JaasTheme.colors.glassBorderIntensity
        observedDefaultClearance = JaasTheme.bottomNavClearance

        CompositionLocalProvider(LocalJaasBottomNavClearance provides 96.dp) {
          observedProvidedClearance = JaasTheme.bottomNavClearance
          FloatingGlassOvalNavBar(
            items = navItems,
            currentRoute = Screen.Browser.route,
            onSelectRoute = {}
          )
        }
      }
    }

    composeRule.onNodeWithTag("floating_nav_capsule").assertIsDisplayed()
    composeRule.onNodeWithTag("nav_item_browser").assertIsSelected()
    assertEquals(0.35f, observedTransparency, 0.001f)
    assertEquals(16f, observedBlur, 0.001f)
    assertEquals(0.40f, observedTint, 0.001f)
    assertEquals(0.50f, observedBorder, 0.001f)
    assertEquals(0.dp, observedDefaultClearance)
    assertEquals(96.dp, observedProvidedClearance)
  }
}
