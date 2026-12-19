package com.example.ui.files

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.files.FileCategorizer
import com.example.files.FileCategory
import com.example.files.FileSortField
import com.example.files.ManagedFileItem
import com.example.files.SortOrder
import com.example.files.StorageSummary
import com.example.ui.components.ExpressiveChip
import com.example.ui.components.ExpressiveLinearProgressBar
import com.example.ui.components.PremiumButtonStyle
import com.example.ui.components.PremiumGlassButton
import com.example.ui.components.PremiumGlassCard
import com.example.ui.components.PremiumGlassIconButton
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.liquidGlassSurfaceDecoration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
  viewModel: FilesViewModel
) {
  val context = LocalContext.current
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  var showSortMenu by remember { mutableStateOf(false) }
  var isSearchVisible by remember { mutableStateOf(false) }

  val colors = JaasTheme.colors
  val spacing = JaasTheme.spacing
  val radius = JaasTheme.radius
  val elevation = JaasTheme.elevation

  val safLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree()
  ) { uri ->
    viewModel.onSafFolderGranted(uri)
  }

  LaunchedEffect(state.statusMessage) {
    val msg = state.statusMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
    viewModel.clearStatusMessage()
  }

  fun launchOpenItem(item: ManagedFileItem) {
    val intent = viewModel.buildOpenIntent(item)
    if (intent == null) {
      viewModel.showStatusMessage("Cannot open '${item.name}'")
      return
    }
    try {
      context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
      viewModel.showStatusMessage("No app found to open ${item.extension.ifEmpty { "this" }} files")
    } catch (_: SecurityException) {
      viewModel.showStatusMessage("Permission denied opening '${item.name}'")
    }
  }

  fun launchShareItems(items: List<ManagedFileItem>) {
    val shareIntent = viewModel.buildShareIntent(items)
    if (shareIntent == null) {
      viewModel.showStatusMessage("Unable to prepare shareable URI")
      return
    }
    try {
      context.startActivity(Intent.createChooser(shareIntent, "Share ${items.size} file(s)"))
    } catch (_: Exception) {
      viewModel.showStatusMessage("No compatible sharing app available")
    }
  }

  val isSelectionMode = state.isSelectionMode
  val visibleIds = remember(state.visibleFiles) { state.visibleFiles.map { it.id } }
  val allVisibleSelected = visibleIds.isNotEmpty() && visibleIds.all { it in state.selectedIds }

  Scaffold(
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(snackbarHostState) }
  ) { padding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding),
      contentAlignment = Alignment.TopCenter
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 760.dp)
      ) {
        if (isSelectionMode) {
          // Liquid Glass Multi-Select Header Bar
          Surface(
            color = colors.glassSurfaceElevated,
            border = BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.45f)),
            shadowElevation = elevation.none,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("files_selection_header")
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = spacing.sm, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                modifier = Modifier.weight(1f)
              ) {
                PremiumGlassIconButton(
                  onClick = { viewModel.deselectAll() },
                  icon = Icons.Default.Close,
                  contentDescription = "Deselect all",
                  modifier = Modifier.testTag("files_deselect_all_button")
                )
                Text(
                  text = "${state.selectedIds.size} selected",
                  style = JaasTheme.typography.sectionHeading,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1
                )
              }

              PremiumGlassButton(
                text = if (allVisibleSelected) "Deselect all" else "Select all",
                leadingIcon = if (allVisibleSelected) Icons.Default.RemoveDone else Icons.Default.DoneAll,
                style = PremiumButtonStyle.Glass,
                onClick = {
                  if (allVisibleSelected) viewModel.deselectAll() else viewModel.selectAll()
                },
                modifier = Modifier.testTag("files_select_all_button")
              )
            }
          }
        } else {
          // Header: "Files" title + Action buttons
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .statusBarsPadding()
              .padding(
                start = spacing.screenHorizontal,
                end = spacing.xs,
                top = spacing.xs,
                bottom = 2.dp
              ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "Files",
              style = JaasTheme.typography.screenTitle,
              color = MaterialTheme.colorScheme.onBackground,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f)
            )

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
              PremiumGlassIconButton(
                onClick = { viewModel.setShowCreateFolderDialog(true) },
                icon = Icons.Default.CreateNewFolder,
                contentDescription = "Create folder",
                isSquircle = true,
                modifier = Modifier.testTag("files_create_folder_button")
              )
              PremiumGlassIconButton(
                onClick = { viewModel.toggleGridView() },
                icon = if (state.isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                contentDescription = if (state.isGridView) "Switch to list view" else "Switch to grid view",
                selected = state.isGridView,
                isSquircle = true,
                modifier = Modifier.testTag("files_toggle_view_button")
              )
              Box {
                PremiumGlassIconButton(
                  onClick = { showSortMenu = true },
                  icon = Icons.AutoMirrored.Filled.Sort,
                  contentDescription = "Sort options",
                  selected = state.sortField != FileSortField.DATE || state.sortOrder != SortOrder.DESCENDING,
                  isSquircle = true,
                  modifier = Modifier.testTag("files_sort_menu_button")
                )
                DropdownMenu(
                  expanded = showSortMenu,
                  onDismissRequest = { showSortMenu = false },
                  containerColor = JaasTheme.colors.glassSurfaceElevated
                ) {
                  FileSortField.entries.forEach { field ->
                    DropdownMenuItem(
                      text = { Text("Sort by ${field.label}") },
                      leadingIcon = {
                        if (state.sortField == field) {
                          Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                      },
                      onClick = {
                        viewModel.setSort(field)
                        showSortMenu = false
                      }
                    )
                  }
                  HorizontalDivider()
                  DropdownMenuItem(
                    text = {
                      Text(if (state.sortOrder == SortOrder.ASCENDING) "Order: Ascending" else "Order: Descending")
                    },
                    leadingIcon = {
                      Icon(
                        imageVector = if (state.sortOrder == SortOrder.ASCENDING) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                        contentDescription = null
                      )
                    },
                    onClick = {
                      viewModel.toggleSortOrder()
                      showSortMenu = false
                    }
                  )
                }
              }
              PremiumGlassIconButton(
                onClick = {
                  isSearchVisible = !isSearchVisible
                  if (!isSearchVisible) viewModel.updateSearchQuery("")
                },
                icon = if (isSearchVisible) Icons.Default.Close else Icons.Default.Search,
                contentDescription = if (isSearchVisible) "Close search" else "Search files",
                selected = isSearchVisible || state.searchQuery.isNotBlank(),
                isSquircle = true,
                modifier = Modifier.testTag("files_search_toggle_button")
              )
            }
          }
        }

        // Expandable Compact Search Pill
        AnimatedVisibility(visible = (isSearchVisible || state.searchQuery.isNotBlank()) && !isSelectionMode) {
          Surface(
            shape = RoundedCornerShape(50),
            color = colors.glassSurfaceElevated,
            border = BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.45f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = spacing.screenHorizontal, vertical = 4.dp)
              .heightIn(min = 44.dp)
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(
                imageVector = Icons.Default.Search,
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
                if (state.searchQuery.isEmpty()) {
                  Text(
                    text = "Search name or .ext",
                    style = JaasTheme.typography.body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                  )
                }
                BasicTextField(
                  value = state.searchQuery,
                  onValueChange = { viewModel.updateSearchQuery(it) },
                  singleLine = true,
                  textStyle = JaasTheme.typography.body.copy(color = MaterialTheme.colorScheme.onSurface),
                  cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("files_search_input")
                )
              }
              if (state.searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { viewModel.updateSearchQuery("") },
                  modifier = Modifier.size(48.dp)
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

        // Storage Overview & Actions Card
        state.storageSummary?.let { summary ->
          StorageSummaryCard(
            summary = summary,
            safFolderCount = state.safTreeUris.size,
            isScanningDuplicates = state.isScanningDuplicates,
            onGrantSafFolder = { safLauncher.launch(null) },
            onScanDuplicates = { viewModel.scanForDuplicates() }
          )
        }

        // Category Chips Row
        LazyRow(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("files_category_row"),
          contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = 2.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          items(FileCategory.entries, key = { it.name }) { category ->
            val count = state.storageSummary?.categoryCounts?.get(category) ?: 0
            val selected = state.selectedCategory == category
            ExpressiveChip(
              selected = selected,
              label = "${category.label} ($count)",
              leadingIcon = categoryIcon(category),
              onClick = { viewModel.selectCategory(category) },
              modifier = Modifier.testTag("files_category_${category.name.lowercase()}")
            )
          }
        }

        // Main File List / Grid / Loading / Empty
        when {
          state.isLoading && state.visibleFiles.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator()
            }
          }
          state.visibleFiles.isEmpty() -> {
            EmptyFilesView(
              hasSearchOrFilter = state.searchQuery.isNotBlank() || state.selectedCategory != FileCategory.ALL,
              onGrantSafFolder = { safLauncher.launch(null) },
              onResetFilters = {
                viewModel.selectCategory(FileCategory.ALL)
                viewModel.updateSearchQuery("")
              }
            )
          }
          state.isGridView -> {
            val bottomBarClearance =
              WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + JaasTheme.bottomNavClearance
            LazyVerticalGrid(
              columns = GridCells.Adaptive(minSize = 156.dp),
              contentPadding = PaddingValues(
                start = spacing.screenHorizontal,
                end = spacing.screenHorizontal,
                top = spacing.xs,
                bottom = bottomBarClearance + if (isSelectionMode) 96.dp else 28.dp
              ),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier
                .fillMaxSize()
                .testTag("files_grid_list")
            ) {
              items(state.visibleFiles, key = { it.id }) { item ->
                val isSelected = item.id in state.selectedIds
                FileGridCard(
                  item = item,
                  isSelected = isSelected,
                  isSelectionMode = isSelectionMode,
                  onTap = {
                    if (state.isSelectionMode) viewModel.toggleSelection(item.id) else launchOpenItem(item)
                  },
                  onLongPress = { viewModel.toggleSelection(item.id) },
                  onAction = { action ->
                    handleItemAction(
                      action = action,
                      item = item,
                      viewModel = viewModel,
                      onOpen = ::launchOpenItem,
                      onShare = { launchShareItems(listOf(it)) }
                    )
                  }
                )
              }
              if (state.hasMorePages) {
                item {
                  Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    PremiumGlassButton(
                      text = "Load more (${state.totalFilteredCount - state.visibleFiles.size} remaining)",
                      style = PremiumButtonStyle.Glass,
                      onClick = { viewModel.loadMore() },
                      modifier = Modifier.fillMaxWidth()
                    )
                  }
                }
              }
            }
          }
          else -> {
            val bottomBarClearance =
              WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + JaasTheme.bottomNavClearance
            LazyColumn(
              contentPadding = PaddingValues(
                start = spacing.screenHorizontal,
                end = spacing.screenHorizontal,
                top = spacing.xs,
                bottom = bottomBarClearance + if (isSelectionMode) 96.dp else 28.dp
              ),
              verticalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier
                .fillMaxSize()
                .testTag("files_vertical_list")
            ) {
              items(state.visibleFiles, key = { it.id }) { item ->
                val isSelected = item.id in state.selectedIds
                FileListRow(
                  item = item,
                  isSelected = isSelected,
                  isSelectionMode = isSelectionMode,
                  onTap = {
                    if (state.isSelectionMode) viewModel.toggleSelection(item.id) else launchOpenItem(item)
                  },
                  onLongPress = { viewModel.toggleSelection(item.id) },
                  onAction = { action ->
                    handleItemAction(
                      action = action,
                      item = item,
                      viewModel = viewModel,
                      onOpen = ::launchOpenItem,
                      onShare = { launchShareItems(listOf(it)) }
                    )
                  }
                )
              }
              if (state.hasMorePages) {
                item {
                  Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    PremiumGlassButton(
                      text = "Load more (${state.totalFilteredCount - state.visibleFiles.size} remaining)",
                      style = PremiumButtonStyle.Glass,
                      onClick = { viewModel.loadMore() },
                      modifier = Modifier.fillMaxWidth()
                    )
                  }
                }
              }
            }
          }
        }
      }

      // Contextual Floating Bulk Action Bar
      AnimatedVisibility(
        visible = isSelectionMode,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .windowInsetsPadding(WindowInsets.navigationBars)
          .padding(
            start = spacing.screenHorizontal,
            end = spacing.screenHorizontal,
            top = spacing.md,
            bottom = JaasTheme.bottomNavClearance + spacing.xs
          )
      ) {
        ContextualBulkActionBar(
          selectedItems = state.selectedItems,
          selectedIds = state.selectedIds.toList(),
          onShare = { launchShareItems(state.selectedItems) },
          onMove = { viewModel.requestMoveOrCopy(state.selectedItems, isMove = true) },
          onCopy = { viewModel.requestMoveOrCopy(state.selectedItems, isMove = false) },
          onBulkRename = { viewModel.requestBulkRename() },
          onDelete = { viewModel.requestDelete(state.selectedItems) }
        )
      }
    }
  }

  // Dialogs
  state.detailItem?.let { item ->
    FileDetailsDialog(
      item = item,
      sha256 = state.detailSha256,
      isComputingHash = state.isComputingHash,
      onDismiss = { viewModel.dismissFileDetails() }
    )
  }

  state.renameTarget?.let { target ->
    RenameFileDialog(
      item = target,
      onDismiss = { viewModel.dismissRename() },
      onConfirm = { viewModel.confirmRename(it) }
    )
  }

  if (state.bulkRenameTargets.isNotEmpty()) {
    BulkRenameDialog(
      count = state.bulkRenameTargets.size,
      onDismiss = { viewModel.dismissBulkRename() },
      onConfirm = { viewModel.confirmBulkRename(it) }
    )
  }

  if (state.pendingDeleteItems.isNotEmpty()) {
    DeleteConfirmationDialog(
      items = state.pendingDeleteItems,
      onDismiss = { viewModel.dismissDeleteConfirmation() },
      onConfirm = { viewModel.confirmDelete() }
    )
  }

  if (state.showCreateFolderDialog) {
    CreateFolderDialog(
      onDismiss = { viewModel.setShowCreateFolderDialog(false) },
      onConfirm = { viewModel.createFolder(it) }
    )
  }

  state.moveCopyRequest?.let { req ->
    MoveCopyDestinationDialog(
      request = req,
      subfolders = state.subfolders,
      safTreeUris = state.safTreeUris,
      onDismiss = { viewModel.dismissMoveOrCopy() },
      onChooseLocalDir = { dir -> viewModel.confirmMoveOrCopy(targetLocalDir = dir) },
      onChooseSafUri = { uri -> viewModel.confirmMoveOrCopy(targetSafUri = uri) }
    )
  }

  if (state.showDuplicatesDialog) {
    DuplicateFilesDialog(
      groups = state.duplicateGroups,
      onDismiss = { viewModel.dismissDuplicatesDialog() },
      onRequestDeleteDuplicates = { chosen ->
        viewModel.requestDelete(chosen)
      }
    )
  }

  state.permissionGuidanceMessage?.let { msg ->
    PermissionGuidanceDialog(
      message = msg,
      onDismiss = { viewModel.dismissPermissionGuidance() },
      onGrantSafAccess = { safLauncher.launch(null) }
    )
  }
}

