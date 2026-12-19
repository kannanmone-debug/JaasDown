package com.example.ui.navigation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.example.JaasApplication
import com.example.R
import com.example.data.settings.NavigationStudioConfig
import com.example.ui.analytics.AnalyticsScreen
import com.example.ui.analytics.AnalyticsViewModel
import com.example.ui.browser.BrowserScreen
import com.example.ui.browser.BrowserViewModel
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.downloads.DownloadsScreen
import com.example.ui.files.FilesScreen
import com.example.ui.files.FilesViewModel
import com.example.ui.main.DownloadViewModel
import com.example.ui.scheduler.DownloadScheduleViewModel
import com.example.ui.scheduler.SchedulerScreen
import com.example.ui.settings.SettingsScreen
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.example.ui.torrent.TorrentDetailsScreen
import com.example.ui.torrent.TorrentDetailsViewModel
import com.example.ui.social.SocialMediaDownloaderScreen
import com.example.ui.social.SocialMediaViewModel
import com.example.ui.theme.GlassContrastResolver
import com.example.ui.theme.JaasBackdropSlot
import com.example.ui.theme.JaasGlobalGlassBackdrop
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.LocalGlassNestingDepth
import com.example.ui.theme.LocalJaasBottomNavClearance
import com.example.ui.theme.blendColors
import com.example.ui.theme.computeGlassSurfaceAlpha
import com.example.ui.theme.glassTransparencyToOpacityFraction
import com.example.ui.theme.liquidGlassEffects
import com.example.ui.theme.recordJaasBackdrop

