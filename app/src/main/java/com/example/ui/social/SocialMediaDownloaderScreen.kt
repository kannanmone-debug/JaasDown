package com.example.ui.social

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.social.*
import com.example.ui.components.*
import com.example.ui.theme.JaasTheme
import java.util.Locale

@Composable
fun SocialMediaDownloaderScreen(
  viewModel: SocialMediaViewModel,
  onBack: () -> Unit,
  onOpenBrowser: (String) -> Unit
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val colors = JaasTheme.colors
  val spacing = JaasTheme.spacing
  val radius = JaasTheme.radius

  Scaffold(
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(colors.glassSurface.copy(alpha = (colors.glassSurfaceAlpha * 0.75f).coerceIn(0.25f, 0.75f)))
          .statusBarsPadding()
          .padding(horizontal = spacing.screenHorizontal, vertical = spacing.xs)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
          ) {
            PremiumGlassIconButton(
              onClick = onBack,
              icon = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              isSquircle = true,
              modifier = Modifier.testTag("social_back_button")
            )
            Spacer(modifier = Modifier.width(spacing.sm))
            Text(
              text = "Social Media Grabber",
              style = JaasTheme.typography.sectionHeading,
              color = MaterialTheme.colorScheme.onBackground,
              maxLines = 1
            )
          }

          PremiumGlassIconButton(
            onClick = { viewModel.pasteFromClipboard(context) },
            icon = Icons.Default.ContentPaste,
            contentDescription = "Paste from clipboard",
            isSquircle = true,
            modifier = Modifier.testTag("social_paste_header_button")
          )
        }

        Spacer(modifier = Modifier.height(spacing.sm))

        // Mode switch pills: Single Link vs Batch Import
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radius.button))
            .background(if (colors.isGlassTheme) colors.glassSurfaceElevated else colors.surfaceContainer)
            .border(
              width = JaasTheme.elevation.glassBorderWidth,
              color = colors.glassBorder.copy(alpha = if (colors.isDark) 0.25f else 0.4f),
              shape = RoundedCornerShape(radius.button)
            )
            .padding(3.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          val singleSelected = state.activeTab == SocialTabMode.SINGLE
          val batchSelected = state.activeTab == SocialTabMode.BATCH

          Box(
            modifier = Modifier
              .weight(1f)
              .height(38.dp)
              .clip(RoundedCornerShape(radius.chip))
              .background(if (singleSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
              .clickable { viewModel.setTabMode(SocialTabMode.SINGLE) }
              .testTag("tab_single_link"),
            contentAlignment = Alignment.Center
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Link,
                contentDescription = null,
                tint = if (singleSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
              )
              Text(
                text = "Single Link",
                style = JaasTheme.typography.navLabel,
                color = if (singleSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }

          Box(
            modifier = Modifier
              .weight(1f)
              .height(38.dp)
              .clip(RoundedCornerShape(radius.chip))
              .background(if (batchSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
              .clickable { viewModel.setTabMode(SocialTabMode.BATCH) }
              .testTag("tab_batch_import"),
            contentAlignment = Alignment.Center
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Icon(
                imageVector = Icons.Default.DynamicFeed,
                contentDescription = null,
                tint = if (batchSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
              )
              Text(
                text = "Batch Import",
                style = JaasTheme.typography.navLabel,
                color = if (batchSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }
      }
    }
  ) { padding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding),
      contentAlignment = Alignment.TopCenter
    ) {
      if (state.activeTab == SocialTabMode.SINGLE) {
        SingleLinkContent(
          state = state,
          viewModel = viewModel,
          onOpenBrowser = onOpenBrowser,
          modifier = Modifier.widthIn(max = 760.dp)
        )
      } else {
        BatchImportContent(
          state = state,
          viewModel = viewModel,
          onOpenBrowser = onOpenBrowser,
          modifier = Modifier.widthIn(max = 760.dp)
        )
      }
    }
  }
}

@Composable
private fun SingleLinkContent(
  state: SocialMediaUiState,
  viewModel: SocialMediaViewModel,
  onOpenBrowser: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = JaasTheme.colors
  val spacing = JaasTheme.spacing
  val radius = JaasTheme.radius
  val context = LocalContext.current

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .testTag("single_link_scroll"),
    contentPadding = PaddingValues(
      start = spacing.screenHorizontal,
      end = spacing.screenHorizontal,
      top = spacing.sm,
      bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 96.dp
    ),
    verticalArrangement = Arrangement.spacedBy(spacing.md)
  ) {
    // Input Card
    item {
      PremiumGlassCard(
        modifier = Modifier.fillMaxWidth(),
        elevated = true
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
          PremiumSectionHeader(
            title = "Media Link"
          )

          TextField(
            value = state.urlInput,
            onValueChange = { viewModel.updateUrlInput(it) },
            placeholder = { Text("https://commons.wikimedia.org/... or https://archive.org/...") },
            shape = RoundedCornerShape(radius.buttonSmall),
            colors = TextFieldDefaults.colors(
              focusedContainerColor = colors.glassSurfaceElevated,
              unfocusedContainerColor = colors.glassSurface,
              focusedIndicatorColor = Color.Transparent,
              unfocusedIndicatorColor = Color.Transparent
            ),
            trailingIcon = {
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.urlInput.isNotBlank()) {
                  IconButton(onClick = { viewModel.clearCurrent() }) {
                    Icon(Icons.Default.Clear, contentDescription = "Clear")
                  }
                }
                IconButton(onClick = { viewModel.pasteFromClipboard(context) }) {
                  Icon(Icons.Default.ContentPaste, contentDescription = "Paste")
                }
              }
            },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("social_url_input")
          )

          // Auto platform detection chip if typed
          if (state.urlInput.isNotBlank()) {
            val detected = SocialMediaDetector.detectPlatform(state.urlInput)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              PremiumStatusChip(
                label = detected.displayName,
                leadingIcon = detected.icon,
                tone = if (detected.isDirectDownloadAuthorized) PremiumStatusTone.Success else PremiumStatusTone.Neutral
              )

              if (!detected.isDirectDownloadAuthorized && detected != SocialPlatform.UNSUPPORTED) {
                Text(
                  text = "Restricted Platform",
                  style = JaasTheme.typography.metadata,
                  color = colors.onErrorContainer
                )
              }
            }
          }

          PremiumGlassButton(
            text = if (state.isResolving) "Inspecting Media..." else "Analyze Media",
            leadingIcon = if (state.isResolving) null else Icons.Default.Search,
            onClick = { viewModel.resolveSingleUrl() },
            enabled = state.urlInput.isNotBlank() && !state.isResolving,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("social_analyze_button")
          )
        }
      }
    }

    // Status Message Banner if present
    if (state.statusMessage != null) {
      item {
        PremiumGlassCard(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(radius.chip)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
              )
              Text(
                text = state.statusMessage ?: "",
                style = JaasTheme.typography.secondary,
                color = MaterialTheme.colorScheme.onSurface
              )
            }
            IconButton(onClick = { viewModel.dismissStatusMessage() }) {
              Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
            }
          }
        }
      }
    }

    // Resolving Spinner
    if (state.isResolving) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xl),
          contentAlignment = Alignment.Center
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
          ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Text(
              text = "Connecting to public media endpoint...",
              style = JaasTheme.typography.secondary,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
    }

    // Single Result Card
    when (val res = state.singleResult) {
      is SocialResolutionResult.Success -> {
        val meta = res.metadata
        item {
          PremiumGlassCard(
            modifier = Modifier.fillMaxWidth(),
            elevated = true
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
              // Header & Platform
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                PremiumStatusChip(
                  label = meta.platform.displayName,
                  leadingIcon = meta.platform.icon,
                  tone = PremiumStatusTone.Success
                )
                PremiumStatusChip(
                  label = "Authorized",
                  leadingIcon = Icons.Default.CheckCircle,
                  tone = PremiumStatusTone.Success
                )
              }

              // Thumbnail and metadata preview
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
              ) {
                if (!meta.thumbnailUrl.isNullOrBlank()) {
                  Box(
                    modifier = Modifier
                      .size(width = 110.dp, height = 80.dp)
                      .clip(RoundedCornerShape(radius.buttonSmall))
                      .background(colors.glassSurfaceElevated),
                    contentAlignment = Alignment.Center
                  ) {
                    AsyncImage(
                      model = meta.thumbnailUrl,
                      contentDescription = "Thumbnail",
                      contentScale = ContentScale.Crop,
                      modifier = Modifier.fillMaxSize()
                    )
                  }
                } else {
                  Box(
                    modifier = Modifier
                      .size(width = 80.dp, height = 80.dp)
                      .clip(RoundedCornerShape(radius.buttonSmall))
                      .background(colors.glassSurfaceElevated),
                    contentAlignment = Alignment.Center
                  ) {
                    Icon(
                      imageVector = meta.platform.icon,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(36.dp)
                    )
                  }
                }

                Column(
                  modifier = Modifier.weight(1f),
                  verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  Text(
                    text = meta.title,
                    style = JaasTheme.typography.button,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                  )
                  if (!meta.author.isNullOrBlank()) {
                    Text(
                      text = "Author: ${meta.author}",
                      style = JaasTheme.typography.metadata,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1
                    )
                  }
                  if (meta.durationSeconds != null && meta.durationSeconds > 0) {
                    val mins = meta.durationSeconds / 60
                    val secs = meta.durationSeconds % 60
                    Text(
                      text = "Duration: %02d:%02d".format(mins, secs),
                      style = JaasTheme.typography.metadata,
                      color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                  }
                }
              }

              // Quality / Format Options Selection
              if (meta.formats.isNotEmpty()) {
                Text(
                  text = "Available Formats & Quality",
                  style = JaasTheme.typography.navLabel,
                  color = MaterialTheme.colorScheme.onSurface
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  meta.formats.forEachIndexed { idx, format ->
                    val isSelected = state.selectedFormatIndex == idx
                    val sizeLabel = if (format.fileSizeBytes > 0) {
                      " (${format.fileSizeBytes / (1024 * 1024)} MB)"
                    } else ""

                    Surface(
                      shape = RoundedCornerShape(radius.chip),
                      color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (colors.isDark) 0.72f else 1f) else colors.glassSurface,
                      border = if (isSelected) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                      } else {
                        BorderStroke(1.dp, colors.glassBorder)
                      },
                      modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.selectFormat(idx) }
                        .testTag("format_item_$idx")
                    ) {
                      Row(
                        modifier = Modifier
                          .fillMaxWidth()
                          .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                      ) {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                          RadioButton(
                            selected = isSelected,
                            onClick = { viewModel.selectFormat(idx) }
                          )
                          Text(
                            text = "${format.label}$sizeLabel",
                            style = JaasTheme.typography.secondary,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                          )
                        }

                        if (!format.resolution.isNullOrBlank()) {
                          Surface(
                            shape = RoundedCornerShape(radius.chip),
                            color = colors.heroBadge
                          ) {
                            Text(
                              text = format.resolution,
                              style = JaasTheme.typography.metadata,
                              color = colors.heroOnContainer,
                              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                          }
                        }
                      }
                    }
                  }
                }
              }

              // Custom filename and subfolder inputs
              TextField(
                value = state.customFileName,
                onValueChange = { viewModel.updateCustomFileName(it) },
                label = { Text("Filename") },
                shape = RoundedCornerShape(radius.buttonSmall),
                colors = TextFieldDefaults.colors(
                  focusedContainerColor = colors.glassSurfaceElevated,
                  unfocusedContainerColor = colors.glassSurface,
                  focusedIndicatorColor = Color.Transparent,
                  unfocusedIndicatorColor = Color.Transparent
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
              )

              TextField(
                value = state.customSubfolder,
                onValueChange = { viewModel.updateCustomSubfolder(it) },
                label = { Text("Destination Subfolder (Optional)") },
                shape = RoundedCornerShape(radius.buttonSmall),
                colors = TextFieldDefaults.colors(
                  focusedContainerColor = colors.glassSurfaceElevated,
                  unfocusedContainerColor = colors.glassSurface,
                  focusedIndicatorColor = Color.Transparent,
                  unfocusedIndicatorColor = Color.Transparent
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
              )

              if (state.isDuplicate) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = colors.errorContainer,
                    modifier = Modifier.size(16.dp)
                  )
                  Text(
                    text = "This item is already active in your download queue.",
                    style = JaasTheme.typography.metadata,
                    color = colors.errorContainer
                  )
                }
              }

              // Actions
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
              ) {
                PremiumGlassButton(
                  text = "Download Now",
                  leadingIcon = Icons.Default.Download,
                  onClick = { viewModel.enqueueCurrentDownload() },
                  style = PremiumButtonStyle.Primary,
                  modifier = Modifier
                    .weight(1f)
                    .testTag("social_download_now_button")
                )

                PremiumGlassButton(
                  text = "Open Web",
                  leadingIcon = Icons.Default.OpenInBrowser,
                  onClick = { onOpenBrowser(meta.originalUrl) },
                  style = PremiumButtonStyle.Glass,
                  modifier = Modifier.testTag("social_open_web_button")
                )
              }
            }
          }
        }
      }

      is SocialResolutionResult.Restricted -> {
        item {
          PremiumGlassCard(
            modifier = Modifier.fillMaxWidth(),
            elevated = true
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                PremiumStatusChip(
                  label = res.platform.displayName,
                  leadingIcon = res.platform.icon,
                  tone = PremiumStatusTone.Neutral
                )
                PremiumStatusChip(
                  label = "Policy Restricted",
                  leadingIcon = Icons.Default.Shield,
                  tone = PremiumStatusTone.Error
                )
              }

              Text(
                text = "Direct Media Download Restricted",
                style = JaasTheme.typography.button,
                color = MaterialTheme.colorScheme.onSurface
              )

              Text(
                text = res.message,
                style = JaasTheme.typography.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )

              HorizontalDivider(color = colors.glassBorder)

              Text(
                text = "JAAS Download Pro complies with platform Terms of Service and Google Play Developer Policies. Direct extraction of private, DRM-protected, or restricted streams is disabled.",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )

              PremiumGlassButton(
                text = "Open Link in Browser",
                leadingIcon = Icons.Default.OpenInBrowser,
                onClick = { onOpenBrowser(res.originalUrl) },
                style = PremiumButtonStyle.Primary,
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("social_restricted_open_browser")
              )
            }
          }
        }
      }

      is SocialResolutionResult.Error -> {
        item {
          PremiumGlassCard(
            modifier = Modifier.fillMaxWidth(),
            elevated = true
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                PremiumStatusChip(
                  label = res.platform.displayName,
                  leadingIcon = res.platform.icon,
                  tone = PremiumStatusTone.Neutral
                )
                PremiumStatusChip(
                  label = "Unsupported / Error",
                  leadingIcon = Icons.Default.Error,
                  tone = PremiumStatusTone.Error
                )
              }

              Text(
                text = res.message,
                style = JaasTheme.typography.secondary,
                color = MaterialTheme.colorScheme.error
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
              ) {
                PremiumGlassButton(
                  text = "Retry",
                  leadingIcon = Icons.Default.Refresh,
                  onClick = { viewModel.resolveSingleUrl() },
                  style = PremiumButtonStyle.Primary,
                  modifier = Modifier.weight(1f)
                )

                PremiumGlassButton(
                  text = "Open in Browser",
                  leadingIcon = Icons.Default.OpenInBrowser,
                  onClick = { onOpenBrowser(res.originalUrl) },
                  style = PremiumButtonStyle.Glass,
                  modifier = Modifier.weight(1f)
                )
              }
            }
          }
        }
      }

      null -> {
        // Welcome guidance when no search performed yet
        item {
          PremiumGlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
              Text(
                text = "Supported Sources",
                style = JaasTheme.typography.button,
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = "Wikimedia Commons · Internet Archive · Reddit · Direct media URLs",
                style = JaasTheme.typography.secondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }
      }
    }

    // Policy and Safety Footer
    item {
      ComplianceNoticeFooter()
    }
  }
}

