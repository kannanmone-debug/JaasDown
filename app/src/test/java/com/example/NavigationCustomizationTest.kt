package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.settings.AppearanceStudioConfig
import com.example.data.settings.NavigationStudioConfig
import com.example.data.settings.SettingsValidator
import com.example.ui.navigation.FloatingGlassNavigationRail
import com.example.ui.navigation.FloatingGlassOvalNavBar
import com.example.ui.navigation.Screen
import com.example.ui.navigation.resolveScreenForRoute
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class NavigationCustomizationTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun configSanitizesBoundsPreventsHidingAllOrSettingsAndPreservesAppearanceStudio() {
    val appearance = AppearanceStudioConfig(
      backgroundType = "SOLID_COLOR",
      backgroundColorHex = "#100820",
      navActiveColorHex = "#00B4D8"
    )
    val baseJson = appearance.mergeIntoOverridesJson("{}")

    val dirty = NavigationStudioConfig(
      orderedRoutes = listOf("browser", "unknown_route", "browser", "files"),
      hiddenRoutes = setOf("home", "downloads", "browser", "files", "settings", "social_media"),
      widthFraction = 0.1f,
      heightDp = 10f,
      horizontalPaddingDp = 99f,
      verticalPaddingDp = -5f,
      iconSizeDp = 42f,
      labelSizeSp = 4f,
      itemSpacingDp = 30f,
      cornerRadiusDp = 90f
    )

    val merged = dirty.mergeIntoOverridesJson(baseJson)
    val validated = SettingsValidator.validate(DownloadSettingsEntity(glassComponentOverridesJson = merged))

    // Appearance sibling key must be untouched
    val root = JSONObject(validated.glassComponentOverridesJson)
    assertTrue(root.has(AppearanceStudioConfig.SECTION_KEY))
    assertEquals("#100820", AppearanceStudioConfig.fromOverridesJson(validated.glassComponentOverridesJson).backgroundColorHex)

    // Navigation bounds clamped and missing supported routes restored
    val parsed = NavigationStudioConfig.fromOverridesJson(validated.glassComponentOverridesJson)
    assertEquals(NavigationStudioConfig.DEFAULT_ORDER.size, parsed.orderedRoutes.size)
    assertEquals("browser", parsed.orderedRoutes[0])
    assertEquals("files", parsed.orderedRoutes[1])
    assertFalse("settings must remain visible", "settings" in parsed.hiddenRoutes)
    assertTrue(parsed.visibleRoutes().contains("settings"))
    assertEquals(NavigationStudioConfig.MIN_WIDTH_FRACTION, parsed.widthFraction, 0.001f)
    assertEquals(NavigationStudioConfig.MIN_HEIGHT_DP, parsed.heightDp, 0.001f)
    assertEquals(NavigationStudioConfig.MAX_HORIZONTAL_PADDING_DP, parsed.horizontalPaddingDp, 0.001f)
    assertEquals(NavigationStudioConfig.MIN_VERTICAL_PADDING_DP, parsed.verticalPaddingDp, 0.001f)
    assertEquals(NavigationStudioConfig.MAX_ICON_SIZE_DP, parsed.iconSizeDp, 0.001f)
    assertEquals(NavigationStudioConfig.MIN_LABEL_SIZE_SP, parsed.labelSizeSp, 0.001f)
    assertEquals(NavigationStudioConfig.MAX_ITEM_SPACING_DP, parsed.itemSpacingDp, 0.001f)
    assertEquals(NavigationStudioConfig.MAX_CORNER_RADIUS_DP, parsed.cornerRadiusDp, 0.001f)

    // Backup/restore JSON round-trip simulates persistence across app restart
    val exported = SettingsValidator.exportToJson(validated)
    val restored = SettingsValidator.importFromJson(exported)
    assertNotNull(restored)
    val afterRestart = NavigationStudioConfig.fromOverridesJson(restored!!.glassComponentOverridesJson)
    assertEquals(parsed, afterRestart)
  }

  @Test
  fun addHideReorderDragAndApplyPersistFromSettingsPopup() {
    var saved = DownloadSettingsEntity()
    var applyCount = 0

    composeRule.setContent {
      MyApplicationTheme(darkTheme = true) {
        SettingsScreen(
          isDarkMode = true,
          onToggleTheme = {},
          settings = saved,
          onUpdateSettings = {
            applyCount++
            saved = it
          }
        )
      }
    }

    // Open dedicated Navigation Bar popup -> Customize Navigation Bar
    composeRule.onNodeWithTag("settings_category_item_navigation").performScrollTo().assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("action_open_navigation_studio").performScrollTo().performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("nav_studio_dialog").assertIsDisplayed()
    composeRule.onNodeWithTag("nav_studio_preview_card").assertIsDisplayed()

    // Settings visibility switch must stay locked on so user cannot lose Settings access
    composeRule.onNodeWithTag("nav_visibility_switch_settings").performScrollTo().assertIsNotEnabled()

    // Hide Browser, add Social Media Downloader
    composeRule.onNodeWithTag("nav_visibility_switch_browser").performScrollTo().performClick()
    composeRule.onNodeWithTag("nav_visibility_switch_social_media").performScrollTo().performClick()
    composeRule.waitForIdle()

    // Reorder using accessible move button AND drag gesture
    composeRule.onNodeWithTag("nav_move_up_downloads").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("nav_drag_handle_downloads").performScrollTo().performTouchInput {
      swipeDown(startY = centerY, endY = centerY + 260f, durationMillis = 250)
    }
    composeRule.waitForIdle()

    // Switch to Size & Spacing tab and select Compact preset
    composeRule.onNodeWithTag("nav_studio_tab_size").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("nav_preset_compact").performScrollTo().performClick()
    composeRule.waitForIdle()

    // Cancel discards edits
    composeRule.onNodeWithTag("nav_studio_btn_cancel").performClick()
    composeRule.waitForIdle()
    assertEquals(0, applyCount)

    // Reopen, hide Browser, show Social Media, move Downloads first, pick Compact, then Apply
    composeRule.onNodeWithTag("settings_category_item_navigation").performScrollTo().performClick()
    composeRule.onNodeWithTag("action_open_navigation_studio").performScrollTo().performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("nav_visibility_switch_browser").performScrollTo().performClick()
    composeRule.onNodeWithTag("nav_visibility_switch_social_media").performScrollTo().performClick()
    composeRule.onNodeWithTag("nav_move_up_downloads").performScrollTo().performClick()
    composeRule.onNodeWithTag("nav_studio_tab_size").performClick()
    composeRule.onNodeWithTag("nav_preset_compact").performScrollTo().performClick()
    composeRule.onNodeWithTag("nav_studio_btn_apply").performClick()
    composeRule.waitForIdle()

    assertEquals(1, applyCount)
    val applied = NavigationStudioConfig.fromOverridesJson(saved.glassComponentOverridesJson)
    assertFalse(applied.isRouteVisible(Screen.Browser.route))
    assertTrue(applied.isRouteVisible(Screen.SocialMedia.route))
    assertEquals(Screen.Downloads.route, applied.visibleRoutes().first())
    assertEquals(0.86f, applied.widthFraction, 0.001f)
    assertEquals(50f, applied.heightDp, 0.001f)
  }

  @Test
  fun resetToDefaultRestoresOrderVisibilityAndDimensions() {
    val custom = NavigationStudioConfig(
      orderedRoutes = listOf("settings", "files", "home", "downloads", "browser", "social_media"),
      hiddenRoutes = setOf("browser", "files"),
      widthFraction = 0.74f,
      heightDp = 50f
    )
    var saved = DownloadSettingsEntity(glassComponentOverridesJson = custom.mergeIntoOverridesJson("{}"))

    composeRule.setContent {
      MyApplicationTheme(darkTheme = false) {
        SettingsScreen(
          isDarkMode = false,
          onToggleTheme = {},
          settings = saved,
          onUpdateSettings = { saved = it }
        )
      }
    }

    composeRule.onNodeWithTag("settings_category_item_navigation").performScrollTo().performClick()
    composeRule.onNodeWithTag("action_open_navigation_studio").performScrollTo().performClick()
    composeRule.waitForIdle()

    // Show all hidden buttons, then Reset & Apply
    composeRule.onNodeWithTag("nav_btn_show_all").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("nav_studio_btn_reset").performClick()
    composeRule.onNodeWithTag("nav_studio_btn_apply").performClick()
    composeRule.waitForIdle()

    val restored = NavigationStudioConfig.fromOverridesJson(saved.glassComponentOverridesJson)
    assertEquals(NavigationStudioConfig(), restored)
  }

  @Test
  fun floatingNavRespectsCustomWidthHeightHiddenButtonsAndNavigationClicks() {
    val custom = NavigationStudioConfig(
      orderedRoutes = listOf("downloads", "home", "social_media", "settings", "browser", "files"),
      hiddenRoutes = setOf("browser", "files"),
      widthFraction = 0.78f,
      heightDp = 50f,
      cornerRadiusDp = 18f,
      iconSizeDp = 18f,
      labelSizeSp = 9.5f
    )
    val items = custom.visibleRoutes().mapNotNull(::resolveScreenForRoute)
    var selectedRoute by mutableStateOf(Screen.Home.route)

    composeRule.setContent {
      MyApplicationTheme(darkTheme = true) {
        FloatingGlassOvalNavBar(
          items = items,
          currentRoute = selectedRoute,
          config = custom,
          onSelectRoute = { selectedRoute = it }
        )
      }
    }

    val containerBounds = composeRule.onNodeWithTag("floating_nav_container").getUnclippedBoundsInRoot()
    val capsuleBounds = composeRule.onNodeWithTag("floating_nav_capsule").getUnclippedBoundsInRoot()
    assertTrue("Expected compact width < container width", capsuleBounds.width < containerBounds.width)
    assertTrue("Expected height >= 48dp", capsuleBounds.height >= 48.dp)

    // Hidden items are not in the bar
    composeRule.onNodeWithTag("nav_item_browser").assertDoesNotExist()
    composeRule.onNodeWithTag("nav_item_files").assertDoesNotExist()

    // Visible items remain interactive with >=48dp touch targets
    composeRule.onNodeWithTag("nav_item_social_media").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
    assertEquals(Screen.SocialMedia.route, selectedRoute)
    composeRule.onNodeWithTag("nav_item_social_media").assertIsSelected()

    composeRule.onNodeWithTag("nav_item_downloads").performClick()
    assertEquals(Screen.Downloads.route, selectedRoute)
  }

  @Test
  @Config(sdk = [36], qualifiers = "w800dp-h360dp-land")
  fun landscapeNavigationRailDisplaysAllSixItemsIncludingSocialMedia() {
    val config = NavigationStudioConfig(hiddenRoutes = emptySet(), heightDp = 52f)
    val items = config.visibleRoutes().mapNotNull(::resolveScreenForRoute)
    var selectedRoute by mutableStateOf(Screen.Home.route)

    composeRule.setContent {
      MyApplicationTheme(darkTheme = true) {
        FloatingGlassNavigationRail(
          items = items,
          currentRoute = selectedRoute,
          config = config,
          onSelectRoute = { selectedRoute = it }
        )
      }
    }

    composeRule.onNodeWithTag("floating_rail_capsule").assertIsDisplayed()
    composeRule.onNodeWithTag("rail_item_social_media").performScrollTo().assertIsDisplayed().performClick()
    assertEquals(Screen.SocialMedia.route, selectedRoute)
    composeRule.onNodeWithTag("rail_item_social_media").assertIsSelected()
  }

  @Test
  @Config(sdk = [36], qualifiers = "w320dp-h568dp")
  fun smallScreenRendersCompactFloatingNavWithAllSixDestinations() {
    val config = NavigationStudioConfig.compactPreset().copy(hiddenRoutes = emptySet(), widthFraction = 0.96f)
    val items = config.visibleRoutes().mapNotNull(::resolveScreenForRoute)

    composeRule.setContent {
      MyApplicationTheme(darkTheme = false) {
        FloatingGlassOvalNavBar(
          items = items,
          currentRoute = Screen.Home.route,
          config = config,
          onSelectRoute = {}
        )
      }
    }

    composeRule.onNodeWithTag("floating_nav_capsule").assertIsDisplayed()
    items.forEach { screen ->
      composeRule.onNodeWithTag("nav_item_${screen.route}").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }
  }
}