private enum class FileItemAction {
  OPEN, SHARE, DETAILS, RENAME, COPY, MOVE, DELETE
}

private fun handleItemAction(
  action: FileItemAction,
  item: ManagedFileItem,
  viewModel: FilesViewModel,
  onOpen: (ManagedFileItem) -> Unit,
  onShare: (ManagedFileItem) -> Unit
) {
  when (action) {
    FileItemAction.OPEN -> onOpen(item)
    FileItemAction.SHARE -> onShare(item)
    FileItemAction.DETAILS -> viewModel.openFileDetails(item)
    FileItemAction.RENAME -> viewModel.requestRename(item)
    FileItemAction.COPY -> viewModel.requestMoveOrCopy(listOf(item), isMove = false)
    FileItemAction.MOVE -> viewModel.requestMoveOrCopy(listOf(item), isMove = true)
    FileItemAction.DELETE -> viewModel.requestDelete(listOf(item))
  }
}

@Composable
private fun StorageSummaryCard(
  summary: StorageSummary,
  safFolderCount: Int,
  isScanningDuplicates: Boolean,
  onGrantSafFolder: () -> Unit,
  onScanDuplicates: () -> Unit
) {
  val spacing = JaasTheme.spacing
  val colors = JaasTheme.colors
  val radius = JaasTheme.radius
  val elevation = JaasTheme.elevation

  PremiumGlassCard(
    elevated = true,
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    modifier = Modifier.padding(horizontal = spacing.screenHorizontal, vertical = 2.dp)
  ) {
    Column(
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Storage Overview",
          style = JaasTheme.typography.cardTitle,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )
        Surface(
          shape = RoundedCornerShape(radius.chip),
          color = MaterialTheme.colorScheme.primaryContainer
        ) {
          Text(
            text = FileCategorizer.formatBytes(summary.jaasDownloadsBytes),
            style = JaasTheme.typography.navLabel,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
          )
        }
      }

      val totalText = summary.totalStorageBytes?.let { FileCategorizer.formatBytes(it) } ?: "N/A"
      val availText = summary.availableStorageBytes?.let { FileCategorizer.formatBytes(it) } ?: "N/A"
      val usedText = summary.usedStorageBytes?.let { FileCategorizer.formatBytes(it) } ?: "N/A"
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Used $usedText · Free $availText",
          style = JaasTheme.typography.metadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = totalText,
          style = JaasTheme.typography.metadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1
        )
      }

      if (summary.totalStorageBytes != null && summary.totalStorageBytes > 0L && summary.usedStorageBytes != null) {
        val ratio = (summary.usedStorageBytes.toFloat() / summary.totalStorageBytes.toFloat()).coerceIn(0f, 1f)
        ExpressiveLinearProgressBar(
          progress = ratio,
          barHeight = 6.dp,
          showStopDot = false
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Surface(
          onClick = onGrantSafFolder,
          shape = RoundedCornerShape(radius.buttonSmall),
          color = if (colors.isGlassTheme) colors.glassSurfaceElevated else colors.surfaceContainerHigh,
          contentColor = MaterialTheme.colorScheme.onSurface,
          border = if (colors.isGlassTheme) {
            BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.45f))
          } else null,
          modifier = Modifier
            .weight(1f)
            .minimumInteractiveComponentSize()
            .height(36.dp)
            .testTag("files_grant_saf_button")
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
          ) {
            Icon(
              imageVector = Icons.Default.FolderOpen,
              contentDescription = null,
              modifier = Modifier.size(15.dp)
            )
            Text(
              text = if (safFolderCount > 0) "SAF Folders ($safFolderCount)" else "Add Folder",
              style = JaasTheme.typography.secondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        Surface(
          onClick = onScanDuplicates,
          enabled = !isScanningDuplicates,
          shape = RoundedCornerShape(radius.buttonSmall),
          color = if (!isScanningDuplicates) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
          contentColor = MaterialTheme.colorScheme.onPrimary,
          modifier = Modifier
            .weight(1f)
            .minimumInteractiveComponentSize()
            .height(36.dp)
            .testTag("files_scan_duplicates_button")
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
          ) {
            if (!isScanningDuplicates) {
              Icon(
                imageVector = Icons.Default.FindInPage,
                contentDescription = null,
                modifier = Modifier.size(15.dp)
              )
            }
            Text(
              text = if (isScanningDuplicates) "Scanning..." else "Duplicates",
              style = JaasTheme.typography.secondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ContextualBulkActionBar(
  selectedItems: List<ManagedFileItem>,
  selectedIds: List<String>,
  onShare: () -> Unit,
  onMove: () -> Unit,
  onCopy: () -> Unit,
  onBulkRename: () -> Unit,
  onDelete: () -> Unit
) {
  val colors = JaasTheme.colors
  val elevation = JaasTheme.elevation

  Surface(
    shape = RoundedCornerShape(24.dp),
    color = colors.glassSurfaceElevated,
    shadowElevation = elevation.floating,
    border = BorderStroke(elevation.glassBorderWidth, colors.glassBorderStrong),
    modifier = Modifier
      .widthIn(max = 600.dp)
      .testTag("files_bulk_action_bar")
  ) {
    Row(
      modifier = Modifier
        .background(
          brush = Brush.verticalGradient(
            colors = listOf(colors.violetGlow, Color.Transparent)
          )
        )
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      BulkBarAction(
        icon = Icons.Default.Share,
        label = "Share",
        onClick = onShare
      )
      BulkBarAction(
        icon = Icons.Default.ContentCopy,
        label = "Copy",
        onClick = onCopy
      )
      BulkBarAction(
        icon = Icons.AutoMirrored.Filled.DriveFileMove,
        label = "Move",
        onClick = onMove
      )
      val canRename = selectedItems.isNotEmpty() && selectedItems.all { it.canRename }
      BulkBarAction(
        icon = Icons.Default.DriveFileRenameOutline,
        label = "Rename",
        onClick = onBulkRename,
        enabled = canRename
      )
      BulkBarAction(
        icon = Icons.Default.Delete,
        label = "Delete",
        tint = MaterialTheme.colorScheme.error,
        onClick = onDelete
      )
    }
  }
}

@Composable
private fun BulkBarAction(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  enabled: Boolean = true,
  tint: Color = MaterialTheme.colorScheme.primary
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(16.dp),
    color = Color.Transparent,
    modifier = Modifier.heightIn(min = 48.dp)
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (enabled) tint else tint.copy(alpha = 0.4f),
        modifier = Modifier.size(20.dp)
      )
      Text(
        text = label,
        style = JaasTheme.typography.button,
        color = if (!enabled) {
          MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
        } else if (tint == MaterialTheme.colorScheme.error) {
          tint
        } else {
          MaterialTheme.colorScheme.onSurface
        },
        maxLines = 1
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
  item: ManagedFileItem,
  isSelected: Boolean,
  isSelectionMode: Boolean,
  onTap: () -> Unit,
  onLongPress: () -> Unit,
  onAction: (FileItemAction) -> Unit
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val colors = JaasTheme.colors
  val radius = JaasTheme.radius
  val elevation = JaasTheme.elevation
  val dateStr = remember(item.modifiedAtMillis) {
    SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(item.modifiedAtMillis))
  }

  val containerColor = when {
    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (colors.isDark) 0.42f else 0.55f)
    colors.isGlassTheme -> colors.glassSurface
    else -> colors.surfaceContainer
  }
  val borderStroke = when {
    isSelected -> BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary)
    colors.isGlassTheme -> BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.45f))
    colors.isDark -> BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.16f))
    else -> null
  }
  val cardShape = RoundedCornerShape(radius.card)
  val glassDeco = if (colors.isGlassTheme) {
    Modifier.liquidGlassSurfaceDecoration(
      shape = cardShape,
      accentColor = MaterialTheme.colorScheme.primary,
      isDark = colors.isDark,
      specularIntensity = 0.16f
    )
  } else {
    Modifier
  }

  Surface(
    shape = cardShape,
    color = containerColor,
    tonalElevation = elevation.none,
    shadowElevation = elevation.none,
    border = borderStroke,
    modifier = Modifier
      .fillMaxWidth()
      .clip(cardShape)
      .then(glassDeco)
      .combinedClickable(onClick = onTap, onLongClick = onLongPress)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      if (isSelectionMode) {
        Checkbox(
          checked = isSelected,
          onCheckedChange = { onTap() }
        )
      }
      FileThumbnailOrIcon(item = item, size = 40)
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = item.name,
          style = JaasTheme.typography.cardTitle,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "${item.category.label} · ${FileCategorizer.formatBytes(item.sizeBytes)}",
            style = JaasTheme.typography.metadata,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = dateStr,
            style = JaasTheme.typography.metadata,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
          )
        }
        Text(
          text = item.storageLocation,
          style = JaasTheme.typography.metadata,
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      Box {
        PremiumGlassIconButton(
          onClick = { menuExpanded = true },
          icon = Icons.Default.MoreVert,
          contentDescription = "Options for ${item.name}",
          selected = menuExpanded,
          modifier = Modifier.testTag("files_item_menu_${item.id}")
        )
        FileItemDropdownMenu(
          expanded = menuExpanded,
          item = item,
          onDismiss = { menuExpanded = false },
          onAction = onAction
        )
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
  item: ManagedFileItem,
  isSelected: Boolean,
  isSelectionMode: Boolean,
  onTap: () -> Unit,
  onLongPress: () -> Unit,
  onAction: (FileItemAction) -> Unit
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val colors = JaasTheme.colors
  val radius = JaasTheme.radius
  val elevation = JaasTheme.elevation
  val dateStr = remember(item.modifiedAtMillis) {
    SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(item.modifiedAtMillis))
  }

  val containerColor = when {
    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (colors.isDark) 0.42f else 0.55f)
    colors.isGlassTheme -> colors.glassSurface
    else -> colors.surfaceContainer
  }
  val borderStroke = when {
    isSelected -> BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary)
    colors.isGlassTheme -> BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.45f))
    colors.isDark -> BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.16f))
    else -> null
  }
  val cardShape = RoundedCornerShape(radius.card)
  val glassDeco = if (colors.isGlassTheme) {
    Modifier.liquidGlassSurfaceDecoration(
      shape = cardShape,
      accentColor = MaterialTheme.colorScheme.primary,
      isDark = colors.isDark,
      specularIntensity = 0.16f
    )
  } else {
    Modifier
  }

  Surface(
    shape = cardShape,
    color = containerColor,
    tonalElevation = elevation.none,
    shadowElevation = elevation.none,
    border = borderStroke,
    modifier = Modifier
      .fillMaxWidth()
      .clip(cardShape)
      .then(glassDeco)
      .combinedClickable(onClick = onTap, onLongClick = onLongPress)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        if (isSelectionMode) {
          Checkbox(checked = isSelected, onCheckedChange = { onTap() })
        } else {
          FileThumbnailOrIcon(item = item, size = 36)
        }
        Box {
          PremiumGlassIconButton(
            onClick = { menuExpanded = true },
            icon = Icons.Default.MoreVert,
            contentDescription = "Options for ${item.name}",
            selected = menuExpanded,
            modifier = Modifier.testTag("files_grid_menu_${item.id}")
          )
          FileItemDropdownMenu(
            expanded = menuExpanded,
            item = item,
            onDismiss = { menuExpanded = false },
            onAction = onAction
          )
        }
      }
      Text(
        text = item.name,
        style = JaasTheme.typography.cardTitle,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(end = 6.dp)
      )
      Text(
        text = "${FileCategorizer.formatBytes(item.sizeBytes)} · ${item.category.label} · $dateStr",
        style = JaasTheme.typography.metadata,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(end = 6.dp)
      )
    }
  }
}

