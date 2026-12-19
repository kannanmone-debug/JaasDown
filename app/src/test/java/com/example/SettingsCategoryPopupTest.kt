package com.example

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.example.data.entity.DownloadSettingsEntity
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsCategoryPopupTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun compactCategoryListDisplaysAllCategoriesAndOpensScopedPopup() {
    var updatedSettings = DownloadSettingsEntity(autoQueueDownloads = true)

    composeRule.setContent {
      MyApplicationTheme(darkTheme = true) {
        SettingsScreen(
          isDarkMode = true,
          onToggleTheme = {},
          settings = updatedSettings,
          onUpdateSettings = { updatedSettings = it }
        )
      }
    }

    // Core 8 categories in the primary compact card
    listOf(
      "general",
      "appearance",
      "downloads",
      "network",
      "storage",
      "browser",
      "torrent",
      "scheduler"
    ).forEach { key ->
      composeRule.onNodeWithTag("settings_category_item_$key")
        .performScrollTo()
        .assertIsDisplayed()
    }

    // Scroll LazyColumn to secondary compact card (Notifications, Backup, About)
    composeRule.onNodeWithTag("settings_category_list")
      .performScrollToNode(hasTestTag("settings_category_item_notifications"))
    listOf("notifications", "backup", "about").forEach { key ->
      composeRule.onNodeWithTag("settings_category_item_$key")
        .performScrollTo()
        .assertIsDisplayed()
    }

    // Scroll back to top for General Behavior
    composeRule.onNodeWithTag("settings_category_list")
      .performScrollToNode(hasTestTag("settings_category_item_general"))
    composeRule.onNodeWithTag("settings_category_item_general").performScrollTo()

    // Popup is closed initially
    composeRule.onNodeWithTag("settings_category_popup").assertDoesNotExist()

    // Open General Behavior popup -> only General settings shown
    composeRule.onNodeWithTag("settings_category_item_general").performClick()
    composeRule.onNodeWithTag("settings_category_popup").assertIsDisplayed()
    composeRule.onNodeWithTag("switch_auto_queue").assertIsDisplayed()
    composeRule.onNodeWithTag("switch_wifi_only").assertDoesNotExist()
    composeRule.onNodeWithTag("switch_notifications_enabled").assertDoesNotExist()

    // Toggle switch inside popup -> callback fires
    composeRule.onNodeWithTag("switch_auto_queue").performClick()
    assertFalse(updatedSettings.autoQueueDownloads)

    // Dismiss via close button
    composeRule.onNodeWithTag("btn_close_category_popup").performClick()
    composeRule.onNodeWithTag("settings_category_popup").assertDoesNotExist()

    // Open Torrent & Seeding popup and dismiss via outside scrim tap
    composeRule.onNodeWithTag("settings_category_item_torrent")
      .performScrollTo()
      .performClick()
    composeRule.onNodeWithTag("settings_category_popup").assertIsDisplayed()
    composeRule.onNodeWithText("BitTorrent Auto-Seed").assertIsDisplayed()
    composeRule.onNodeWithTag("switch_auto_queue").assertDoesNotExist()

    composeRule.onNodeWithTag("settings_popup_scrim")
      .performTouchInput { click(Offset(centerX, 6f)) }
    composeRule.onNodeWithTag("settings_category_popup").assertDoesNotExist()
  }

  @Test
  fun searchFiltersCategoriesAndAppearancePopupRetainsControls() {
    var selectedLang = "en"
    var darkToggled = false

    composeRule.setContent {
      MyApplicationTheme(darkTheme = false) {
        SettingsScreen(
          isDarkMode = false,
          onToggleTheme = { darkToggled = true },
          languageCode = selectedLang,
          onSelectLanguage = { selectedLang = it },
          settings = DownloadSettingsEntity(),
          onUpdateSettings = {}
        )
      }
    }

    composeRule.onNodeWithTag("btn_search_settings").performClick()
    composeRule.onNodeWithTag("settings_search_input").performTextInput("malayalam")
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("settings_category_item_appearance").assertIsDisplayed()
    composeRule.onNodeWithTag("settings_category_item_network").assertDoesNotExist()

    composeRule.onNodeWithTag("settings_category_item_appearance").performClick()
    composeRule.onNodeWithTag("settings_category_popup").assertIsDisplayed()
    composeRule.onNodeWithTag("switch_dark_mode").performClick()
    assertTrue(darkToggled)

    composeRule.onNodeWithTag("btn_close_category_popup").performClick()
    composeRule.onNodeWithTag("settings_category_popup").assertDoesNotExist()
    assertEquals("en", selectedLang)
  }
}