@Composable
private fun BatchImportContent(
  state: SocialMediaUiState,
  viewModel: SocialMediaViewModel,
  onOpenBrowser: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = JaasTheme.colors
  val spacing = JaasTheme.spacing
  val radius = JaasTheme.radius
  val context = LocalContext.current

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .testTag("batch_import_scroll"),
    contentPadding = PaddingValues(
      start = spacing.screenHorizontal,
      end = spacing.screenHorizontal,
      top = spacing.sm,
      bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 96.dp
    ),
    verticalArrangement = Arrangement.spacedBy(spacing.md)
  ) {
    // Batch Input Card
    item {
      PremiumGlassCard(
        modifier = Modifier.fillMaxWidth(),
        elevated = true
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
          PremiumSectionHeader(
            title = "Batch URL Import",
            subtitle = "One URL per line"
          )

          TextField(
            value = state.batchInput,
            onValueChange = { viewModel.updateBatchInput(it) },
            placeholder = {
              Text("https://commons.wikimedia.org/wiki/File:...\nhttps://archive.org/details/...\nhttps://example.com/video.mp4")
            },
            shape = RoundedCornerShape(radius.buttonSmall),
            colors = TextFieldDefaults.colors(
              focusedContainerColor = colors.glassSurfaceElevated,
              unfocusedContainerColor = colors.glassSurface,
              focusedIndicatorColor = Color.Transparent,
              unfocusedIndicatorColor = Color.Transparent
            ),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 120.dp, max = 220.dp)
              .testTag("batch_text_input")
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
          ) {
            PremiumGlassButton(
              text = "Paste URLs",
              leadingIcon = Icons.Default.ContentPaste,
              onClick = { viewModel.pasteFromClipboard(context) },
              style = PremiumButtonStyle.Glass,
              modifier = Modifier.weight(1f)
            )

            PremiumGlassButton(
              text = if (state.isProcessingBatch) "Processing..." else "Process Batch",
              leadingIcon = if (state.isProcessingBatch) null else Icons.Default.PlaylistAddCheck,
              onClick = { viewModel.parseAndResolveBatch() },
              enabled = state.batchInput.isNotBlank() && !state.isProcessingBatch,
              style = PremiumButtonStyle.Primary,
              modifier = Modifier
                .weight(1f)
                .testTag("batch_process_button")
            )
          }
        }
      }
    }

    // Batch Items Section
    if (state.batchItems.isNotEmpty()) {
      val readyCount = state.batchItems.count { it.status == BatchItemStatus.READY }
      val restrictedCount = state.batchItems.count { it.status == BatchItemStatus.RESTRICTED }
      val errorCount = state.batchItems.count { it.status == BatchItemStatus.ERROR }
      val selectedCount = state.batchItems.count { it.selected && it.status == BatchItemStatus.READY }

      item {
        PremiumGlassCard(modifier = Modifier.fillMaxWidth()) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "Batch Items (${state.batchItems.size})",
                style = JaasTheme.typography.button,
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = "$selectedCount Ready Selected",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
              )
            }

            // Filter chips
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              FilterChip(
                selected = state.batchFilter == BatchFilter.ALL,
                onClick = { viewModel.setBatchFilter(BatchFilter.ALL) },
                label = { Text("All (${state.batchItems.size})") }
              )
              FilterChip(
                selected = state.batchFilter == BatchFilter.READY,
                onClick = { viewModel.setBatchFilter(BatchFilter.READY) },
                label = { Text("Ready ($readyCount)") }
              )
              FilterChip(
                selected = state.batchFilter == BatchFilter.RESTRICTED,
                onClick = { viewModel.setBatchFilter(BatchFilter.RESTRICTED) },
                label = { Text("Restricted ($restrictedCount)") }
              )
              if (errorCount > 0) {
                FilterChip(
                  selected = state.batchFilter == BatchFilter.ERROR,
                  onClick = { viewModel.setBatchFilter(BatchFilter.ERROR) },
                  label = { Text("Error ($errorCount)") }
                )
              }
            }

            // Quick Selection buttons
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
              TextButton(onClick = { viewModel.selectAll(BatchFilter.READY) }) {
                Text("Select All Ready")
              }
              TextButton(onClick = { viewModel.deselectAll() }) {
                Text("Deselect All")
              }
            }

            // Main Queue Action Button
            PremiumGlassButton(
              text = "Queue Selected ($selectedCount)",
              leadingIcon = Icons.Default.Download,
              onClick = { viewModel.enqueueSelectedBatch() },
              enabled = selectedCount > 0,
              style = PremiumButtonStyle.Primary,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("batch_queue_selected_button")
            )
          }
        }
      }

      val displayedItems = state.batchItems.filter { item ->
        when (state.batchFilter) {
          BatchFilter.ALL -> true
          BatchFilter.READY -> item.status == BatchItemStatus.READY
          BatchFilter.RESTRICTED -> item.status == BatchItemStatus.RESTRICTED
          BatchFilter.ERROR -> item.status == BatchItemStatus.ERROR
        }
      }

      items(displayedItems, key = { it.id }) { item ->
        BatchItemCard(
          item = item,
          onToggleSelect = { viewModel.toggleItemSelection(item.id) },
          onOpenBrowser = onOpenBrowser
        )
      }
    }

    item {
      ComplianceNoticeFooter()
    }
  }
}

