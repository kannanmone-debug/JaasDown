package com.example.ui.downloads

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.entity.DownloadHistoryEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import com.example.ui.components.PremiumButtonStyle
import com.example.ui.components.PremiumGlassButton
import com.example.ui.components.PremiumGlassCard
import com.example.ui.components.PremiumGlassIconButton
import com.example.ui.components.expressivePressScale
import com.example.ui.dashboard.DownloadTaskCard
import com.example.ui.main.DownloadUiState
import com.example.ui.theme.JaasTheme

enum class DownloadFilter(val label: String, val emptyIcon: ImageVector) {
  ALL("All", Icons.Default.Download),
  DOWNLOADING("Active", Icons.Default.Downloading),
  COMPLETED("Completed", Icons.Default.CheckCircleOutline),
  FAILED("Failed", Icons.Default.ErrorOutline),
  QUEUED("Queued", Icons.Default.Schedule),
  PAUSED("Paused", Icons.Default.PauseCircleOutline),
  HISTORY("History", Icons.Default.History)
}

enum class DownloadSortOrder(val label: String) {
  NEWEST("Newest first"),
  NAME_ASC("Name (A–Z)"),
  SIZE_DESC("Largest size"),
  PROGRESS_DESC("Highest progress")
}

@Composable
fun DownloadsScreen(
  state: DownloadUiState,
  onPauseResume: (Long, DownloadStatus) -> Unit,
  onCancel: (Long) -> Unit,
  onRetry: (Long) -> Unit = {},
  onOpen: (DownloadTaskEntity) -> Unit = {},
  onRename: (DownloadTaskEntity) -> Unit = {},
  onShare: (DownloadTaskEntity) -> Unit = {},
  onRemoveFromList: (Long) -> Unit = {},
  onDeleteFile: (Long) -> Unit = {},
  onOpenHistory: (DownloadHistoryEntity) -> Unit = {},
  onShareHistory: (DownloadHistoryEntity) -> Unit = {},
  onDeleteHistory: (DownloadHistoryEntity) -> Unit = {},
  onToggleSelection: (Long) -> Unit = {},
  onSelectAll: (List<Long>) -> Unit = {},
  onClearSelection: () -> Unit = {},
  onBulkPause: (List<Long>) -> Unit = {},
  onBulkResume: (List<Long>) -> Unit = {},
  onBulkCancel: (List<Long>) -> Unit = {},
  onBulkRetry: (List<Long>) -> Unit = {},
  onBulkRemove: (List<Long>) -> Unit = {},
  onBulkDelete: (List<Long>) -> Unit = {},
  onLocateFile: (DownloadTaskEntity) -> Unit = {},
  onOpenTorrentDetails: (Long) -> Unit = {},
  onOpenSocialMedia: () -> Unit = {}
) {
  val colors = JaasTheme.colors
  val spacing = JaasTheme.spacing
  val radius = JaasTheme.radius
  val elevation = JaasTheme.elevation

  var selectedFilter by remember { mutableStateOf(DownloadFilter.ALL) }
  var selectedSort by remember { mutableStateOf(DownloadSortOrder.NEWEST) }
  var isSearchVisible by remember { mutableStateOf(false) }
  var searchQuery by remember { mutableStateOf("") }
  var sortMenuExpanded by remember { mutableStateOf(false) }

  val categoryList = remember(state.allDownloads, selectedFilter) {
    when (selectedFilter) {
      DownloadFilter.ALL -> state.allDownloads
      DownloadFilter.DOWNLOADING -> state.allDownloads.filter {
        it.status == DownloadStatus.DOWNLOADING ||
          it.status == DownloadStatus.INITIALIZING ||
          it.status == DownloadStatus.RETRYING ||
          it.status == DownloadStatus.QUEUED ||
          it.status == DownloadStatus.PAUSED
      }
      DownloadFilter.QUEUED -> state.allDownloads.filter { it.status == DownloadStatus.QUEUED }
      DownloadFilter.PAUSED -> state.allDownloads.filter { it.status == DownloadStatus.PAUSED }
      DownloadFilter.COMPLETED -> state.allDownloads.filter { it.status == DownloadStatus.COMPLETED }
      DownloadFilter.FAILED -> state.allDownloads.filter {
        it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED
      }
      DownloadFilter.HISTORY -> emptyList()
    }
  }

  val filteredList = remember(categoryList, searchQuery, selectedSort) {
    val q = searchQuery.trim()
    val searched = if (q.isEmpty()) {
      categoryList
    } else {
      categoryList.filter {
        it.fileName.contains(q, ignoreCase = true) || it.url.contains(q, ignoreCase = true)
      }
    }
    when (selectedSort) {
      DownloadSortOrder.NEWEST -> searched.sortedByDescending { it.createdAt }
      DownloadSortOrder.NAME_ASC -> searched.sortedBy { it.fileName.lowercase() }
      DownloadSortOrder.SIZE_DESC -> searched.sortedByDescending { it.fileSize }
      DownloadSortOrder.PROGRESS_DESC -> searched.sortedByDescending { task ->
        if (task.fileSize > 0L) task.downloadedBytes.toFloat() / task.fileSize.toFloat()
        else if (task.status == DownloadStatus.COMPLETED) 1f else 0f
      }
    }
  }

  val filteredHistoryList = remember(state.historyEntries, searchQuery, selectedSort) {
    val q = searchQuery.trim()
    val searched = if (q.isEmpty()) {
      state.historyEntries
    } else {
      state.historyEntries.filter {
        it.fileName.contains(q, ignoreCase = true) || it.filePath.contains(q, ignoreCase = true)
      }
    }
    when (selectedSort) {
      DownloadSortOrder.NEWEST -> searched.sortedByDescending { it.completedAt }
      DownloadSortOrder.NAME_ASC -> searched.sortedBy { it.fileName.lowercase() }
      DownloadSortOrder.SIZE_DESC -> searched.sortedByDescending { it.fileSize }
      DownloadSortOrder.PROGRESS_DESC -> searched.sortedByDescending { it.fileSize }
    }
  }

  val filterCounts = remember(state.allDownloads, state.historyEntries) {
    mapOf(
      DownloadFilter.ALL to state.allDownloads.size,
      DownloadFilter.DOWNLOADING to state.allDownloads.count {
        it.status == DownloadStatus.DOWNLOADING ||
          it.status == DownloadStatus.INITIALIZING ||
          it.status == DownloadStatus.RETRYING ||
          it.status == DownloadStatus.QUEUED ||
          it.status == DownloadStatus.PAUSED
      },
      DownloadFilter.QUEUED to state.allDownloads.count { it.status == DownloadStatus.QUEUED },
      DownloadFilter.PAUSED to state.allDownloads.count { it.status == DownloadStatus.PAUSED },
      DownloadFilter.COMPLETED to state.allDownloads.count { it.status == DownloadStatus.COMPLETED },
      DownloadFilter.FAILED to state.allDownloads.count {
        it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED
      },
      DownloadFilter.HISTORY to state.historyEntries.size
    )
  }

  val isSelectionMode = state.selectedTaskIds.isNotEmpty()
  val visibleIds = remember(filteredList) { filteredList.map { it.id } }
  val allVisibleSelected = visibleIds.isNotEmpty() && visibleIds.all { it in state.selectedTaskIds }
  val selectedTasks = remember(state.allDownloads, state.selectedTaskIds) {
    state.allDownloads.filter { it.id in state.selectedTaskIds }
  }

  Scaffold(
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets(0, 0, 0, 0)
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
          // Tonal Multi-Select Header Bar
          Surface(
            color = if (colors.isGlassTheme) colors.glassSurfaceElevated else colors.surfaceContainer,
            border = if (colors.isGlassTheme) BorderStroke(elevation.glassBorderWidth, colors.glassBorderStrong) else null,
            tonalElevation = elevation.none,
            shadowElevation = elevation.none,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("downloads_selection_header")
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
                  onClick = onClearSelection,
                  icon = Icons.Default.Close,
                  contentDescription = "Clear Selection",
                  modifier = Modifier.testTag("btn_clear_selection")
                )
                Text(
                  text = "${state.selectedTaskIds.size} selected",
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
                  if (allVisibleSelected) onClearSelection() else onSelectAll(visibleIds)
                },
                modifier = Modifier.testTag("btn_select_toggle")
              )
            }
          }
        } else {
          // Header: "Downloads" Screen Title + tonal Sort & Search squircle buttons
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
              text = stringResource(R.string.downloads_manager_title),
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
              Box {
                PremiumGlassIconButton(
                  onClick = { sortMenuExpanded = true },
                  icon = Icons.AutoMirrored.Filled.Sort,
                  contentDescription = "Sort downloads",
                  selected = selectedSort != DownloadSortOrder.NEWEST,
                  isSquircle = true,
                  modifier = Modifier.testTag("btn_sort_downloads")
                )
                DropdownMenu(
                  expanded = sortMenuExpanded,
                  onDismissRequest = { sortMenuExpanded = false },
                  containerColor = JaasTheme.colors.glassSurfaceElevated
                ) {
                  DownloadSortOrder.entries.forEach { order ->
                    DropdownMenuItem(
                      text = {
                        Text(
                          text = order.label,
                          style = if (order == selectedSort) JaasTheme.typography.button else JaasTheme.typography.body
                        )
                      },
                      leadingIcon = {
                        if (order == selectedSort) {
                          Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                          )
                        }
                      },
                      onClick = {
                        selectedSort = order
                        sortMenuExpanded = false
                      }
                    )
                  }
                }
              }

              PremiumGlassIconButton(
                onClick = onOpenSocialMedia,
                icon = Icons.Default.Share,
                contentDescription = "Social Media Grabber",
                isSquircle = true,
                modifier = Modifier.testTag("btn_social_media_downloads")
              )

              PremiumGlassIconButton(
                onClick = {
                  isSearchVisible = !isSearchVisible
                  if (!isSearchVisible) searchQuery = ""
                },
                icon = if (isSearchVisible) Icons.Default.Close else Icons.Default.Search,
                contentDescription = if (isSearchVisible) "Close search" else "Search downloads",
                selected = isSearchVisible,
                isSquircle = true,
                modifier = Modifier.testTag("btn_search_downloads")
              )
            }
          }
        }

        // Expandable Compact Tonal Search Pill
        AnimatedVisibility(visible = isSearchVisible && !isSelectionMode) {
          Surface(
            shape = RoundedCornerShape(50),
            color = if (colors.isGlassTheme) colors.glassSurfaceElevated else colors.surfaceContainerHigh,
            border = if (colors.isGlassTheme) BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.45f)) else null,
            tonalElevation = elevation.none,
            shadowElevation = elevation.none,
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
                if (searchQuery.isEmpty()) {
                  Text(
                    text = "Search file name or URL",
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
                    .testTag("downloads_search_input")
                )
              }
              if (searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { searchQuery = "" },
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

        // Connected Filter Button Group: All / Active / Completed / Failed (+ Queued, Paused, History)
        LazyRow(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("downloads_filter_row"),
          contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = 2.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          itemsIndexed(DownloadFilter.entries, key = { _, f -> f.name }) { index, filter ->
            val count = filterCounts[filter] ?: 0
            val chipLabel = if (filter == DownloadFilter.ALL || count == 0) {
              filter.label
            } else {
              "${filter.label} ($count)"
            }
            val selected = selectedFilter == filter
            val interactionSource = remember { MutableInteractionSource() }
            val bgColor by animateColorAsState(
              targetValue = if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = if (colors.isDark) 0.88f else 1f)
              } else {
                if (colors.isGlassTheme) colors.glassSurfaceElevated else colors.surfaceContainerHigh
              },
              animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
              label = "filter_bg"
            )
            val fgColor by animateColorAsState(
              targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
              animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
              label = "filter_fg"
            )
            val itemShape = when {
              selected -> RoundedCornerShape(50)
              index == 0 -> RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 8.dp, bottomEnd = 8.dp)
              index == 3 || index == DownloadFilter.entries.lastIndex ->
                RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 18.dp, bottomEnd = 18.dp)
              else -> RoundedCornerShape(8.dp)
            }

            Box(
              modifier = Modifier
                .heightIn(min = 48.dp)
                .expressivePressScale(interactionSource, pressedScale = 0.96f)
                .clickable(
                  interactionSource = interactionSource,
                  indication = null,
                  onClick = { selectedFilter = filter }
                )
                .testTag("filter_${filter.name.lowercase()}"),
              contentAlignment = Alignment.Center
            ) {
              Surface(
                shape = itemShape,
                color = bgColor,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier
                  .height(34.dp)
                  .widthIn(min = 56.dp)
                  .clip(itemShape)
                  .indication(interactionSource, ripple())
              ) {
                Box(
                  contentAlignment = Alignment.Center,
                  modifier = Modifier.padding(horizontal = 10.dp)
                ) {
                  Text(
                    text = chipLabel,
                    style = JaasTheme.typography.secondary,
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }
            }
          }
        }

        val isHistory = selectedFilter == DownloadFilter.HISTORY
        val isEmpty = if (isHistory) filteredHistoryList.isEmpty() else filteredList.isEmpty()

        if (isEmpty) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .verticalScroll(rememberScrollState())
              .padding(horizontal = spacing.screenHorizontal, vertical = spacing.md),
            contentAlignment = Alignment.Center
          ) {
            PremiumGlassCard(
              elevated = true,
              contentPadding = PaddingValues(horizontal = spacing.lg, vertical = 20.dp)
            ) {
              Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
              ) {
                val badgeShape = RoundedCornerShape(radius.buttonSmall)
                Box(
                  modifier = Modifier
                    .size(44.dp)
                    .clip(badgeShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                  contentAlignment = Alignment.Center
                ) {
                  Icon(
                    imageVector = if (searchQuery.isNotBlank()) Icons.Default.SearchOff else selectedFilter.emptyIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(JaasTheme.iconSize.lg)
                  )
                }
                Text(
                  text = if (searchQuery.isNotBlank()) {
                    "No matching downloads"
                  } else {
                    "No ${selectedFilter.label.lowercase()} downloads"
                  },
                  style = JaasTheme.typography.cardTitle,
                  color = MaterialTheme.colorScheme.onSurface
                )
                if (searchQuery.isNotBlank() || selectedFilter != DownloadFilter.ALL) {
                  Spacer(modifier = Modifier.height(spacing.xxs))
                  PremiumGlassButton(
                    text = if (searchQuery.isNotBlank()) "Clear search" else "Show all downloads",
                    style = PremiumButtonStyle.Glass,
                    onClick = {
                      if (searchQuery.isNotBlank()) searchQuery = ""
                      else selectedFilter = DownloadFilter.ALL
                    }
                  )
                }
              }
            }
          }
        } else {
          val bottomBarClearance =
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + JaasTheme.bottomNavClearance
          if (isHistory) {
            LazyColumn(
              modifier = Modifier
                .fillMaxSize()
                .testTag("downloads_history_list"),
              contentPadding = PaddingValues(
                start = spacing.screenHorizontal,
                end = spacing.screenHorizontal,
                top = spacing.xs,
                bottom = bottomBarClearance + 28.dp
              ),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              items(filteredHistoryList, key = { it.id }) { history ->
                DownloadHistoryCard(
                  history = history,
                  onOpen = { onOpenHistory(history) },
                  onShare = { onShareHistory(history) },
                  onDelete = { onDeleteHistory(history) }
                )
              }
            }
          } else {
            LazyColumn(
              modifier = Modifier
                .fillMaxSize()
                .testTag("downloads_list"),
              contentPadding = PaddingValues(
                start = spacing.screenHorizontal,
                end = spacing.screenHorizontal,
                top = spacing.xs,
                bottom = bottomBarClearance + if (isSelectionMode) 96.dp else 28.dp
              ),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              items(filteredList, key = { it.id }) { task ->
                val isSelected = state.selectedTaskIds.contains(task.id)
                DownloadTaskCard(
                  task = task,
                  runtimeInfo = state.runtimeInfo[task.id],
                  segments = state.segmentsByTask[task.id].orEmpty(),
                  speedDisplayUnit = state.settings.speedDisplayUnit,
                  onPauseResume = { onPauseResume(task.id, task.status) },
                  onCancel = { onCancel(task.id) },
                  onRetry = { onRetry(task.id) },
                  onOpen = { onOpen(task) },
                  onRename = { onRename(task) },
                  onShare = { onShare(task) },
                  onRemoveFromList = { onRemoveFromList(task.id) },
                  onDeleteFile = { onDeleteFile(task.id) },
                  isSelected = isSelected,
                  isSelectionMode = isSelectionMode,
                  onSelectToggle = { onToggleSelection(task.id) },
                  isFileMissing = task.id in state.missingFileTaskIds,
                  onLocateFile = { onLocateFile(task) },
                  onOpenTorrentDetails = { onOpenTorrentDetails(task.id) }
                )
              }
            }
          }
        }
      }

      // Contextual Floating Bulk Action Bar (stays safely above system navigation/bottom insets)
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
          selectedTasks = selectedTasks,
          selectedIds = state.selectedTaskIds.toList(),
          onBulkPause = onBulkPause,
          onBulkResume = onBulkResume,
          onBulkRetry = onBulkRetry,
          onBulkCancel = onBulkCancel,
          onBulkRemove = onBulkRemove,
          onBulkDelete = onBulkDelete
        )
      }
    }
  }
}

