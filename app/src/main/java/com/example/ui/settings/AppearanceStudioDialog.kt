package com.example.ui.settings

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.settings.AppBackgroundType
import com.example.data.settings.AppearanceStudioConfig
import com.example.data.settings.BackgroundPreset
import com.example.data.settings.BackgroundScaleMode
import com.example.data.settings.SettingsValidator
import com.example.data.settings.SuggestedAccentColors
import com.example.ui.theme.JaasGlobalGlassBackdrop
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.liquidGlassSurfaceDecoration
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class StudioTab(val label: String) {
  BACKGROUND("Background"),
  COLORS("Colors"),
  GLASS("Glass")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceStudioDialog(
  savedSettings: DownloadSettingsEntity,
  isDarkMode: Boolean,
  onApply: (DownloadSettingsEntity) -> Unit,
  onDismiss: () -> Unit,
  pickedImagePath: String? = null,
  pickedImageSeq: Long = 0L,
  pickedImageError: String? = null,
  isImportingImage: Boolean = false,
  onPickImageRequested: (() -> Unit)? = null,
  onConsumePickedImage: () -> Unit = {},
  onPruneUnusedBackgrounds: ((String) -> Unit)? = null
) {
  val appContext = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  val initialConfig = remember {
    AppearanceStudioConfig.fromOverridesJson(savedSettings.glassComponentOverridesJson)
  }
  val savedImagePathAtOpen = remember { initialConfig.customImagePath }

  // Key once per dialog session so unrelated Flow emissions never wipe out the user's draft edits.
  var draftSettings by remember { mutableStateOf(savedSettings) }
  var draftConfig by remember { mutableStateOf(initialConfig) }
  val latestDraftConfig by rememberUpdatedState(draftConfig)
  val latestDraftSettings by rememberUpdatedState(draftSettings)

  var activeTab by remember { mutableStateOf(StudioTab.BACKGROUND) }
  var suggestedColors by remember { mutableStateOf<SuggestedAccentColors?>(null) }
  var imageStatusMessage by remember { mutableStateOf<String?>(null) }
  var copiedDraftImagePaths by remember { mutableStateOf<List<String>>(emptyList()) }

  fun updateDraftConfig(next: AppearanceStudioConfig) {
    val clean = next.sanitize()
    draftConfig = clean
    draftSettings = latestDraftSettings.copy(
      glassComponentOverridesJson = clean.mergeIntoOverridesJson(latestDraftSettings.glassComponentOverridesJson)
    )
  }

  suspend fun applyImportedImagePath(savedPath: String) {
    if (savedPath !in copiedDraftImagePaths) {
      copiedDraftImagePaths = copiedDraftImagePaths + savedPath
    }
    updateDraftConfig(
      latestDraftConfig.copy(
        backgroundType = AppBackgroundType.CUSTOM_IMAGE.id,
        customImagePath = savedPath
      )
    )
    val dims = withContext(Dispatchers.IO) {
      BackgroundImageManager.getImageDimensions(savedPath)
    }
    val suggestions = withContext(Dispatchers.IO) {
      BackgroundImageManager.extractDominantColors(savedPath)
    }
    suggestedColors = suggestions
    val dimLabel = dims?.let { " (${it.first}×${it.second})" }.orEmpty()
    imageStatusMessage = if (suggestions != null) {
      "Image ready$dimLabel. Tap Apply to set as app background."
    } else {
      "Image imported$dimLabel. Tap Apply to save."
    }
  }

  LaunchedEffect(pickedImageSeq, pickedImagePath, pickedImageError, isImportingImage) {
    when {
      isImportingImage -> imageStatusMessage = "Importing image..."
      pickedImageSeq > 0L && !pickedImagePath.isNullOrBlank() -> {
        applyImportedImagePath(pickedImagePath)
        onConsumePickedImage()
      }
      pickedImageSeq > 0L && !pickedImageError.isNullOrBlank() -> {
        imageStatusMessage = pickedImageError
        onConsumePickedImage()
      }
    }
  }

  fun discardAndClose() {
    copiedDraftImagePaths.forEach { path ->
      if (path != savedImagePathAtOpen) {
        BackgroundImageManager.deleteImageFileSafely(path)
      }
    }
    onDismiss()
  }

  val registryOwner = LocalActivityResultRegistryOwner.current
  val fallbackLaunch: (() -> Unit)? = if (onPickImageRequested == null && registryOwner != null) {
    val fallbackPhotoPickerLauncher = rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
      if (uri != null) {
        imageStatusMessage = "Importing image..."
        scope.launch {
          val savedPath = withContext(Dispatchers.IO) {
            BackgroundImageManager.copyPickerImageToAppStorage(appContext, uri)
          }
          if (savedPath != null) {
            applyImportedImagePath(savedPath)
          } else {
            imageStatusMessage = "Could not import selected image. Try another photo format."
          }
        }
      }
    }
    val launchFallback: () -> Unit = {
      fallbackPhotoPickerLauncher.launch(
        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
      )
    }
    launchFallback
  } else {
    null
  }

  Dialog(
    onDismissRequest = { discardAndClose() },
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      dismissOnBackPress = true,
      dismissOnClickOutside = false,
      decorFitsSystemWindows = false
    )
  ) {
    val statusPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val primaryColor = MaterialTheme.colorScheme.primary
    val colors = JaasTheme.colors
    val panelShape = RoundedCornerShape(24.dp)
    val panelBg = if (colors.isDark) Color(0xEC07040E) else Color(0xF2FAF6FF)

    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = if (colors.isDark) 0.70f else 0.42f))
        .imePadding()
        .padding(
          start = 10.dp,
          end = 10.dp,
          top = statusPad + 8.dp,
          bottom = navPad + 8.dp
        ),
      contentAlignment = Alignment.Center
    ) {
      Surface(
        shape = panelShape,
        color = panelBg,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(
          width = 0.9.dp,
          brush = Brush.linearGradient(
            listOf(
              Color.White.copy(alpha = if (colors.isDark) 0.34f else 0.72f),
              primaryColor.copy(alpha = 0.48f)
            )
          )
        ),
        modifier = Modifier
          .widthIn(max = 560.dp)
          .fillMaxWidth()
          .fillMaxHeight(0.94f)
          .clip(panelShape)
          .testTag("appearance_studio_dialog")
      ) {
        Column(modifier = Modifier.fillMaxSize()) {
          // Header
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            SettingsTonalIconSquare(icon = Icons.Default.Palette)
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Appearance Studio",
                style = JaasTheme.typography.sectionHeading,
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = "Live preview · Changes save on Apply",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
            IconButton(
              onClick = { discardAndClose() },
              modifier = Modifier.testTag("studio_btn_close")
            ) {
              Icon(Icons.Default.Close, contentDescription = "Close Appearance Studio", modifier = Modifier.size(20.dp))
            }
          }

          // Pinned Live Preview Card
          StudioLivePreviewCard(
            draftSettings = draftSettings,
            draftConfig = draftConfig,
            isDarkMode = isDarkMode,
            modifier = Modifier
              .padding(horizontal = 12.dp, vertical = 6.dp)
              .testTag("studio_preview_card")
          )

          // Studio Section Tabs
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            StudioTab.entries.forEach { tab ->
              FilterChip(
                selected = activeTab == tab,
                onClick = { activeTab = tab },
                label = { Text(tab.label, style = JaasTheme.typography.button) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("studio_tab_${tab.name.lowercase()}")
              )
            }
          }

          HorizontalDivider(thickness = 0.75.dp, color = colors.glassBorder.copy(alpha = 0.35f))

          // Scrollable Tab Content
          Column(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .verticalScroll(rememberScrollState())
              .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            when (activeTab) {
              StudioTab.BACKGROUND -> BackgroundTabContent(
                config = draftConfig,
                isDarkMode = isDarkMode,
                imageStatusMessage = imageStatusMessage,
                suggestedColors = suggestedColors,
                onConfigChange = { updateDraftConfig(it) },
                onPickImage = {
                  if (onPickImageRequested != null) {
                    onPickImageRequested()
                  } else {
                    fallbackLaunch?.invoke()
                  }
                },
                onAnalyzeCurrentImage = {
                  scope.launch {
                    val extracted = withContext(Dispatchers.IO) {
                      BackgroundImageManager.extractDominantColors(draftConfig.customImagePath)
                    }
                    suggestedColors = extracted
                    imageStatusMessage = if (extracted != null) {
                      "Dominant colors extracted. Tap Apply Suggestions to use them."
                    } else {
                      "Custom image not found or unreadable."
                    }
                  }
                },
                onRemoveImage = {
                  updateDraftConfig(
                    draftConfig.copy(
                      backgroundType = AppBackgroundType.AMOLED_BLACK.id,
                      customImagePath = ""
                    )
                  )
                  suggestedColors = null
                  imageStatusMessage = "Custom image removed."
                },
                onApplySuggestions = { suggested ->
                  val updatedConfig = draftConfig.copy(backgroundColorHex = suggested.backgroundHex)
                  draftConfig = updatedConfig
                  draftSettings = draftSettings.copy(
                    themeMode = "DUAL",
                    primaryColorHex = suggested.primaryHex,
                    secondaryColorHex = suggested.secondaryHex,
                    glassComponentOverridesJson = updatedConfig.mergeIntoOverridesJson(draftSettings.glassComponentOverridesJson)
                  )
                  imageStatusMessage = "Suggested colors applied to preview. Tap Apply to save."
                }
              )

              StudioTab.COLORS -> ColorStudioSection(
                settings = draftSettings,
                onUpdateSettings = { draftSettings = it },
                appearanceConfig = draftConfig,
                onUpdateAppearanceConfig = { updateDraftConfig(it) },
                showActionButtons = false
              )

              StudioTab.GLASS -> LiquidGlassControlCenter(
                settings = draftSettings,
                onUpdateSettings = { draftSettings = it }
              )
            }
          }

          HorizontalDivider(thickness = 0.75.dp, color = colors.glassBorder.copy(alpha = 0.4f))

          // Pinned Footer: Cancel / Reset / Apply
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            TextButton(
              onClick = { discardAndClose() },
              modifier = Modifier.testTag("studio_btn_cancel")
            ) {
              Text("Cancel")
            }
            OutlinedButton(
              onClick = {
                val defaults = DownloadSettingsEntity()
                val resetConfig = AppearanceStudioConfig()
                draftConfig = resetConfig
                draftSettings = draftSettings.copy(
                  themeMode = if (isDarkMode) "AMOLED_DARK" else "PEARL_LIGHT",
                  primaryColorHex = defaults.primaryColorHex,
                  secondaryColorHex = defaults.secondaryColorHex,
                  glassTransparency = defaults.glassTransparency,
                  backgroundBlur = defaults.backgroundBlur,
                  glassBorderIntensity = defaults.glassBorderIntensity,
                  backgroundTintIntensity = defaults.backgroundTintIntensity,
                  glassGlowEnabled = defaults.glassGlowEnabled,
                  glassGlowStrength = defaults.glassGlowStrength,
                  glassReflectionEnabled = defaults.glassReflectionEnabled,
                  glassReflectionIntensity = defaults.glassReflectionIntensity,
                  glassReducedEffects = defaults.glassReducedEffects,
                  glassHighContrastEnabled = defaults.glassHighContrastEnabled,
                  glassStylePreset = defaults.glassStylePreset,
                  glassComponentOverridesJson = resetConfig.mergeIntoOverridesJson(draftSettings.glassComponentOverridesJson)
                )
                suggestedColors = null
                imageStatusMessage = "Preview reset to defaults. Tap Apply to save."
              },
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.testTag("studio_btn_reset")
            ) {
              Text("Reset")
            }
            Spacer(modifier = Modifier.weight(1f))
            Button(
              onClick = {
                val keepPath = draftConfig.customImagePath
                val validated = SettingsValidator.validate(
                  draftSettings.copy(
                    glassComponentOverridesJson = draftConfig.mergeIntoOverridesJson(draftSettings.glassComponentOverridesJson)
                  )
                )
                onApply(validated)
                if (onPruneUnusedBackgrounds != null) {
                  onPruneUnusedBackgrounds(keepPath)
                } else {
                  BackgroundImageManager.pruneUnusedBackgrounds(appContext, keepPath)
                }
                onDismiss()
              },
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.testTag("studio_btn_apply")
            ) {
              Text("Apply")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StudioLivePreviewCard(
  draftSettings: DownloadSettingsEntity,
  draftConfig: AppearanceStudioConfig,
  isDarkMode: Boolean,
  modifier: Modifier = Modifier
) {
  MyApplicationTheme(
    darkTheme = isDarkMode,
    themeMode = draftSettings.themeMode,
    primaryColorHex = draftSettings.primaryColorHex,
    secondaryColorHex = draftSettings.secondaryColorHex,
    glassTransparency = draftSettings.glassTransparency,
    backgroundBlur = draftSettings.backgroundBlur,
    glassBorderIntensity = draftSettings.glassBorderIntensity,
    backgroundTintIntensity = draftSettings.backgroundTintIntensity,
    accentSaturation = draftSettings.accentSaturation,
    accentVibrance = draftSettings.accentVibrance,
    adaptiveGlassAccent = draftSettings.adaptiveGlassAccent,
    glassReducedEffects = draftSettings.glassReducedEffects,
    glassGlowEnabled = draftSettings.glassGlowEnabled,
    glassGlowStrength = draftSettings.glassGlowStrength,
    glassReflectionEnabled = draftSettings.glassReflectionEnabled,
    glassReflectionIntensity = draftSettings.glassReflectionIntensity,
    appearanceConfig = draftConfig
  ) {
    val previewColors = JaasTheme.colors
    val cardShape = RoundedCornerShape(18.dp)
    val glassShape = RoundedCornerShape(14.dp)
    val navActive = previewColors.navActiveColor ?: MaterialTheme.colorScheme.primary

    Box(
      modifier = modifier
        .fillMaxWidth()
        .height(142.dp)
        .clip(cardShape)
        .border(0.85.dp, previewColors.glassBorder, cardShape)
    ) {
      JaasGlobalGlassBackdrop(
        modifier = Modifier.fillMaxSize(),
        overrideConfig = draftConfig
      )

      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
      ) {
        // Sample translucent glass card
        Surface(
          shape = glassShape,
          color = previewColors.glassSurfaceElevated,
          border = BorderStroke(0.8.dp, previewColors.glassBorder),
          modifier = Modifier
            .fillMaxWidth()
            .clip(glassShape)
            .liquidGlassSurfaceDecoration(
              shape = glassShape,
              accentColor = MaterialTheme.colorScheme.primary,
              isDark = previewColors.isDark,
              glowAlpha = if (previewColors.isDark) 0.20f else 0.10f,
              specularIntensity = 0.28f
            )
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(
                imageVector = Icons.Default.Download,
                contentDescription = null,
                tint = previewColors.customIconColor ?: MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
              )
              Column {
                Text(
                  text = "Sample Glass Card",
                  style = JaasTheme.typography.cardTitle,
                  color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                  text = "Opacity ${(draftSettings.glassTransparency * 100).roundToInt()}% · Blur ${draftSettings.backgroundBlur.roundToInt()}dp",
                  style = JaasTheme.typography.metadata,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }
            Button(
              onClick = {},
              shape = RoundedCornerShape(10.dp),
              colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
              modifier = Modifier.height(30.dp)
            ) {
              Text("Btn", style = JaasTheme.typography.metadata)
            }
          }
        }

        // Sample floating navigation capsule
        Surface(
          shape = RoundedCornerShape(50),
          color = previewColors.glassSurface,
          border = BorderStroke(0.75.dp, previewColors.glassBorder),
          modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
        ) {
          Row(
            modifier = Modifier
              .fillMaxSize()
              .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
          ) {
            val items = listOf(
              Icons.Default.Home to "Home",
              Icons.Default.Download to "Queue",
              Icons.Default.Folder to "Files",
              Icons.Default.Settings to "More"
            )
            items.forEachIndexed { index, (icon, label) ->
              val active = index == 0
              val tint = if (active) navActive else (previewColors.customIconColor ?: MaterialTheme.colorScheme.onSurfaceVariant)
              Row(
                modifier = Modifier
                  .clip(RoundedCornerShape(50))
                  .background(if (active) navActive.copy(alpha = 0.20f) else Color.Transparent)
                  .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                Text(label, style = JaasTheme.typography.metadata, color = tint, maxLines = 1)
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackgroundTabContent(
  config: AppearanceStudioConfig,
  isDarkMode: Boolean,
  imageStatusMessage: String?,
  suggestedColors: SuggestedAccentColors?,
  onConfigChange: (AppearanceStudioConfig) -> Unit,
  onPickImage: () -> Unit,
  onAnalyzeCurrentImage: () -> Unit,
  onRemoveImage: () -> Unit,
  onApplySuggestions: (SuggestedAccentColors) -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    Text("Background Source", style = JaasTheme.typography.cardTitle)
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      AppBackgroundType.entries.forEach { bgType ->
        FilterChip(
          selected = config.backgroundType == bgType.id,
          onClick = { onConfigChange(config.copy(backgroundType = bgType.id)) },
          label = { Text(bgType.label, style = JaasTheme.typography.metadata) },
          modifier = Modifier.testTag("studio_bg_type_${bgType.id.lowercase()}")
        )
      }
    }

    when (AppBackgroundType.fromId(config.backgroundType)) {
      AppBackgroundType.AMOLED_BLACK -> {
        Text(
          text = if (isDarkMode) "Pure AMOLED Black with subtle violet glass aurora." else "Pearl Light with soft lavender glass depth.",
          style = JaasTheme.typography.secondary,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }

      AppBackgroundType.SOLID_COLOR -> {
        var solidHex by remember(config.backgroundColorHex) {
          mutableStateOf(config.backgroundColorHex.ifBlank { if (isDarkMode) "#000000" else "#FBF8FF" })
        }
        val valid = SettingsValidator.normalizeHexColorOrNull(solidHex) != null
        OutlinedTextField(
          value = solidHex,
          onValueChange = { input ->
            solidHex = input
            SettingsValidator.normalizeHexColorOrNull(input)?.let { norm ->
              onConfigChange(config.copy(backgroundColorHex = norm))
            }
          },
          isError = !valid,
          label = { Text("Solid Background HEX (#RRGGBB)") },
          supportingText = if (!valid) {
            { Text("Enter valid 6-digit hex (e.g. #100820)") }
          } else null,
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("studio_solid_hex_input")
        )
        PresetColorDots(
          hexes = listOf("#000000", "#07040C", "#0D0B18", "#0A192F", "#120A1E", "#1A0B14", "#FBF8FF", "#EEF2FF"),
          selectedHex = solidHex,
          onSelect = { hex ->
            solidHex = hex
            onConfigChange(config.copy(backgroundColorHex = hex))
          }
        )
      }

      AppBackgroundType.GRADIENT -> {
        var startHex by remember(config.gradientStartHex) { mutableStateOf(config.gradientStartHex) }
        var endHex by remember(config.gradientEndHex) { mutableStateOf(config.gradientEndHex) }
        val startValid = SettingsValidator.normalizeHexColorOrNull(startHex) != null
        val endValid = SettingsValidator.normalizeHexColorOrNull(endHex) != null
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          OutlinedTextField(
            value = startHex,
            onValueChange = { input ->
              startHex = input
              SettingsValidator.normalizeHexColorOrNull(input)?.let { norm ->
                onConfigChange(config.copy(gradientStartHex = norm))
              }
            },
            isError = !startValid,
            label = { Text("Start HEX") },
            supportingText = if (!startValid) {
              { Text("Invalid HEX") }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).testTag("studio_gradient_start_hex_input")
          )
          OutlinedTextField(
            value = endHex,
            onValueChange = { input ->
              endHex = input
              SettingsValidator.normalizeHexColorOrNull(input)?.let { norm ->
                onConfigChange(config.copy(gradientEndHex = norm))
              }
            },
            isError = !endValid,
            label = { Text("End HEX") },
            supportingText = if (!endValid) {
              { Text("Invalid HEX") }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).testTag("studio_gradient_end_hex_input")
          )
        }
      }

      AppBackgroundType.PRESET -> {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          BackgroundPreset.entries.forEach { preset ->
            val selected = config.presetId == preset.id
            Surface(
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(
                if (selected) 2.dp else 0.8.dp,
                if (selected) MaterialTheme.colorScheme.primary else JaasTheme.colors.glassBorder
              ),
              modifier = Modifier
                .height(48.dp)
                .widthIn(min = 128.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { onConfigChange(config.copy(presetId = preset.id)) }
                .testTag("studio_preset_${preset.id.lowercase()}")
            ) {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .background(
                    Brush.linearGradient(
                      listOf(
                        parseHexColor(preset.startHex, Color.Black),
                        parseHexColor(preset.endHex, Color(0xFF4B0082))
                      )
                    )
                  )
                  .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart
              ) {
                Text(
                  text = preset.label,
                  style = JaasTheme.typography.metadata,
                  color = if (preset.isDark) Color.White else Color(0xFF1D1A22),
                  maxLines = 1
                )
              }
            }
          }
        }
      }

      AppBackgroundType.CUSTOM_IMAGE -> {
        val validFile = remember(config.customImagePath) {
          BackgroundImageManager.resolveValidImageFile(config.customImagePath)
        }
        val imageDims = remember(validFile?.absolutePath, validFile?.length()) {
          validFile?.let { BackgroundImageManager.getImageDimensions(it.absolutePath) }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Button(
            onClick = onPickImage,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).testTag("studio_btn_pick_image")
          ) {
            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (validFile != null) "Change Image" else "Choose Image")
          }
          if (config.customImagePath.isNotBlank()) {
            OutlinedButton(
              onClick = onRemoveImage,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.testTag("studio_btn_remove_image")
            ) {
              Icon(Icons.Default.DeleteOutline, contentDescription = "Remove image", modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Remove")
            }
          }
        }

        if (config.customImagePath.isNotBlank() && validFile == null) {
          Text(
            text = "Saved background image is missing or unreadable. Choose a new image or remove it to restore default.",
            style = JaasTheme.typography.metadata,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("studio_missing_image_warning")
          )
        }

        val effectiveStatus = imageStatusMessage ?: if (validFile != null && imageDims != null) {
          "Active image (${imageDims.first}×${imageDims.second})"
        } else {
          null
        }
        if (!effectiveStatus.isNullOrBlank()) {
          Text(
            text = effectiveStatus,
            style = JaasTheme.typography.metadata,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("studio_image_status_text")
          )
        }

        if (validFile != null) {
          Text("Image Framing", style = JaasTheme.typography.navLabel)
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BackgroundScaleMode.entries.forEach { mode ->
              FilterChip(
                selected = config.imageScaleMode == mode.id,
                onClick = { onConfigChange(config.copy(imageScaleMode = mode.id)) },
                label = { Text(mode.label, style = JaasTheme.typography.metadata) },
                modifier = Modifier.testTag("studio_scale_${mode.id.lowercase()}")
              )
            }
          }

          Text("Horizontal Position (${(config.imageOffsetX * 100).roundToInt()}%)", style = JaasTheme.typography.secondary)
          Slider(
            value = config.imageOffsetX,
            onValueChange = { onConfigChange(config.copy(imageOffsetX = it)) },
            valueRange = -1f..1f
          )

          Text("Vertical Position (${(config.imageOffsetY * 100).roundToInt()}%)", style = JaasTheme.typography.secondary)
          Slider(
            value = config.imageOffsetY,
            onValueChange = { onConfigChange(config.copy(imageOffsetY = it)) },
            valueRange = -1f..1f
          )

          Text("Background Blur (${config.imageBlurDp.roundToInt()} dp)", style = JaasTheme.typography.secondary)
          Slider(
            value = config.imageBlurDp,
            onValueChange = { onConfigChange(config.copy(imageBlurDp = it)) },
            valueRange = 0f..25f
          )

          Text("Dimming Overlay (${(config.imageDimming * 100).roundToInt()}%)", style = JaasTheme.typography.secondary)
          Slider(
            value = config.imageDimming,
            onValueChange = { onConfigChange(config.copy(imageDimming = it)) },
            valueRange = 0f..0.85f
          )

          Text("Brightness (${(config.imageBrightness * 100).roundToInt()}%)", style = JaasTheme.typography.secondary)
          Slider(
            value = config.imageBrightness,
            onValueChange = { onConfigChange(config.copy(imageBrightness = it)) },
            valueRange = 0.4f..1.5f
          )

          if (suggestedColors == null) {
            OutlinedButton(
              onClick = onAnalyzeCurrentImage,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Suggest Matching Accent Colors")
            }
          }
        }

        if (suggestedColors != null) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = JaasTheme.colors.glassSurfaceElevated,
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth().testTag("studio_suggested_colors_card")
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text("Suggested Accent Colors", style = JaasTheme.typography.cardTitle)
              }
              Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SwatchTag("Primary", suggestedColors.primaryHex)
                SwatchTag("Secondary", suggestedColors.secondaryHex)
                SwatchTag("Backdrop", suggestedColors.backgroundHex)
              }
              Button(
                onClick = { onApplySuggestions(suggestedColors) },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().testTag("studio_btn_apply_suggestions")
              ) {
                Text("Apply Suggestions to Preview")
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PresetColorDots(
  hexes: List<String>,
  selectedHex: String,
  onSelect: (String) -> Unit
) {
  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    hexes.forEach { hex ->
      val col = parseHexColor(hex, Color.Black)
      val selected = selectedHex.equals(hex, ignoreCase = true)
      Box(
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .size(36.dp)
          .clip(CircleShape)
          .background(col)
          .border(
            width = if (selected) 2.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
            shape = CircleShape
          )
          .clickable { onSelect(hex) }
      )
    }
  }
}

@Composable
private fun SwatchTag(label: String, hex: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(
      modifier = Modifier
        .size(20.dp)
        .clip(CircleShape)
        .background(parseHexColor(hex, Color.Gray))
        .border(0.75.dp, Color.White.copy(alpha = 0.4f), CircleShape)
    )
    Text(label, style = JaasTheme.typography.metadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}