@Composable
private fun FileItemDropdownMenu(
  expanded: Boolean,
  item: ManagedFileItem,
  onDismiss: () -> Unit,
  onAction: (FileItemAction) -> Unit
) {
  DropdownMenu(
    expanded = expanded,
    onDismissRequest = onDismiss,
    containerColor = JaasTheme.colors.glassSurfaceElevated
  ) {
    DropdownMenuItem(
      text = { Text("Open") },
      leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
      onClick = { onDismiss(); onAction(FileItemAction.OPEN) }
    )
    DropdownMenuItem(
      text = { Text("Share") },
      leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
      onClick = { onDismiss(); onAction(FileItemAction.SHARE) }
    )
    DropdownMenuItem(
      text = { Text("Details") },
      leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
      onClick = { onDismiss(); onAction(FileItemAction.DETAILS) }
    )
    if (item.canRename) {
      DropdownMenuItem(
        text = { Text("Rename") },
        leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null) },
        onClick = { onDismiss(); onAction(FileItemAction.RENAME) }
      )
    }
    if (item.canMoveOrCopy) {
      DropdownMenuItem(
        text = { Text("Copy") },
        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
        onClick = { onDismiss(); onAction(FileItemAction.COPY) }
      )
      DropdownMenuItem(
        text = { Text("Move") },
        leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
        onClick = { onDismiss(); onAction(FileItemAction.MOVE) }
      )
    }
    if (item.canDelete) {
      DropdownMenuItem(
        text = { Text("Delete") },
        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        onClick = { onDismiss(); onAction(FileItemAction.DELETE) }
      )
    }
  }
}