@Composable
private fun ContextualBulkActionBar(
  selectedTasks: List<DownloadTaskEntity>,
  selectedIds: List<Long>,
  onBulkPause: (List<Long>) -> Unit,
  onBulkResume: (List<Long>) -> Unit,
  onBulkRetry: (List<Long>) -> Unit,
  onBulkCancel: (List<Long>) -> Unit,
  onBulkRemove: (List<Long>) -> Unit,
  onBulkDelete: (List<Long>) -> Unit
) {
  val colors = JaasTheme.colors
  val elevation = JaasTheme.elevation
  var moreExpanded by remember { mutableStateOf(false) }

  val canPause = selectedTasks.any {
    it.status == DownloadStatus.DOWNLOADING ||
      it.status == DownloadStatus.QUEUED ||
      it.status == DownloadStatus.INITIALIZING ||
      it.status == DownloadStatus.RETRYING
  }
  val canResume = selectedTasks.any { it.status == DownloadStatus.PAUSED }
  val canRetry = selectedTasks.any {
    it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED
  }
  val canCancel = canPause || canResume

  Surface(
    shape = RoundedCornerShape(24.dp),
    color = if (colors.isGlassTheme) colors.glassSurfaceElevated else colors.surfaceContainerHigh,
    tonalElevation = elevation.none,
    shadowElevation = elevation.none,
    border = if (colors.isGlassTheme) BorderStroke(elevation.glassBorderWidth, colors.glassBorderStrong) else null,
    modifier = Modifier
      .widthIn(max = 600.dp)
      .testTag("downloads_bulk_action_bar")
  ) {
    Row(
      modifier = Modifier
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      if (canPause) {
        BulkBarAction(
          icon = Icons.Default.Pause,
          label = "Pause",
          onClick = { onBulkPause(selectedIds) }
        )
      }
      if (canResume) {
        BulkBarAction(
          icon = Icons.Default.PlayArrow,
          label = "Resume",
          onClick = { onBulkResume(selectedIds) }
        )
      }
      if (canRetry) {
        BulkBarAction(
          icon = Icons.Default.Refresh,
          label = "Retry",
          onClick = { onBulkRetry(selectedIds) }
        )
      }
      if (canCancel) {
        BulkBarAction(
          icon = Icons.Default.Close,
          label = "Cancel",
          onClick = { onBulkCancel(selectedIds) }
        )
      }
      BulkBarAction(
        icon = Icons.Default.Delete,
        label = "Delete",
        tint = MaterialTheme.colorScheme.error,
        onClick = { onBulkDelete(selectedIds) }
      )

      Box {
        IconButton(
          onClick = { moreExpanded = true },
          modifier = Modifier.size(48.dp)
        ) {
          Icon(
            imageVector = Icons.Default.MoreVert,
            contentDescription = "More bulk actions",
            tint = MaterialTheme.colorScheme.onSurface
          )
        }
        DropdownMenu(
          expanded = moreExpanded,
          onDismissRequest = { moreExpanded = false },
          containerColor = JaasTheme.colors.glassSurfaceElevated
        ) {
          DropdownMenuItem(
            text = { Text("Remove from list") },
            leadingIcon = { Icon(Icons.Default.PlaylistRemove, contentDescription = null) },
            onClick = {
              moreExpanded = false
              onBulkRemove(selectedIds)
            }
          )
          DropdownMenuItem(
            text = { Text("Delete files") },
            leadingIcon = {
              Icon(
                Icons.Default.DeleteForever,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
              )
            },
            onClick = {
              moreExpanded = false
              onBulkDelete(selectedIds)
            }
          )
        }
      }
    }
  }
}