@Composable
private fun BatchItemCard(
  item: BatchSocialItem,
  onToggleSelect: () -> Unit,
  onOpenBrowser: (String) -> Unit
) {
  val colors = JaasTheme.colors
  val radius = JaasTheme.radius

  val tone = when (item.status) {
    BatchItemStatus.READY -> PremiumStatusTone.Success
    BatchItemStatus.RESTRICTED -> PremiumStatusTone.Neutral
    BatchItemStatus.ERROR -> PremiumStatusTone.Error
    BatchItemStatus.PENDING, BatchItemStatus.RESOLVING -> PremiumStatusTone.Neutral
  }

  Surface(
    shape = RoundedCornerShape(radius.card),
    color = if (colors.isGlassTheme) colors.glassSurfaceElevated else colors.surfaceContainer,
    border = BorderStroke(1.dp, colors.glassBorder),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("batch_item_${item.id}")
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      if (item.status == BatchItemStatus.READY) {
        Checkbox(
          checked = item.selected,
          onCheckedChange = { onToggleSelect() }
        )
      } else {
        Icon(
          imageVector = item.platform.icon,
          contentDescription = null,
          tint = if (item.status == BatchItemStatus.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(24.dp)
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp)
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          PremiumStatusChip(
            label = item.platform.badgeLabel,
            tone = tone
          )
          if (item.isDuplicate) {
            Text(
              text = "Duplicate",
              style = JaasTheme.typography.metadata,
              color = colors.onErrorContainer
            )
          }
        }

        Text(
          text = item.displayTitle,
          style = JaasTheme.typography.button,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )

        Text(
          text = item.url,
          style = JaasTheme.typography.metadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      if (item.status == BatchItemStatus.RESTRICTED) {
        IconButton(onClick = { onOpenBrowser(item.url) }) {
          Icon(Icons.Default.OpenInBrowser, contentDescription = "Open in browser")
        }
      }
    }
  }
}

@Composable
private fun ComplianceNoticeFooter() {
  val colors = JaasTheme.colors
  val radius = JaasTheme.radius

  Surface(
    shape = RoundedCornerShape(radius.chip),
    color = colors.heroBadge.copy(alpha = 0.6f),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Icon(
        imageVector = Icons.Default.Shield,
        contentDescription = null,
        tint = colors.heroOnContainer,
        modifier = Modifier.size(20.dp)
      )
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = "Platform Terms & Copyright Compliance",
          style = JaasTheme.typography.navLabel,
          color = colors.heroOnContainer
        )
        Text(
          text = "Public domain, Creative Commons, and authorized endpoints only. Login walls and DRM are not bypassed.",
          style = JaasTheme.typography.metadata,
          color = colors.heroOnContainer.copy(alpha = 0.85f)
        )
      }
    }
  }
}