sealed class Screen(
  val route: String,
  @StringRes val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector
) {
  object Home : Screen("home", R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home)
  object Downloads : Screen("downloads", R.string.nav_downloads, Icons.Filled.Download, Icons.Outlined.Download)
  object Browser : Screen("browser", R.string.nav_browser, Icons.Filled.Public, Icons.Outlined.Public)
  object Files : Screen("files", R.string.nav_files, Icons.Filled.Folder, Icons.Outlined.Folder)
  object Scheduler : Screen("scheduler", R.string.nav_scheduler, Icons.Filled.Schedule, Icons.Outlined.Schedule)
  object Analytics : Screen("analytics", R.string.nav_analytics, Icons.Filled.BarChart, Icons.Outlined.BarChart)
  object SocialMedia : Screen("social_media", R.string.nav_social_media, Icons.Filled.Share, Icons.Outlined.Share)
  object Settings : Screen("settings", R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
  object TorrentDetails : Screen("torrent_details/{taskId}", R.string.nav_downloads, Icons.Filled.Hub, Icons.Outlined.Hub) {
    fun createRoute(taskId: Long): String = "torrent_details/$taskId"
  }
}

internal fun resolveScreenForRoute(route: String): Screen? = when (route) {
  Screen.Home.route -> Screen.Home
  Screen.Downloads.route -> Screen.Downloads
  Screen.Browser.route -> Screen.Browser
  Screen.Files.route -> Screen.Files
  Screen.Settings.route -> Screen.Settings
  Screen.SocialMedia.route -> Screen.SocialMedia
  else -> null
}

@Composable
fun MainAppNavGraph(
  viewModel: DownloadViewModel,
  onToggleTheme: () -> Unit,
  onChangeStorageLocation: () -> Unit = {},
  onRestoreDefaultStorage: () -> Unit = {}
) {
  val navController = rememberNavController()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val app = LocalContext.current.applicationContext as JaasApplication
  val browserViewModel: BrowserViewModel = viewModel(factory = BrowserViewModel.Factory(app))
  val filesViewModel: FilesViewModel = viewModel(factory = FilesViewModel.Factory(app))
  val scheduleViewModel: DownloadScheduleViewModel = viewModel()
  val analyticsViewModel: AnalyticsViewModel = viewModel(factory = AnalyticsViewModel.Factory(app))

  var pendingLocateId by rememberSaveable { mutableStateOf<Long?>(null) }
  val locateFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    val targetTaskId = pendingLocateId ?: viewModel.uiState.value.pendingLocateTaskId
    pendingLocateId = null
    if (targetTaskId != null) {
      viewModel.onFileLocated(targetTaskId, uri)
    } else {
      viewModel.dismissLocateFile()
    }
  }

  val navConfig = remember(state.settings.glassComponentOverridesJson) {
    NavigationStudioConfig.fromOverridesJson(state.settings.glassComponentOverridesJson)
  }
  val bottomNavItems = remember(navConfig) {
    navConfig.visibleRoutes().mapNotNull(::resolveScreenForRoute)
      .ifEmpty { listOf(Screen.Home, Screen.Settings) }
  }
  val isSocialMediaInNav = remember(bottomNavItems) {
    bottomNavItems.any { it.route == Screen.SocialMedia.route }
  }

  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route
  val showBottomNav = currentRoute != Screen.Scheduler.route &&
    currentRoute != Screen.Analytics.route &&
    (currentRoute != Screen.SocialMedia.route || isSocialMediaInNav) &&
    currentRoute?.startsWith("torrent_details") != true

  BoxWithConstraints(
    modifier = Modifier.fillMaxSize()
  ) {
    JaasGlobalGlassBackdrop(modifier = Modifier.fillMaxSize())
    val isTabletOrWide = maxWidth >= 680.dp
    val bottomNavClearance = if (showBottomNav) {
      if (isTabletOrWide) 0.dp else (navConfig.heightDp + 22f).dp
    } else 0.dp

    CompositionLocalProvider(LocalJaasBottomNavClearance provides bottomNavClearance) {
      Row(
        modifier = Modifier.fillMaxSize()
      ) {
        if (isTabletOrWide && showBottomNav) {
          FloatingGlassNavigationRail(
            items = bottomNavItems,
            currentRoute = currentRoute,
            config = navConfig,
            onSelectRoute = { route ->
              if (currentRoute != route) {
                navController.navigate(route) {
                  popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                  }
                  launchSingleTop = true
                  restoreState = true
                }
              }
            },
            modifier = Modifier
              .fillMaxHeight()
              .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 2.dp)
          )
        }

        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
        ) {
          NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            modifier = Modifier
              .fillMaxSize()
              .recordJaasBackdrop(
                slot = JaasBackdropSlot.CONTENT,
                enabled = showBottomNav && currentRoute != Screen.Browser.route
              )
          ) {
      composable(Screen.Home.route) {
        val context = LocalContext.current
        DashboardScreen(
          state = state,
          onAddClick = { viewModel.showAddDialog(true) },
          onPauseResume = { id, status -> viewModel.pauseResumeDownload(id, status) },
          onCancel = { id -> viewModel.requestCancelDownload(id) },
          onDismissDialog = { viewModel.showAddDialog(false) },
          onConfirmAdd = { url, name -> viewModel.addNewDownload(url, name) },
          onConfirmAddDetailed = { url, name, subfolder, connections, startPaused, wifiOnly, speedLimit ->
            viewModel.addNewDownload(
              url = url,
              fileName = name,
              destinationSubfolder = subfolder,
              connectionCountOverride = connections,
              startPausedOverride = startPaused,
              wifiOnlyOverride = wifiOnly,
              perDownloadSpeedLimitOverride = speedLimit
            )
          },
          onOpen = { task -> viewModel.openFile(context, task) },
          onRename = { task -> viewModel.promptRenameTask(task) },
          onShare = { task -> viewModel.shareFile(context, task) },
          onRemoveFromList = { id -> viewModel.promptRemoveFromList(id) },
          onDeleteFile = { id -> viewModel.promptDeleteFile(id) },
          onLocateFile = { task ->
            pendingLocateId = task.id
            viewModel.prepareLocateFile(task.id)
            locateFileLauncher.launch(arrayOf("*/*"))
          },
          onOpenTorrentDetails = { taskId ->
            navController.navigate(Screen.TorrentDetails.createRoute(taskId))
          },
          onOpenSocialMedia = {
            navController.navigate(Screen.SocialMedia.route)
          }
        )
      }
      composable(Screen.Downloads.route) {
        val context = LocalContext.current
        DownloadsScreen(
          state = state,
          onPauseResume = { id, status -> viewModel.pauseResumeDownload(id, status) },
          onCancel = { id -> viewModel.requestCancelDownload(id) },
          onRetry = { id -> viewModel.retryDownload(id) },
          onOpen = { task -> viewModel.openFile(context, task) },
          onRename = { task -> viewModel.promptRenameTask(task) },
          onShare = { task -> viewModel.shareFile(context, task) },
          onRemoveFromList = { id -> viewModel.promptRemoveFromList(id) },
          onDeleteFile = { id -> viewModel.promptDeleteFile(id) },
          onOpenHistory = { history -> viewModel.openHistoryFile(context, history) },
          onShareHistory = { history -> viewModel.shareHistoryFile(context, history) },
          onDeleteHistory = { history -> viewModel.promptDeleteHistory(history) },
          onToggleSelection = { id -> viewModel.toggleTaskSelection(id) },
          onSelectAll = { ids -> viewModel.selectAllTasks(ids) },
          onClearSelection = { viewModel.clearTaskSelection() },
          onBulkPause = { ids -> viewModel.bulkPause(ids) },
          onBulkResume = { ids -> viewModel.bulkResume(ids) },
          onBulkCancel = { ids -> viewModel.bulkCancel(ids) },
          onBulkRetry = { ids -> viewModel.bulkRetry(ids) },
          onBulkRemove = { ids -> viewModel.bulkRemoveFromList(ids) },
          onBulkDelete = { ids -> viewModel.bulkDeleteFiles(ids) },
          onLocateFile = { task ->
            pendingLocateId = task.id
            viewModel.prepareLocateFile(task.id)
            locateFileLauncher.launch(arrayOf("*/*"))
          },
          onOpenTorrentDetails = { taskId ->
            navController.navigate(Screen.TorrentDetails.createRoute(taskId))
          },
          onOpenSocialMedia = {
            navController.navigate(Screen.SocialMedia.route)
          }
        )
      }
      composable(Screen.Browser.route) {
        BrowserScreen(
          viewModel = browserViewModel,
          onNavigateToDownloads = {
            navController.navigate(Screen.Downloads.route) {
              popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
              }
              launchSingleTop = true
              restoreState = true
            }
          }
        )
      }
      composable(Screen.Files.route) {
        FilesScreen(viewModel = filesViewModel)
      }
      composable(Screen.Scheduler.route) {
        SchedulerScreen(
          viewModel = scheduleViewModel,
          onBack = { navController.popBackStack() }
        )
      }
      composable(Screen.Analytics.route) {
        AnalyticsScreen(
          viewModel = analyticsViewModel,
          onBack = { navController.popBackStack() }
        )
      }
      composable(Screen.Settings.route) {
        SettingsScreen(
          isDarkMode = JaasTheme.colors.isDark,
          onToggleTheme = onToggleTheme,
          languageCode = state.languageCode,
          onSelectLanguage = { code -> viewModel.setLanguage(code) },
          settings = state.settings,
          storageUri = state.settings.storageUri,
          storageDisplayName = state.settings.storageDisplayName,
          onChangeStorageLocation = onChangeStorageLocation,
          onRestoreDefaultStorage = onRestoreDefaultStorage,
          defaultDirectoryDisplay = app.downloadDirectoryFile.absolutePath,
          statusMessage = state.settingsStatusMessage,
          onClearStatusMessage = { viewModel.clearSettingsStatusMessage() },
          onUpdateSettings = { newSettings -> viewModel.updateSettings(newSettings) },
          onResetSettings = { viewModel.resetSettings() },
          onExportSettings = { onJson -> viewModel.exportSettingsJson(onJson) },
          onImportSettings = { json -> viewModel.importSettingsJson(json) },
          onOpenScheduler = { navController.navigate(Screen.Scheduler.route) },
          onOpenAnalytics = { navController.navigate(Screen.Analytics.route) }
        )
      }
      composable(
        route = Screen.TorrentDetails.route,
        arguments = listOf(navArgument("taskId") { type = NavType.LongType })
      ) { backStackEntry ->
        val taskId = backStackEntry.arguments?.getLong("taskId") ?: 0L
        val torrentViewModel: TorrentDetailsViewModel = viewModel(
          factory = TorrentDetailsViewModel.Factory(app, taskId)
        )
        TorrentDetailsScreen(
          viewModel = torrentViewModel,
          onBack = { navController.popBackStack() }
        )
      }
      composable(Screen.SocialMedia.route) {
        val socialViewModel: SocialMediaViewModel = viewModel(
          factory = SocialMediaViewModel.Factory(app)
        )
        SocialMediaDownloaderScreen(
          viewModel = socialViewModel,
          onBack = { navController.popBackStack() },
          onOpenBrowser = { url ->
            browserViewModel.updateAddressInput(url)
            browserViewModel.submitAddress(url)
            navController.navigate(Screen.Browser.route) {
              launchSingleTop = true
            }
          }
        )
      }
    }

          if (!isTabletOrWide && showBottomNav) {
            FloatingGlassOvalNavBar(
              items = bottomNavItems,
              currentRoute = currentRoute,
              config = navConfig,
              onSelectRoute = { route ->
                if (currentRoute != route) {
                  navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                      saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                  }
                }
              },
              modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp)
            )
          }
        }
      }
    }
  }

  state.pendingDuplicateAdd?.let { (dupUrl, _) ->
    AlertDialog(
      onDismissRequest = { viewModel.dismissDuplicateAdd() },
      shape = RoundedCornerShape(JaasTheme.radius.dialog),
      containerColor = JaasTheme.colors.glassSurfaceElevated,
      title = {
        Text(
          stringResource(R.string.duplicate_url_title),
          style = MaterialTheme.typography.titleLarge
        )
      },
      text = {
        Text(
          stringResource(R.string.duplicate_url_message, dupUrl),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      },
      confirmButton = {
        Button(
          onClick = { viewModel.confirmDuplicateAdd() },
          shape = RoundedCornerShape(JaasTheme.radius.button)
        ) {
          Text(stringResource(R.string.download_anyway))
        }
      },
      dismissButton = {
        TextButton(onClick = { viewModel.dismissDuplicateAdd() }) {
          Text(stringResource(R.string.cancel))
        }
      }
    )
  }

  state.pendingCancelConfirmId?.let {
    AlertDialog(
      onDismissRequest = { viewModel.dismissCancelConfirm() },
      shape = RoundedCornerShape(JaasTheme.radius.dialog),
      containerColor = JaasTheme.colors.glassSurfaceElevated,
      title = { Text("Cancel Download?", style = MaterialTheme.typography.titleLarge) },
      text = {
        Text(
          "Temporary progress for this download will be removed.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      },
      confirmButton = {
        Button(
          onClick = { viewModel.confirmCancelDownload() },
          shape = RoundedCornerShape(JaasTheme.radius.button),
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError
          )
        ) {
          Text("Remove")
        }
      },
      dismissButton = {
        TextButton(onClick = { viewModel.dismissCancelConfirm() }) {
          Text(stringResource(R.string.cancel))
        }
      }
    )
  }

  state.pendingRenameTask?.let { task ->
    var newNameInput by remember(task.id) { mutableStateOf(task.fileName) }
    var renameError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { viewModel.dismissRenameTask() },
      shape = RoundedCornerShape(JaasTheme.radius.dialog),
      containerColor = JaasTheme.colors.glassSurfaceElevated,
      title = { Text("Rename File", style = MaterialTheme.typography.titleLarge) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = newNameInput,
            onValueChange = { newNameInput = it; renameError = null },
            label = { Text("File Name") },
            singleLine = true,
            shape = RoundedCornerShape(JaasTheme.radius.buttonSmall),
            modifier = Modifier.fillMaxWidth().testTag("input_rename")
          )
          if (renameError != null) {
            Text(text = renameError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.renameTask(task.id, newNameInput) { success, err ->
              if (!success) {
                renameError = err ?: "Rename failed"
              }
            }
          },
          shape = RoundedCornerShape(JaasTheme.radius.button)
        ) {
          Text("Rename")
        }
      },
      dismissButton = {
        TextButton(onClick = { viewModel.dismissRenameTask() }) {
          Text("Cancel")
        }
      }
    )
  }

  state.pendingRemoveListId?.let {
    AlertDialog(
      onDismissRequest = { viewModel.dismissRemoveFromList() },
      shape = RoundedCornerShape(JaasTheme.radius.dialog),
      containerColor = JaasTheme.colors.glassSurfaceElevated,
      title = { Text("Remove from Downloads List?", style = MaterialTheme.typography.titleLarge) },
      text = {
        Text(
          "Keeps the downloaded file on your device.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      },
      confirmButton = {
        Button(
          onClick = { viewModel.confirmRemoveFromList() },
          shape = RoundedCornerShape(JaasTheme.radius.button)
        ) {
          Text("Remove")
        }
      },
      dismissButton = {
        TextButton(onClick = { viewModel.dismissRemoveFromList() }) {
          Text("Cancel")
        }
      }
    )
  }

  state.pendingDeleteFileId?.let { id ->
    val taskToDelete = state.allDownloads.find { it.id == id }
    AlertDialog(
      onDismissRequest = { viewModel.dismissDeleteFile() },
      shape = RoundedCornerShape(JaasTheme.radius.dialog),
      containerColor = JaasTheme.colors.glassSurfaceElevated,
      title = { Text("Delete File Permanently?", style = MaterialTheme.typography.titleLarge) },
      text = {
        Text(
          "This will permanently delete '${taskToDelete?.fileName ?: "this file"}' from your device.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      },
      confirmButton = {
        Button(
          onClick = { viewModel.confirmDeleteFile() },
          shape = RoundedCornerShape(JaasTheme.radius.button),
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError
          )
        ) {
          Text("Delete")
        }
      },
      dismissButton = {
        TextButton(onClick = { viewModel.dismissDeleteFile() }) {
          Text("Cancel")
        }
      }
    )
  }

  state.pendingDeleteHistory?.let { history ->
    var deleteFileChecked by remember { mutableStateOf(false) }
    AlertDialog(
      onDismissRequest = { viewModel.dismissDeleteHistory() },
      shape = RoundedCornerShape(JaasTheme.radius.dialog),
      containerColor = JaasTheme.colors.glassSurfaceElevated,
      title = { Text("Remove from History?", style = MaterialTheme.typography.titleLarge) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(
            text = "Remove '${history.fileName}' from download history?",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            Checkbox(
              checked = deleteFileChecked,
              onCheckedChange = { deleteFileChecked = it }
            )
            Text(
              text = "Also delete file from device storage",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { viewModel.confirmDeleteHistory(deleteFileChecked) },
          shape = RoundedCornerShape(JaasTheme.radius.button),
          colors = ButtonDefaults.buttonColors(
            containerColor = if (deleteFileChecked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            contentColor = if (deleteFileChecked) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
          )
        ) {
          Text(if (deleteFileChecked) "Delete File & History" else "Remove History")
        }
      },
      dismissButton = {
        TextButton(onClick = { viewModel.dismissDeleteHistory() }) {
          Text("Cancel")
        }
      }
    )
  }

  state.pendingTorrentPreview?.let { preview ->
    TorrentPreviewDialog(
      preview = preview,
      onConfirm = { indices, subfolder, name -> viewModel.confirmTorrentPreviewDownload(indices, subfolder, name) },
      onDismiss = { viewModel.dismissTorrentPreview() }
    )
  }

  state.pendingMagnetPreview?.let { preview ->
    MagnetPreviewDialog(
      preview = preview,
      onConfirm = { subfolder, name -> viewModel.confirmMagnetPreviewDownload(subfolder, name) },
      onDismiss = { viewModel.dismissMagnetPreview() }
    )
  }
}

@Composable
private fun TorrentPreviewDialog(
  preview: com.example.ui.main.PendingTorrentPreview,
  onConfirm: (selectedIndices: Set<Int>, destinationSubfolder: String, customName: String) -> Unit,
  onDismiss: () -> Unit
) {
  var customName by remember { mutableStateOf(preview.info.name) }
  var subfolder by remember { mutableStateOf("") }
  val selectedIndices = remember { mutableStateOf(preview.info.files.map { it.fileIndex }.toSet()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = { Text("Torrent Preview", style = MaterialTheme.typography.titleLarge) },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 400.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        OutlinedTextField(
          value = customName,
          onValueChange = { customName = it },
          label = { Text("Torrent Name") },
          singleLine = true,
          shape = RoundedCornerShape(JaasTheme.radius.buttonSmall),
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = subfolder,
          onValueChange = { subfolder = it },
          label = { Text("Destination Subfolder (optional)") },
          singleLine = true,
          shape = RoundedCornerShape(JaasTheme.radius.buttonSmall),
          modifier = Modifier.fillMaxWidth()
        )
        Text(
          text = "Total Size: ${formatBytes(preview.info.totalSize)} · Files: ${preview.info.files.size} · Pieces: ${preview.info.numPieces}",
          style = JaasTheme.typography.secondary,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
          text = "Select Files to Download:",
          style = JaasTheme.typography.cardTitle,
          color = MaterialTheme.colorScheme.onSurface
        )
        preview.info.files.forEach { file ->
          val isSelected = file.fileIndex in selectedIndices.value
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                val current = selectedIndices.value
                selectedIndices.value = if (isSelected) current - file.fileIndex else current + file.fileIndex
              }
              .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Checkbox(
              checked = isSelected,
              onCheckedChange = { checked ->
                val current = selectedIndices.value
                selectedIndices.value = if (checked) current + file.fileIndex else current - file.fileIndex
              }
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = file.relativePath,
                style = JaasTheme.typography.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Text(
                text = formatBytes(file.sizeBytes),
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(selectedIndices.value, subfolder, customName) },
        shape = RoundedCornerShape(JaasTheme.radius.button)
      ) {
        Text("Start Download")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}

@Composable
private fun MagnetPreviewDialog(
  preview: com.example.ui.main.PendingMagnetPreview,
  onConfirm: (destinationSubfolder: String, customName: String) -> Unit,
  onDismiss: () -> Unit
) {
  var customName by remember { mutableStateOf(preview.info.displayName) }
  var subfolder by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = { Text("Magnet Link Preview", style = MaterialTheme.typography.titleLarge) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        OutlinedTextField(
          value = customName,
          onValueChange = { customName = it },
          label = { Text("Download Name") },
          singleLine = true,
          shape = RoundedCornerShape(JaasTheme.radius.buttonSmall),
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = subfolder,
          onValueChange = { subfolder = it },
          label = { Text("Destination Subfolder (optional)") },
          singleLine = true,
          shape = RoundedCornerShape(JaasTheme.radius.buttonSmall),
          modifier = Modifier.fillMaxWidth()
        )
        Text(
          text = "InfoHash: ${preview.info.infoHash}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
          text = "Metadata will be fetched once download starts.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.primary
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(subfolder, customName) },
        shape = RoundedCornerShape(JaasTheme.radius.button)
      ) {
        Text("Start Download")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}

@Composable
internal fun FloatingGlassOvalNavBar(
  items: List<Screen>,
  currentRoute: String?,
  onSelectRoute: (String) -> Unit,
  modifier: Modifier = Modifier,
  config: NavigationStudioConfig = NavigationStudioConfig()
) {
  val safeConfig = remember(config) { config.sanitize() }
  val navColors = JaasTheme.colors
  val glassTextColors = JaasTheme.glassTextColors
  val nestingDepth = LocalGlassNestingDepth.current
  val primaryColor = navColors.navActiveColor ?: MaterialTheme.colorScheme.primary
  val ovalShape = RoundedCornerShape(safeConfig.cornerRadiusDp.dp)

  val opacityFraction = glassTransparencyToOpacityFraction(navColors.glassTransparency)
  val rawEngineAlpha = computeGlassSurfaceAlpha(
    opacityFraction = opacityFraction,
    isDark = navColors.isDark,
    elevated = true
  )
  val baseAlpha = (rawEngineAlpha * if (navColors.isDark) 0.62f else 0.84f)
    .coerceIn(if (navColors.isDark) 0.34f else 0.38f, if (navColors.isDark) 0.72f else 0.84f)
  val tintRatio = if (navColors.isDark) {
    (0.10f + navColors.backgroundTintIntensity * 0.16f).coerceIn(0.08f, 0.28f)
  } else {
    (0.06f + navColors.backgroundTintIntensity * 0.14f).coerceIn(0.06f, 0.22f)
  }
  val glassBase = blendColors(
    if (navColors.isDark) Color(0xFF06030C) else Color.White,
    primaryColor,
    tintRatio
  )
  val effectiveNavSurface = GlassContrastResolver.compositeOver(
    glassBase.copy(alpha = baseAlpha),
    MaterialTheme.colorScheme.background
  )
  val resolvedSelectedColor = GlassContrastResolver.resolveAccentForBackdrop(
    accent = primaryColor,
    background = effectiveNavSurface,
    minRatio = 4.5f
  )
  val resolvedUnselectedColor = GlassContrastResolver.ensureWcagContrast(
    candidate = glassTextColors.navUnselected,
    background = effectiveNavSurface,
    minRatio = 4.5f
  )

  val glassFillBrush = Brush.verticalGradient(
    colors = listOf(
      glassBase.copy(alpha = (baseAlpha + 0.10f).coerceAtMost(0.78f)),
      glassBase.copy(alpha = (baseAlpha - 0.04f).coerceAtLeast(0.28f)),
      blendColors(glassBase, primaryColor, if (navColors.isDark) 0.16f else 0.04f)
        .copy(alpha = (baseAlpha + 0.04f).coerceAtMost(0.76f))
    )
  )
  val borderBrush = Brush.linearGradient(
    colors = listOf(
      if (navColors.isDark) {
        Color.White.copy(alpha = (0.34f + navColors.glassBorderIntensity * 0.24f).coerceIn(0.26f, 0.56f))
      } else {
        Color.White.copy(alpha = (0.64f + navColors.glassBorderIntensity * 0.24f).coerceIn(0.45f, 0.85f))
      },
      primaryColor.copy(alpha = (0.36f + navColors.glassBorderIntensity * 0.34f).coerceIn(0.24f, 0.68f)),
      navColors.accentSecondary.copy(alpha = (0.20f + navColors.glassBorderIntensity * 0.24f).coerceIn(0.14f, 0.46f))
    )
  )

  val blurRadius = (navColors.backgroundBlur * 0.90f).coerceIn(0f, 22f).dp

  Box(
    modifier = modifier
      .fillMaxWidth()
      .testTag("floating_nav_container"),
    contentAlignment = Alignment.Center
  ) {
    val capsuleHeight = safeConfig.heightDp.dp
    Box(
      modifier = Modifier
        .widthIn(max = 520.dp)
        .fillMaxWidth(safeConfig.widthFraction)
        .heightIn(min = capsuleHeight)
        .shadow(
          elevation = if (navColors.isDark) 8.dp else 5.dp,
          shape = ovalShape,
          ambientColor = Color.Black.copy(alpha = if (navColors.isDark) 0.55f else 0.08f),
          spotColor = primaryColor.copy(alpha = if (navColors.isDark) 0.34f else 0.12f),
          clip = false
        )
        .clip(ovalShape)
        .border(width = if (navColors.isDark) 0.9.dp else 0.75.dp, brush = borderBrush, shape = ovalShape)
        .testTag("floating_nav_capsule")
    ) {
      Box(
        modifier = Modifier
          .matchParentSize()
          .liquidGlassEffects(
            shape = ovalShape,
            accentColor = primaryColor,
            isDark = navColors.isDark,
            enableBackdrop = true,
            backdropSlot = JaasBackdropSlot.CONTENT,
            blurRadiusDp = blurRadius,
            glowAlpha = if (navColors.isDark) 0.18f else 0.06f,
            specularIntensity = if (navColors.isDark) 0.28f else 0.24f,
            nestingDepth = nestingDepth
          )
          .background(brush = glassFillBrush)
      )

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = capsuleHeight)
          .padding(
            horizontal = safeConfig.horizontalPaddingDp.dp,
            vertical = safeConfig.verticalPaddingDp.dp
          ),
        horizontalArrangement = Arrangement.spacedBy(safeConfig.itemSpacingDp.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        items.forEach { screen ->
          val label = stringResource(screen.labelRes)
          val selected = currentRoute == screen.route

          val pillColor by animateColorAsState(
            targetValue = if (selected) {
              primaryColor.copy(alpha = if (navColors.isDark) 0.26f else 0.14f)
            } else {
              Color.Transparent
            },
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "navPill"
          )
          val pillBorderColor by animateColorAsState(
            targetValue = if (selected) {
              if (navColors.isDark) primaryColor.copy(alpha = 0.42f) else primaryColor.copy(alpha = 0.22f)
            } else {
              Color.Transparent
            },
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "navPillBorder"
          )
          val itemColor by animateColorAsState(
            targetValue = if (selected) resolvedSelectedColor else resolvedUnselectedColor,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "navContent"
          )
          val interactionSource = remember { MutableInteractionSource() }

          Box(
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .clip(ovalShape)
              .background(pillColor)
              .border(width = 0.75.dp, color = pillBorderColor, shape = ovalShape)
              .semantics {
                role = Role.Tab
                this.selected = selected
              }
              .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = primaryColor),
                onClick = { onSelectRoute(screen.route) }
              )
              .testTag("nav_item_${screen.route}"),
            contentAlignment = Alignment.Center
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center
            ) {
              Icon(
                imageVector = if (selected) screen.selectedIcon else screen.unselectedIcon,
                contentDescription = label,
                tint = itemColor,
                modifier = Modifier.size(safeConfig.iconSizeDp.dp)
              )
              Spacer(modifier = Modifier.height(if (safeConfig.heightDp <= 52f) 1.dp else 2.dp))
              Text(
                text = label,
                style = JaasTheme.typography.navLabel.copy(fontSize = safeConfig.labelSizeSp.sp),
                color = itemColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun FloatingGlassNavigationRail(
  items: List<Screen>,
  currentRoute: String?,
  onSelectRoute: (String) -> Unit,
  modifier: Modifier = Modifier,
  config: NavigationStudioConfig = NavigationStudioConfig()
) {
  val safeConfig = remember(config) { config.sanitize() }
  val navColors = JaasTheme.colors
  val glassTextColors = JaasTheme.glassTextColors
  val nestingDepth = LocalGlassNestingDepth.current
  val primaryColor = navColors.navActiveColor ?: MaterialTheme.colorScheme.primary
  val railShape = RoundedCornerShape(safeConfig.cornerRadiusDp.coerceAtMost(28f).dp)

  val opacityFraction = glassTransparencyToOpacityFraction(navColors.glassTransparency)
  val rawEngineAlpha = computeGlassSurfaceAlpha(
    opacityFraction = opacityFraction,
    isDark = navColors.isDark,
    elevated = true
  )
  val baseAlpha = (rawEngineAlpha * if (navColors.isDark) 0.62f else 0.84f)
    .coerceIn(if (navColors.isDark) 0.34f else 0.38f, if (navColors.isDark) 0.72f else 0.84f)
  val tintRatio = if (navColors.isDark) {
    (0.10f + navColors.backgroundTintIntensity * 0.16f).coerceIn(0.08f, 0.28f)
  } else {
    (0.06f + navColors.backgroundTintIntensity * 0.14f).coerceIn(0.06f, 0.22f)
  }
  val glassBase = blendColors(
    if (navColors.isDark) Color(0xFF06030C) else Color.White,
    primaryColor,
    tintRatio
  )
  val effectiveNavSurface = GlassContrastResolver.compositeOver(
    glassBase.copy(alpha = baseAlpha),
    MaterialTheme.colorScheme.background
  )
  val resolvedSelectedColor = GlassContrastResolver.resolveAccentForBackdrop(
    accent = primaryColor,
    background = effectiveNavSurface,
    minRatio = 4.5f
  )
  val resolvedUnselectedColor = GlassContrastResolver.ensureWcagContrast(
    candidate = glassTextColors.navUnselected,
    background = effectiveNavSurface,
    minRatio = 4.5f
  )

  val glassFillBrush = Brush.verticalGradient(
    colors = listOf(
      glassBase.copy(alpha = (baseAlpha + 0.10f).coerceAtMost(0.78f)),
      glassBase.copy(alpha = (baseAlpha - 0.04f).coerceAtLeast(0.28f)),
      blendColors(glassBase, primaryColor, if (navColors.isDark) 0.16f else 0.04f)
        .copy(alpha = (baseAlpha + 0.04f).coerceAtMost(0.76f))
    )
  )
  val borderBrush = Brush.linearGradient(
    colors = listOf(
      if (navColors.isDark) {
        Color.White.copy(alpha = (0.34f + navColors.glassBorderIntensity * 0.24f).coerceIn(0.26f, 0.56f))
      } else {
        Color.White.copy(alpha = (0.64f + navColors.glassBorderIntensity * 0.24f).coerceIn(0.45f, 0.85f))
      },
      primaryColor.copy(alpha = (0.36f + navColors.glassBorderIntensity * 0.34f).coerceIn(0.24f, 0.68f)),
      navColors.accentSecondary.copy(alpha = (0.20f + navColors.glassBorderIntensity * 0.24f).coerceIn(0.14f, 0.46f))
    )
  )

  val blurRadius = (navColors.backgroundBlur * 0.90f).coerceIn(0f, 22f).dp

  Box(
    modifier = modifier
      .width(74.dp)
      .fillMaxHeight()
      .testTag("floating_rail_container"),
    contentAlignment = Alignment.Center
  ) {
    Box(
      modifier = Modifier
        .width(66.dp)
        .fillMaxHeight()
        .shadow(
          elevation = if (navColors.isDark) 8.dp else 5.dp,
          shape = railShape,
          ambientColor = Color.Black.copy(alpha = if (navColors.isDark) 0.55f else 0.08f),
          spotColor = primaryColor.copy(alpha = if (navColors.isDark) 0.34f else 0.12f),
          clip = false
        )
        .clip(railShape)
        .border(width = if (navColors.isDark) 0.9.dp else 0.75.dp, brush = borderBrush, shape = railShape)
        .testTag("floating_rail_capsule")
    ) {
      Box(
        modifier = Modifier
          .matchParentSize()
          .liquidGlassEffects(
            shape = railShape,
            accentColor = primaryColor,
            isDark = navColors.isDark,
            enableBackdrop = true,
            backdropSlot = JaasBackdropSlot.CONTENT,
            blurRadiusDp = blurRadius,
            glowAlpha = if (navColors.isDark) 0.18f else 0.06f,
            specularIntensity = if (navColors.isDark) 0.28f else 0.24f,
            nestingDepth = nestingDepth
          )
          .background(brush = glassFillBrush)
      )

      Column(
        modifier = Modifier
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(
            vertical = (safeConfig.verticalPaddingDp + 6f).dp,
            horizontal = (safeConfig.horizontalPaddingDp * 0.65f).coerceIn(2f, 8f).dp
          ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy((safeConfig.itemSpacingDp + 4f).dp, Alignment.CenterVertically)
      ) {
        items.forEach { screen ->
          val label = stringResource(screen.labelRes)
          val selected = currentRoute == screen.route

          val pillColor by animateColorAsState(
            targetValue = if (selected) {
              primaryColor.copy(alpha = if (navColors.isDark) 0.26f else 0.14f)
            } else {
              Color.Transparent
            },
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "railPill"
          )
          val pillBorderColor by animateColorAsState(
            targetValue = if (selected) {
              if (navColors.isDark) primaryColor.copy(alpha = 0.42f) else primaryColor.copy(alpha = 0.22f)
            } else {
              Color.Transparent
            },
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "railPillBorder"
          )
          val itemColor by animateColorAsState(
            targetValue = if (selected) resolvedSelectedColor else resolvedUnselectedColor,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "railContent"
          )
          val interactionSource = remember { MutableInteractionSource() }

          Box(
            modifier = Modifier
              .width(58.dp)
              .height(52.dp)
              .clip(RoundedCornerShape(16.dp))
              .background(pillColor)
              .border(width = 0.75.dp, color = pillBorderColor, shape = RoundedCornerShape(16.dp))
              .semantics {
                role = Role.Tab
                this.selected = selected
              }
              .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = primaryColor),
                onClick = { onSelectRoute(screen.route) }
              )
              .testTag("rail_item_${screen.route}"),
            contentAlignment = Alignment.Center
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center,
              modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp)
            ) {
              Icon(
                imageVector = if (selected) screen.selectedIcon else screen.unselectedIcon,
                contentDescription = label,
                tint = itemColor,
                modifier = Modifier.size(safeConfig.iconSizeDp.dp)
              )
              Spacer(modifier = Modifier.height(if (safeConfig.heightDp <= 52f) 1.dp else 2.dp))
              Text(
                text = label,
                style = JaasTheme.typography.navLabel.copy(fontSize = safeConfig.labelSizeSp.sp),
                color = itemColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
        }
      }
    }
  }
}

private fun formatBytes(bytes: Long): String {
  if (bytes < 1024) return "$bytes B"
  val kb = bytes / 1024.0
  if (kb < 1024) return String.format("%.1f KB", kb)
  val mb = kb / 1024.0
  if (mb < 1024) return String.format("%.1f MB", mb)
  val gb = mb / 1024.0
  return String.format("%.2f GB", gb)
}