@Composable
private fun BulkBarAction(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  tint: Color = MaterialTheme.colorScheme.primary
) {
  Surface(
    onClick = onClick,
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
        tint = tint,
        modifier = Modifier.size(20.dp)
      )
      Text(
        text = label,
        style = JaasTheme.typography.button,
        color = if (tint == MaterialTheme.colorScheme.error) tint else MaterialTheme.colorScheme.onSurface,
        maxLines = 1
      )
    }
  }
}

@Composable
private fun DownloadHistoryCard(
  history: DownloadHistoryEntity,
  onOpen: () -> Unit,
  onShare: () -> Unit,
  onDelete: () -> Unit
) {
  val colors = JaasTheme.colors
  val radius = JaasTheme.radius
  val elevation = JaasTheme.elevation

  val formattedSize = formatBytes(history.fileSize)
  val formattedDate = formatTimestamp(history.completedAt)
  val cardShape = RoundedCornerShape(radius.card)

  Surface(
    shape = cardShape,
    color = if (colors.isGlassTheme) colors.glassSurface else colors.surfaceContainer,
    tonalElevation = elevation.none,
    shadowElevation = elevation.none,
    border = when {
      colors.isGlassTheme -> BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.45f))
      colors.isDark -> BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.18f))
      else -> null
    },
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      val iconShape = RoundedCornerShape(radius.squircle)
      Box(
        modifier = Modifier
          .size(36.dp)
          .clip(iconShape)
          .background(colors.successContainer),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Default.CheckCircle,
          contentDescription = null,
          tint = colors.onSuccessContainer,
          modifier = Modifier.size(JaasTheme.iconSize.md)
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp)
      ) {
        Text(
          text = history.fileName,
          style = JaasTheme.typography.cardTitle,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = "$formattedSize · $formattedDate",
          style = JaasTheme.typography.metadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(0.dp)
      ) {
        PremiumGlassIconButton(
          onClick = onOpen,
          icon = Icons.AutoMirrored.Filled.OpenInNew,
          contentDescription = "Open file",
          selected = false
        )
        PremiumGlassIconButton(
          onClick = onShare,
          icon = Icons.Default.Share,
          contentDescription = "Share file",
          selected = false
        )
        PremiumGlassIconButton(
          onClick = onDelete,
          icon = Icons.Default.Delete,
          contentDescription = "Delete history",
          selected = false
        )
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

private fun formatTimestamp(timestamp: Long): String {
  val sdf = java.text.SimpleDateFormat("MMM dd, yyyy HH:mm", java.util.Locale.getDefault())
  return sdf.format(java.util.Date(timestamp))
}