@Composable
private fun FileThumbnailOrIcon(item: ManagedFileItem, size: Int) {
  val thumbnailModel = when {
    item.category == FileCategory.IMAGES && item.localFile != null -> item.localFile
    item.category == FileCategory.IMAGES && item.contentUri != null -> item.contentUri
    else -> null
  }
  if (thumbnailModel != null) {
    AsyncImage(
      model = thumbnailModel,
      contentDescription = item.name,
      contentScale = ContentScale.Crop,
      modifier = Modifier
        .size(size.dp)
        .clip(RoundedCornerShape(14.dp))
    )
  } else {
    Box(
      modifier = Modifier
        .size(size.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.primaryContainer),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = categoryIcon(item.category),
        contentDescription = item.category.label,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size((size * 0.52f).dp)
      )
    }
  }
}

@Composable
private fun EmptyFilesView(
  hasSearchOrFilter: Boolean,
  onGrantSafFolder: () -> Unit,
  onResetFilters: () -> Unit
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .padding(
        start = JaasTheme.spacing.screenHorizontal,
        end = JaasTheme.spacing.screenHorizontal,
        top = 12.dp,
        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
          JaasTheme.bottomNavClearance + 12.dp
      ),
    contentAlignment = Alignment.Center
  ) {
    PremiumGlassCard(
      elevated = true,
      contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp)
    ) {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
      ) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(JaasTheme.radius.buttonSmall))
            .background(MaterialTheme.colorScheme.primaryContainer),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = if (hasSearchOrFilter) Icons.Default.SearchOff else Icons.Default.FolderOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(22.dp)
          )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
          text = if (hasSearchOrFilter) "No matching files" else "No files yet",
          style = JaasTheme.typography.cardTitle,
          textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (hasSearchOrFilter) {
          PremiumGlassButton(
            text = "Reset Filters",
            style = PremiumButtonStyle.Primary,
            onClick = onResetFilters
          )
        } else {
          PremiumGlassButton(
            text = "Grant Folder Access (SAF)",
            style = PremiumButtonStyle.Primary,
            onClick = onGrantSafFolder,
            leadingIcon = Icons.Default.FolderOpen
          )
        }
      }
    }
  }
}

private fun categoryIcon(category: FileCategory): ImageVector {
  return when (category) {
    FileCategory.ALL -> Icons.Default.FolderCopy
    FileCategory.DOWNLOADS -> Icons.Default.DownloadDone
    FileCategory.VIDEOS -> Icons.Default.Movie
    FileCategory.MUSIC -> Icons.Default.AudioFile
    FileCategory.DOCUMENTS -> Icons.Default.Description
    FileCategory.PDF -> Icons.Default.PictureAsPdf
    FileCategory.APK -> Icons.Default.Android
    FileCategory.ARCHIVES -> Icons.Default.FolderZip
    FileCategory.IMAGES -> Icons.Default.Image
    FileCategory.OTHER -> Icons.AutoMirrored.Filled.InsertDriveFile
  }
}
