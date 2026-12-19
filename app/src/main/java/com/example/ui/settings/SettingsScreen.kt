package com.example.ui.settings

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.entity.DownloadSettingsEntity
import com.example.ui.components.PremiumGlassIconButton
import com.example.ui.theme.JaasTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
  isDarkMode: Boolean,
  onToggleTheme: () -> Unit,
  languageCode: String = "en",
  onSelectLanguage: (String) -> Unit = {},
  settings: DownloadSettingsEntity,
  storageUri: String = "",
  storageDisplayName: String = "",
  onChangeStorageLocation: () -> Unit = {},
  onRestoreDefaultStorage: () -> Unit = {},
  defaultDirectoryDisplay: String = "",
  statusMessage: String? = null,
  onClearStatusMessage: () -> Unit = {},
  onUpdateSettings: (DownloadSettingsEntity) -> Unit,
  onResetSettings: () -> Unit = {},
  onExportSettings: ((String) -> Unit) -> Unit = {},
  onImportSettings: (String) -> Unit = {},
  onOpenScheduler: () -> Unit = {},
  onOpenAnalytics: () -> Unit = {}
) {
  val appContext = LocalContext.current.applicationContext
  val screenScope = rememberCoroutineScope()
  var showResetDialog by remember { mutableStateOf(false) }
  var showAppearanceStudio by rememberSaveable { mutableStateOf(false) }
  var pendingPickedImagePath by rememberSaveable { mutableStateOf<String?>(null) }
  var pendingPickedImageSeq by rememberSaveable { mutableLongStateOf(0L) }
  var pendingPickedImageError by rememberSaveable { mutableStateOf<String?>(null) }
  var isImportingBackgroundImage by remember { mutableStateOf(false) }
  var showNavigationStudio by remember { mutableStateOf(false) }
  var backupDialogMode by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
  var searchQuery by remember { mutableStateOf("") }
  var isSearchVisible by remember { mutableStateOf(false) }
  var activeCategory by remember { mutableStateOf<SettingsCategoryMeta?>(null) }
  var activeAnchorYPx by remember { mutableFloatStateOf(-1f) }
  val snackbarHostState = remember { SnackbarHostState() }

  // Hoisted outside the conditional Dialog so Photo Picker results survive dialog/config changes.
  val activityResultRegistryOwner = LocalActivityResultRegistryOwner.current
  val launchPhotoPickerAction: (() -> Unit)? = if (activityResultRegistryOwner != null) {
    val backgroundPhotoPickerLauncher = rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
      if (uri != null) {
        isImportingBackgroundImage = true
        pendingPickedImageError = null
        screenScope.launch {
          val savedPath = withContext(Dispatchers.IO) {
            BackgroundImageManager.copyPickerImageToAppStorage(appContext, uri)
          }
          isImportingBackgroundImage = false
          if (savedPath != null) {
            pendingPickedImagePath = savedPath
            pendingPickedImageError = null
          } else {
            pendingPickedImagePath = null
            pendingPickedImageError = "Could not import selected image. Try another photo."
          }
          pendingPickedImageSeq += 1L
        }
      }
    }
    val launchPicker: () -> Unit = {
      backgroundPhotoPickerLauncher.launch(
        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
      )
    }
    launchPicker
  } else {
    null
  }

  LaunchedEffect(statusMessage) {
    if (!statusMessage.isNullOrBlank()) {
      snackbarHostState.showSnackbar(statusMessage)
      onClearStatusMessage()
    }
  }

  val allCategories = remember { buildSettingsCategories() }
  val q = searchQuery.trim().lowercase()
  val filteredCategories = remember(allCategories, q) {
    if (q.isEmpty()) {
      allCategories
    } else {
      allCategories.filter { cat ->
        cat.title.lowercase().contains(q) ||
          cat.subtitle.lowercase().contains(q) ||
          cat.keywords.any { it.lowercase().contains(q) }
      }
    }
  }
  val primaryCategories = remember(filteredCategories) { filteredCategories.filter { it.isPrimary } }
  val secondaryCategories = remember(filteredCategories) { filteredCategories.filter { !it.isPrimary } }

  Scaffold(
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = {
      SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
          .navigationBarsPadding()
          .padding(bottom = JaasTheme.bottomNavClearance)
      )
    }
  ) { padding ->
    val bottomClearance =
      WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + JaasTheme.bottomNavClearance
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding)
        .testTag("settings_category_list"),
      contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = bottomClearance + 14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Header: Title + Search Toggle
      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 4.dp, bottom = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = stringResource(R.string.settings_title),
            style = JaasTheme.typography.screenTitle,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
          )
          PremiumGlassIconButton(
            onClick = {
              isSearchVisible = !isSearchVisible
              if (!isSearchVisible) searchQuery = ""
            },
            icon = if (isSearchVisible) Icons.Default.Close else Icons.Default.Search,
            contentDescription = if (isSearchVisible) "Close search" else "Search settings",
            selected = isSearchVisible || searchQuery.isNotBlank(),
            isSquircle = true,
            modifier = Modifier.testTag("btn_search_settings")
          )
        }
      }

      // Expandable Compact Search Bar
      item {
        AnimatedVisibility(visible = isSearchVisible || searchQuery.isNotBlank()) {
          Surface(
            shape = RoundedCornerShape(50),
            color = JaasTheme.colors.glassSurfaceElevated,
            border = BorderStroke(JaasTheme.elevation.glassBorderWidth, JaasTheme.colors.glassBorder.copy(alpha = 0.45f)),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 44.dp)
              .padding(vertical = 2.dp)
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Box(
                modifier = Modifier
                  .weight(1f)
                  .padding(vertical = 10.dp),
                contentAlignment = Alignment.CenterStart
              ) {
                if (searchQuery.isEmpty()) {
                  Text(
                    text = "Search settings",
                    style = JaasTheme.typography.body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                  )
                }
                BasicTextField(
                  value = searchQuery,
                  onValueChange = { searchQuery = it },
                  singleLine = true,
                  textStyle = JaasTheme.typography.body.copy(color = MaterialTheme.colorScheme.onSurface),
                  cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_search_input")
                )
              }
              if (searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { searchQuery = "" }
                ) {
                  Icon(
                    Icons.Default.Clear,
                    contentDescription = "Clear search",
                    modifier = Modifier.size(18.dp)
                  )
                }
              }
            }
          }
        }
      }

      if (filteredCategories.isEmpty()) {
        item {
          SettingsCard {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Text(
                text = "No matching categories",
                style = JaasTheme.typography.cardTitle,
                color = MaterialTheme.colorScheme.onSurface
              )
              TextButton(onClick = { searchQuery = "" }) {
                Text("Clear search")
              }
            }
          }
        }
      } else {
        if (primaryCategories.isNotEmpty()) {
          item {
            SettingsCard {
              primaryCategories.forEachIndexed { index, category ->
                SettingsCategoryRow(
                  category = category,
                  isSelected = activeCategory?.id == category.id,
                  onSelect = { anchorY ->
                    if (category.id == SettingsCategoryId.APPEARANCE_STUDIO) {
                      activeCategory = null
                      showAppearanceStudio = true
                    } else {
                      activeAnchorYPx = anchorY
                      activeCategory = category
                    }
                  }
                )
                if (index < primaryCategories.lastIndex) {
                  HorizontalDivider(
                    thickness = 0.75.dp,
                    color = JaasTheme.colors.track.copy(alpha = 0.45f),
                    modifier = Modifier.padding(start = 60.dp, end = 12.dp)
                  )
                }
              }
            }
          }
        }

        if (secondaryCategories.isNotEmpty()) {
          item {
            SettingsCard {
              secondaryCategories.forEachIndexed { index, category ->
                SettingsCategoryRow(
                  category = category,
                  isSelected = activeCategory?.id == category.id,
                  onSelect = { anchorY ->
                    if (category.id == SettingsCategoryId.APPEARANCE_STUDIO) {
                      activeCategory = null
                      showAppearanceStudio = true
                    } else {
                      activeAnchorYPx = anchorY
                      activeCategory = category
                    }
                  }
                )
                if (index < secondaryCategories.lastIndex) {
                  HorizontalDivider(
                    thickness = 0.75.dp,
                    color = JaasTheme.colors.track.copy(alpha = 0.45f),
                    modifier = Modifier.padding(start = 60.dp, end = 12.dp)
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  // Category Popup Menu Panel
  activeCategory?.let { category ->
    SettingsCategoryPopup(
      category = category,
      anchorCenterYPx = activeAnchorYPx,
      onDismiss = { activeCategory = null }
    ) {
      SettingsCategoryBody(
        categoryId = category.id,
        isDarkMode = isDarkMode,
        onToggleTheme = onToggleTheme,
        languageCode = languageCode,
        onSelectLanguage = onSelectLanguage,
        settings = settings,
        storageUri = storageUri,
        storageDisplayName = storageDisplayName,
        onChangeStorageLocation = onChangeStorageLocation,
        onRestoreDefaultStorage = onRestoreDefaultStorage,
        defaultDirectoryDisplay = defaultDirectoryDisplay,
        onUpdateSettings = onUpdateSettings,
        onResetSettings = onResetSettings,
        onExportSettings = { _ ->
          onExportSettings { json -> backupDialogMode = true to json }
        },
        onOpenImportDialog = { backupDialogMode = false to "" },
        onOpenResetDialog = { showResetDialog = true },
        onOpenScheduler = onOpenScheduler,
        onOpenAnalytics = onOpenAnalytics,
        onOpenAppearanceStudio = { showAppearanceStudio = true },
        onOpenNavigationStudio = { showNavigationStudio = true },
        onDismissPopup = { activeCategory = null }
      )
    }
  }

  if (showAppearanceStudio) {
    AppearanceStudioDialog(
      savedSettings = settings,
      isDarkMode = isDarkMode,
      onApply = { updated -> onUpdateSettings(updated) },
      onDismiss = { showAppearanceStudio = false },
      pickedImagePath = pendingPickedImagePath,
      pickedImageSeq = pendingPickedImageSeq,
      pickedImageError = pendingPickedImageError,
      isImportingImage = isImportingBackgroundImage,
      onPickImageRequested = {
        launchPhotoPickerAction?.invoke()
      },
      onConsumePickedImage = {
        pendingPickedImagePath = null
        pendingPickedImageError = null
        pendingPickedImageSeq = 0L
      },
      onPruneUnusedBackgrounds = { keepPath ->
        screenScope.launch(Dispatchers.IO) {
          BackgroundImageManager.pruneUnusedBackgrounds(appContext, keepPath)
        }
      }
    )
  }

  if (showNavigationStudio) {
    NavigationCustomizationDialog(
      savedSettings = settings,
      onApply = { updated -> onUpdateSettings(updated) },
      onDismiss = { showNavigationStudio = false }
    )
  }

  if (showResetDialog) {
    ResetSettingsConfirmDialog(
      onConfirm = {
        showResetDialog = false
        onResetSettings()
      },
      onDismiss = { showResetDialog = false }
    )
  }

  backupDialogMode?.let { (isExport, initialJson) ->
    SettingsBackupDialog(
      isExport = isExport,
      initialJson = initialJson,
      onImportConfirm = { pasted ->
        backupDialogMode = null
        onImportSettings(pasted)
      },
      onDismiss = { backupDialogMode = null }
    )
  }
}
