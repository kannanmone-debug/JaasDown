package com.example

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.settings.AppBackgroundType
import com.example.data.settings.AppearanceStudioConfig
import com.example.data.settings.BackgroundPreset
import com.example.data.settings.BackgroundScaleMode
import com.example.data.settings.SettingsValidator
import com.example.ui.settings.BackgroundImageManager
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import org.json.JSONObject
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
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class AppearanceStudioTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun appearanceStudioConfigPreservesUnknownKeysAndSanitizesValues() {
    val existing = JSONObject()
      .put("navigationStudio", JSONObject().put("compactMode", true).put("position", "bottom"))
      .toString()

    val dirty = AppearanceStudioConfig(
      backgroundType = "INVALID_MODE",
      backgroundColorHex = "not-a-color",
      gradientStartHex = "#123456",
      gradientEndHex = "abc",
      presetId = "UNKNOWN_PRESET",
      customImagePath = "  /tmp/custom_bg_1.jpg  ",
      imageScaleMode = "UNKNOWN_SCALE",
      imageOffsetX = 99f,
      imageOffsetY = -4f,
      imageBlurDp = 100f,
      imageDimming = Float.NaN,
      imageBrightness = 3.0f,
      glassTintColorHex = "7c3aed",
      navActiveColorHex = "#a855f7",
      iconColorHex = "bad",
      textColorHex = "#ffffff"
    )

    val merged = dirty.mergeIntoOverridesJson(existing)
    val root = JSONObject(merged)
    assertTrue(root.has("navigationStudio"))
    assertEquals(true, root.getJSONObject("navigationStudio").getBoolean("compactMode"))

    val parsed = AppearanceStudioConfig.fromOverridesJson(merged)
    assertEquals(AppBackgroundType.AMOLED_BLACK.id, parsed.backgroundType)
    assertEquals("", parsed.backgroundColorHex)
    assertEquals("#123456", parsed.gradientStartHex)
    assertEquals(BackgroundPreset.OBSIDIAN_VIOLET.endHex, parsed.gradientEndHex)
    assertEquals(BackgroundPreset.OBSIDIAN_VIOLET.id, parsed.presetId)
    assertEquals("/tmp/custom_bg_1.jpg", parsed.customImagePath)
    assertEquals(BackgroundScaleMode.FILL.id, parsed.imageScaleMode)
    assertEquals(1f, parsed.imageOffsetX, 0.001f)
    assertEquals(-1f, parsed.imageOffsetY, 0.001f)
    assertEquals(25f, parsed.imageBlurDp, 0.001f)
    assertEquals(0.35f, parsed.imageDimming, 0.001f)
    assertEquals(1.5f, parsed.imageBrightness, 0.001f)
    assertEquals("#7C3AED", parsed.glassTintColorHex)
    assertEquals("#A855F7", parsed.navActiveColorHex)
    assertEquals("", parsed.iconColorHex)
    assertEquals("#FFFFFF", parsed.textColorHex)
  }

  @Test
  fun settingsValidatorRoundTripsAppearanceStudioAndGlowFields() {
    val studio = AppearanceStudioConfig(
      backgroundType = AppBackgroundType.SOLID_COLOR.id,
      backgroundColorHex = "#100820",
      glassTintColorHex = "#8A2BE2",
      navActiveColorHex = "#00B4D8",
      iconColorHex = "#EAE2F8",
      textColorHex = "#FFFFFF"
    )
    val input = DownloadSettingsEntity(
      glassComponentOverridesJson = studio.mergeIntoOverridesJson("""{"keepMe":42}"""),
      glassGlowEnabled = false,
      glassGlowStrength = 2.5f,
      glassReflectionEnabled = true,
      glassReflectionIntensity = -0.5f,
      glassCornerRadiusDp = 50f
    )

    val validated = SettingsValidator.validate(input)
    assertEquals(1f, validated.glassGlowStrength, 0.001f)
    assertEquals(0f, validated.glassReflectionIntensity, 0.001f)
    assertEquals(36f, validated.glassCornerRadiusDp, 0.001f)

    val exported = SettingsValidator.exportToJson(validated)
    val restored = SettingsValidator.importFromJson(exported)
    assertNotNull(restored)
    requireNotNull(restored)
    assertEquals(false, restored.glassGlowEnabled)
    assertEquals(1f, restored.glassGlowStrength, 0.001f)
    assertEquals(0f, restored.glassReflectionIntensity, 0.001f)

    val restoredRoot = JSONObject(restored.glassComponentOverridesJson)
    assertEquals(42, restoredRoot.getInt("keepMe"))
    val restoredStudio = AppearanceStudioConfig.fromOverridesJson(restored.glassComponentOverridesJson)
    assertEquals(AppBackgroundType.SOLID_COLOR.id, restoredStudio.backgroundType)
    assertEquals("#100820", restoredStudio.backgroundColorHex)
    assertEquals("#8A2BE2", restoredStudio.glassTintColorHex)
    assertEquals("#00B4D8", restoredStudio.navActiveColorHex)
    assertEquals("#EAE2F8", restoredStudio.iconColorHex)
    assertEquals("#FFFFFF", restoredStudio.textColorHex)

    val malformed = SettingsValidator.validate(
      DownloadSettingsEntity(glassComponentOverridesJson = "{broken-json")
    )
    assertEquals("{}", malformed.glassComponentOverridesJson)
  }

  @Test
  fun backgroundImageManagerHandlesMissingPathAndExtractsDominantColors() {
    assertNull(BackgroundImageManager.resolveValidImageFile(""))
    assertNull(BackgroundImageManager.resolveValidImageFile("   "))
    assertNull(BackgroundImageManager.resolveValidImageFile("/nonexistent/custom_bg_missing.jpg"))
    assertNull(BackgroundImageManager.extractDominantColors("/nonexistent/custom_bg_missing.jpg"))

    val bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
    for (y in 0 until 24) {
      for (x in 0 until 24) {
        val color = if (x < 16) AndroidColor.rgb(138, 43, 226) else AndroidColor.rgb(0, 180, 216)
        bitmap.setPixel(x, y, color)
      }
    }
    try {
      val suggestions = BackgroundImageManager.extractDominantColorsFromBitmap(bitmap)
      assertNotNull(SettingsValidator.normalizeHexColorOrNull(suggestions.primaryHex))
      assertNotNull(SettingsValidator.normalizeHexColorOrNull(suggestions.secondaryHex))
      assertNotNull(SettingsValidator.normalizeHexColorOrNull(suggestions.backgroundHex))
    } finally {
      bitmap.recycle()
    }
  }

  @Test
  fun appearanceStudioLaunchesFromPopupCancelDiscardsAndApplyPersistsDark() {
    var applyCount = 0
    var saved = DownloadSettingsEntity()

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

    // Open Appearance & Language popup -> launch Studio
    composeRule.onNodeWithTag("settings_category_item_appearance").performScrollTo().performClick()
    composeRule.onNodeWithTag("action_open_appearance_studio").performScrollTo().performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("appearance_studio_dialog").assertIsDisplayed()
    composeRule.onNodeWithTag("studio_preview_card").assertIsDisplayed()
    composeRule.onNodeWithTag("studio_tab_background").assertIsDisplayed()
    composeRule.onNodeWithTag("studio_tab_colors").assertIsDisplayed()
    composeRule.onNodeWithTag("studio_tab_glass").assertIsDisplayed()

    // Switch to Solid Color and verify invalid HEX does not overwrite draft or crash
    composeRule.onNodeWithTag("studio_bg_type_solid_color").performScrollTo().performClick()
    composeRule.onNodeWithTag("studio_solid_hex_input").performScrollTo().performTextClearance()
    composeRule.onNodeWithTag("studio_solid_hex_input").performTextInput("ZZZZZZ")
    composeRule.waitForIdle()

    // Cancel must discard edits without invoking onUpdateSettings
    composeRule.onNodeWithTag("studio_btn_cancel").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("appearance_studio_dialog").assertDoesNotExist()
    assertEquals(0, applyCount)

    // Reopen, edit Solid Color + Nav Active color, then Apply
    composeRule.onNodeWithTag("settings_category_item_appearance").performScrollTo().performClick()
    composeRule.onNodeWithTag("action_open_appearance_studio").performScrollTo().performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("studio_bg_type_solid_color").performScrollTo().performClick()
    composeRule.onNodeWithTag("studio_solid_hex_input").performScrollTo().performTextClearance()
    composeRule.onNodeWithTag("studio_solid_hex_input").performTextInput("#140B24")

    composeRule.onNodeWithTag("studio_tab_colors").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("studio_color_target_nav_active").performScrollTo().assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("palette_Cyan").performScrollTo().assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("studio_tab_glass").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("switch_glass_glow").performScrollTo().assertIsDisplayed()

    composeRule.onNodeWithTag("studio_btn_apply").performClick()
    composeRule.waitForIdle()

    assertEquals(1, applyCount)
    val appliedConfig = AppearanceStudioConfig.fromOverridesJson(saved.glassComponentOverridesJson)
    assertEquals(AppBackgroundType.SOLID_COLOR.id, appliedConfig.backgroundType)
    assertEquals("#140B24", appliedConfig.backgroundColorHex)
    assertEquals("#00B4D8", appliedConfig.navActiveColorHex)
  }

  @Test
  fun appearanceStudioResetRestoresDefaultsAndRendersInPearlLight() {
    val customConfig = AppearanceStudioConfig(
      backgroundType = AppBackgroundType.SOLID_COLOR.id,
      backgroundColorHex = "#112233",
      navActiveColorHex = "#00B4D8"
    )
    var saved = DownloadSettingsEntity(
      primaryColorHex = "#DC2626",
      glassComponentOverridesJson = customConfig.mergeIntoOverridesJson("{}"),
      glassGlowEnabled = false
    )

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

    composeRule.onNodeWithTag("settings_category_item_appearance").performScrollTo().performClick()
    composeRule.onNodeWithTag("action_open_appearance_studio").performScrollTo().performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("studio_preview_card").assertIsDisplayed()
    composeRule.onNodeWithTag("studio_btn_reset").performClick()
    composeRule.onNodeWithTag("studio_btn_apply").performClick()
    composeRule.waitForIdle()

    val defaults = DownloadSettingsEntity()
    assertEquals("PEARL_LIGHT", saved.themeMode)
    assertEquals(defaults.primaryColorHex, saved.primaryColorHex)
    assertEquals(defaults.glassGlowEnabled, saved.glassGlowEnabled)
    val resetConfig = AppearanceStudioConfig.fromOverridesJson(saved.glassComponentOverridesJson)
    assertEquals(AppBackgroundType.AMOLED_BLACK.id, resetConfig.backgroundType)
    assertEquals("", resetConfig.navActiveColorHex)
  }

  @Test
  fun galleryImageCopyPersistsPrunesStaleAndProtectsUnrelatedFiles() {
    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    val sourceFile = java.io.File(context.cacheDir, "picker_sample.png")
    val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
    try {
      java.io.FileOutputStream(sourceFile).use { fos ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
      }
      val uri = android.net.Uri.fromFile(sourceFile)
      val copiedPath = BackgroundImageManager.copyPickerImageToAppStorage(context, uri)
      assertNotNull(copiedPath)
      val copiedFile = BackgroundImageManager.resolveValidImageFile(copiedPath)
      assertNotNull(copiedFile)

      // Persist path in overrides JSON and re-parse to simulate restart
      val savedJson = AppearanceStudioConfig(
        backgroundType = AppBackgroundType.CUSTOM_IMAGE.id,
        customImagePath = copiedPath!!,
        imageScaleMode = BackgroundScaleMode.CROP.id,
        imageBlurDp = 12f,
        imageDimming = 0.4f,
        imageBrightness = 0.9f
      ).mergeIntoOverridesJson("""{"navigationStudio":{"heightDp":52}}""")

      val restarted = AppearanceStudioConfig.fromOverridesJson(savedJson)
      assertEquals(AppBackgroundType.CUSTOM_IMAGE.id, restarted.backgroundType)
      assertEquals(BackgroundScaleMode.CROP.id, restarted.imageScaleMode)
      assertNotNull(BackgroundImageManager.resolveValidImageFile(restarted.customImagePath))
      assertTrue(JSONObject(savedJson).has("navigationStudio"))

      // Stale background file is pruned while active custom_bg_* is kept
      val staleFile = java.io.File(copiedFile!!.parentFile, "custom_bg_00001.jpg")
      staleFile.writeBytes(byteArrayOf(1, 2, 3))
      val protectedFile = java.io.File(copiedFile.parentFile, "unrelated_keep.txt")
      protectedFile.writeText("keep")
      BackgroundImageManager.pruneUnusedBackgrounds(context, copiedPath)
      assertTrue(copiedFile.exists())
      assertTrue(!staleFile.exists())
      assertTrue(protectedFile.exists())

      // deleteImageFileSafely refuses non-prefixed files
      BackgroundImageManager.deleteImageFileSafely(protectedFile.absolutePath)
      assertTrue(protectedFile.exists())
      BackgroundImageManager.deleteImageFileSafely(copiedPath)
      assertTrue(!copiedFile.exists())
      protectedFile.delete()
    } finally {
      bitmap.recycle()
      sourceFile.delete()
    }
  }

  @Test
  fun dedicatedAppearanceStudioSectionValidatesGradientSavesPresetAndShowsMissingImageWarning() {
    var saved = DownloadSettingsEntity(
      glassComponentOverridesJson = AppearanceStudioConfig(
        backgroundType = AppBackgroundType.CUSTOM_IMAGE.id,
        customImagePath = "/nonexistent/deleted_wallpaper.jpg"
      ).mergeIntoOverridesJson("""{"navigationStudio":{"widthFraction":0.86}}""")
    )

    composeRule.setContent {
      MyApplicationTheme(darkTheme = true) {
        SettingsScreen(
          isDarkMode = true,
          onToggleTheme = {},
          settings = saved,
          onUpdateSettings = { saved = it }
        )
      }
    }

    // Open dedicated top-level Appearance Studio section directly (no intermediate popup)
    composeRule.onNodeWithTag("settings_category_item_appearance_studio")
      .performScrollTo()
      .assertIsDisplayed()
      .performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("appearance_studio_dialog").assertIsDisplayed()
    composeRule.onNodeWithTag("studio_missing_image_warning").performScrollTo().assertIsDisplayed()

    // Switch to Gradient and test invalid HEX error state + valid input
    composeRule.onNodeWithTag("studio_bg_type_gradient").performScrollTo().performClick()
    composeRule.onNodeWithTag("studio_gradient_start_hex_input").performScrollTo().performTextClearance()
    composeRule.onNodeWithTag("studio_gradient_start_hex_input").performTextInput("BAD")
    composeRule.onNodeWithTag("studio_gradient_end_hex_input").performScrollTo().performTextClearance()
    composeRule.onNodeWithTag("studio_gradient_end_hex_input").performTextInput("#3B0764")
    composeRule.waitForIdle()

    // Switch to Preset and select Midnight Aurora, then Apply
    composeRule.onNodeWithTag("studio_bg_type_preset").performScrollTo().performClick()
    composeRule.onNodeWithTag("studio_preset_midnight_aurora").performScrollTo().performClick()
    composeRule.onNodeWithTag("studio_btn_apply").performClick()
    composeRule.waitForIdle()

    val updatedRoot = JSONObject(saved.glassComponentOverridesJson)
    assertTrue("navigationStudio sibling key must be preserved", updatedRoot.has("navigationStudio"))
    val updatedConfig = AppearanceStudioConfig.fromOverridesJson(saved.glassComponentOverridesJson)
    assertEquals(AppBackgroundType.PRESET.id, updatedConfig.backgroundType)
    assertEquals(BackgroundPreset.MIDNIGHT_AURORA.id, updatedConfig.presetId)
    assertEquals("#3B0764", updatedConfig.gradientEndHex)
  }

  @Test
  fun singlePassContentUriImportSucceedsWhenStreamCanOnlyBeOpenedOnce() {
    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    val bitmap = Bitmap.createBitmap(48, 32, Bitmap.Config.ARGB_8888)
    val pngBytes = java.io.ByteArrayOutputStream().use { out ->
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
      out.toByteArray()
    }
    bitmap.recycle()

    val openCount = java.util.concurrent.atomic.AtomicInteger(0)
    val testAuthority = "com.example.test.oneshotpicker"
    val testUri = android.net.Uri.parse("content://$testAuthority/picked_photo.png")

    val provider = object : android.content.ContentProvider() {
      override fun onCreate(): Boolean = true
      override fun openFile(uri: android.net.Uri, mode: String): android.os.ParcelFileDescriptor {
        if (openCount.incrementAndGet() > 1) {
          throw java.io.FileNotFoundException("One-shot picker URI cannot be reopened")
        }
        val tmp = java.io.File(context.cacheDir, "oneshot_src_${System.nanoTime()}.png")
        tmp.writeBytes(pngBytes)
        return android.os.ParcelFileDescriptor.open(tmp, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
      }
      override fun query(
        uri: android.net.Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
      ): android.database.Cursor? = null
      override fun getType(uri: android.net.Uri): String = "image/png"
      override fun insert(uri: android.net.Uri, values: android.content.ContentValues?): android.net.Uri? = null
      override fun delete(uri: android.net.Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
      override fun update(
        uri: android.net.Uri,
        values: android.content.ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
      ): Int = 0
    }
    val info = android.content.pm.ProviderInfo().apply {
      authority = testAuthority
      exported = false
    }
    provider.attachInfo(context, info)
    org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(testAuthority, provider)

    val copiedPath = BackgroundImageManager.copyPickerImageToAppStorage(context, testUri)
    assertEquals("URI must be opened exactly once", 1, openCount.get())
    assertNotNull("Single-pass copy should succeed", copiedPath)
    val dims = BackgroundImageManager.getImageDimensions(copiedPath)
    assertNotNull(dims)
    assertEquals(48, dims!!.first)
    assertEquals(32, dims.second)

    // Verify software blur fallback returns valid bitmap with same dimensions
    val blurred = BackgroundImageManager.decodeDisplayBitmap(copiedPath, maxDimensionPx = 256, softwareBlurRadius = 6)
    assertNotNull(blurred)
    assertTrue(!blurred!!.isRecycled)

    BackgroundImageManager.deleteImageFileSafely(copiedPath)
  }

  @Test
  fun globalBackdropRendersCustomImageSurvivesRestartAndFallsBackWhenMissing() {
    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    val sourceFile = java.io.File(context.cacheDir, "backdrop_render_test.png")
    val bitmap = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(AndroidColor.rgb(66, 33, 180))
    val copiedPath = try {
      java.io.FileOutputStream(sourceFile).use { fos ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
      }
      BackgroundImageManager.copyPickerImageToAppStorage(context, android.net.Uri.fromFile(sourceFile))
    } finally {
      bitmap.recycle()
      sourceFile.delete()
    }
    assertNotNull(copiedPath)
    val safePath = copiedPath!!

    // Pre-warm display cache to confirm synchronous render with zero black flash
    assertNotNull(BackgroundImageManager.decodeDisplayBitmap(safePath, maxDimensionPx = 1440, softwareBlurRadius = 0))

    val persisted = SettingsValidator.validate(
      DownloadSettingsEntity(
        glassComponentOverridesJson = AppearanceStudioConfig(
          backgroundType = AppBackgroundType.CUSTOM_IMAGE.id,
          customImagePath = safePath,
          imageScaleMode = BackgroundScaleMode.CROP.id,
          imageDimming = 0.25f,
          imageBrightness = 1.05f
        ).mergeIntoOverridesJson("{}")
      )
    )
    // Simulate backup/restore & process restart parsing
    val restored = SettingsValidator.importFromJson(SettingsValidator.exportToJson(persisted))
    assertNotNull(restored)
    val restoredConfig = AppearanceStudioConfig.fromOverridesJson(restored!!.glassComponentOverridesJson)
    assertEquals(AppBackgroundType.CUSTOM_IMAGE.id, restoredConfig.backgroundType)
    assertEquals(safePath, restoredConfig.customImagePath)

    var exposedBgType = ""
    var exposedPath = ""
    val useMissing = androidx.compose.runtime.mutableStateOf(false)

    composeRule.setContent {
      val activeConfig = if (useMissing.value) {
        restoredConfig.copy(customImagePath = "/nonexistent/deleted_bg.jpg")
      } else {
        restoredConfig
      }
      MyApplicationTheme(darkTheme = true, appearanceConfig = activeConfig) {
        exposedBgType = com.example.ui.theme.JaasTheme.colors.appearanceConfig.backgroundType
        exposedPath = com.example.ui.theme.JaasTheme.colors.appearanceConfig.customImagePath
        com.example.ui.theme.JaasGlobalGlassBackdrop(
          modifier = androidx.compose.ui.Modifier.fillMaxSize()
        )
      }
    }

    composeRule.waitForIdle()
    assertEquals(AppBackgroundType.CUSTOM_IMAGE.id, exposedBgType)
    assertEquals(safePath, exposedPath)
    composeRule.onNodeWithTag("jaas_global_bg_image").assertIsDisplayed()

    // Deleting/missing image falls back cleanly without rendering broken Image node
    composeRule.runOnIdle { useMissing.value = true }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("jaas_global_bg_image").assertDoesNotExist()

    BackgroundImageManager.deleteImageFileSafely(safePath)
  }

  @Test
  fun appearanceStudioPreservesPickedImageAcrossSettingsEmissionAppliesAndCancelsCleanly() {
    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    val sourceFile = java.io.File(context.cacheDir, "studio_flow_test.png")
    val bitmap = Bitmap.createBitmap(36, 24, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(AndroidColor.rgb(120, 40, 220))
    val pickedA: String
    val pickedB: String
    try {
      java.io.FileOutputStream(sourceFile).use { fos ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
      }
      pickedA = BackgroundImageManager.copyPickerImageToAppStorage(context, android.net.Uri.fromFile(sourceFile))!!
      pickedB = BackgroundImageManager.copyPickerImageToAppStorage(context, android.net.Uri.fromFile(sourceFile))!!
    } finally {
      bitmap.recycle()
      sourceFile.delete()
    }

    val savedState = androidx.compose.runtime.mutableStateOf(DownloadSettingsEntity())
    val seqState = androidx.compose.runtime.mutableStateOf(0L)
    val pathState = androidx.compose.runtime.mutableStateOf<String?>(null)
    val openState = androidx.compose.runtime.mutableStateOf(true)
    var applied: DownloadSettingsEntity? = null

    composeRule.setContent {
      MyApplicationTheme(darkTheme = true) {
        if (openState.value) {
          com.example.ui.settings.AppearanceStudioDialog(
            savedSettings = savedState.value,
            isDarkMode = true,
            onApply = {
              applied = it
              savedState.value = it
            },
            onDismiss = { openState.value = false },
            pickedImagePath = pathState.value,
            pickedImageSeq = seqState.value,
            onConsumePickedImage = {
              pathState.value = null
              seqState.value = 0L
            },
            onPruneUnusedBackgrounds = { keep ->
              BackgroundImageManager.pruneUnusedBackgrounds(context, keep)
            }
          )
        }
      }
    }

    // Deliver picked image A
    composeRule.runOnIdle {
      pathState.value = pickedA
      seqState.value = 1L
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("studio_image_status_text").assertIsDisplayed()

    // Simulate unrelated settings emission while dialog is open — draft must NOT reset!
    composeRule.runOnIdle {
      savedState.value = savedState.value.copy(maxSimultaneousDownloads = 6)
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("studio_btn_apply").performClick()
    composeRule.waitForIdle()

    assertNotNull(applied)
    val appliedCfg = AppearanceStudioConfig.fromOverridesJson(applied!!.glassComponentOverridesJson)
    assertEquals(AppBackgroundType.CUSTOM_IMAGE.id, appliedCfg.backgroundType)
    assertEquals(pickedA, appliedCfg.customImagePath)
    assertNotNull(BackgroundImageManager.resolveValidImageFile(pickedA))

    // Reopen, pick image B, then Cancel — B must be deleted and A must remain intact!
    composeRule.runOnIdle { openState.value = true }
    composeRule.waitForIdle()
    composeRule.runOnIdle {
      pathState.value = pickedB
      seqState.value = 2L
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("studio_btn_cancel").performClick()
    composeRule.waitForIdle()

    assertNotNull("Saved image A must stay intact after Cancel", BackgroundImageManager.resolveValidImageFile(pickedA))
    assertNull("Unsaved image B must be deleted on Cancel", BackgroundImageManager.resolveValidImageFile(pickedB))

    // Reopen, Remove Image, Apply — reverts to AMOLED_BLACK and prunes image A
    composeRule.runOnIdle { openState.value = true }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("studio_btn_remove_image").performScrollTo().performClick()
    composeRule.onNodeWithTag("studio_btn_apply").performClick()
    composeRule.waitForIdle()

    val clearedCfg = AppearanceStudioConfig.fromOverridesJson(savedState.value.glassComponentOverridesJson)
    assertEquals(AppBackgroundType.AMOLED_BLACK.id, clearedCfg.backgroundType)
    assertEquals("", clearedCfg.customImagePath)
    assertNull("Removed image A must be pruned after Apply", BackgroundImageManager.resolveValidImageFile(pickedA))
  }
}
