package com.example.ui.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.net.Uri
import com.example.R
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import com.example.ui.components.ExpressiveLinearProgressBar
import com.example.ui.components.PremiumButtonStyle
import com.example.ui.components.PremiumGlassButton
import com.example.ui.components.PremiumGlassCard
import com.example.ui.components.PremiumGlassIconButton
import com.example.ui.components.PremiumSectionHeader
import com.example.ui.main.DownloadUiState
import com.example.ui.settings.LocaleHelper
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.liquidGlassSurfaceDecoration
import kotlin.math.sin

@Composable
fun DashboardScreen(
  state: DownloadUiState,
  onAddClick: () -> Unit,
  onPauseResume: (Long, DownloadStatus) -> Unit,
  onCancel: (Long) -> Unit,
  onDismissDialog: () -> Unit,
  onConfirmAdd: (String, String) -> Unit,
  onConfirmAddDetailed: (
    url: String,
    fileName: String,
    subfolder: String,
    connections: Int,
    startPaused: Boolean,
    wifiOnly: Boolean,
    speedLimitBps: Long
  ) -> Unit = { url, name, _, _, _, _, _ -> onConfirmAdd(url, name) },
  onOpen: (DownloadTaskEntity) -> Unit = {},
  onRename: (DownloadTaskEntity) -> Unit = {},
  onShare: (DownloadTaskEntity) -> Unit = {},
  onRemoveFromList: (Long) -> Unit = {},
  onDeleteFile: (Long) -> Unit = {},
  onChooseTorrentFile: (Uri) -> Unit = {},
  onLocateFile: (DownloadTaskEntity) -> Unit = {},
  onOpenTorrentDetails: (Long) -> Unit = {},
  onOpenSocialMedia: () -> Unit = {}
) {
  val colors = JaasTheme.colors
  val spacing = JaasTheme.spacing
  val radius = JaasTheme.radius
  val elevation = JaasTheme.elevation

  val formattedStorage = remember(state.totalDownloadedBytes) {
    formatBytes(state.totalDownloadedBytes)
  }
  val speedDisplayUnit = state.settings.speedDisplayUnit
  val formattedSpeedValue = remember(state.totalSpeedBps, speedDisplayUnit) {
    if (state.totalSpeedBps <= 0L) "0"
    else {
      val formatted = LocaleHelper.formatSpeedWithUnit(state.totalSpeedBps, speedDisplayUnit)
      formatted.replace(Regex("[^0-9.]"), "").trim().ifEmpty { "0" }
    }
  }
  val speedUnitLabel = remember(state.totalSpeedBps, speedDisplayUnit) {
    if (state.totalSpeedBps <= 0L) {
      when (speedDisplayUnit) {
        "MB_S" -> "MB/s"
        else -> "KB/s"
      }
    } else {
      val formatted = LocaleHelper.formatSpeedWithUnit(state.totalSpeedBps, speedDisplayUnit)
      formatted.replace(Regex("[0-9.]"), "").trim().ifEmpty { "KB/s" }
    }
  }

  val isDownloading = state.totalSpeedBps > 0L ||
    state.activeDownloads.any { it.status == DownloadStatus.DOWNLOADING }
  val isInitializing = state.activeDownloads.any { it.status == DownloadStatus.INITIALIZING }
  val hasRunningTasks = state.activeDownloads.any {
    it.status == DownloadStatus.DOWNLOADING ||
      it.status == DownloadStatus.QUEUED ||
      it.status == DownloadStatus.INITIALIZING ||
      it.status == DownloadStatus.RETRYING
  }

  val infiniteTransition = rememberInfiniteTransition(label = "hero_wave_phase")
  val wavePhase by infiniteTransition.animateFloat(
    initialValue = 0f,
    targetValue = (2f * Math.PI).toFloat(),
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1800, easing = LinearEasing),
      repeatMode = RepeatMode.Restart
    ),
    label = "wave_phase"
  )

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
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 760.dp)
          .testTag("dashboard_list"),
        contentPadding = PaddingValues(
          start = spacing.screenHorizontal,
          end = spacing.screenHorizontal,
          top = spacing.xxs,
          bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
            JaasTheme.bottomNavClearance
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        // Header: App emblem + "JAAS Download Pro" + tonal square Add button (48dp, radius 16dp)
        item {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .statusBarsPadding()
              .padding(top = 2.dp, bottom = 0.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.weight(1f)
            ) {
              val emblemShape = RoundedCornerShape(radius.squircle)
              Box(
                modifier = Modifier
                  .size(36.dp)
                  .clip(emblemShape)
                  .background(
                    Brush.linearGradient(
                      colors = listOf(
                        MaterialTheme.colorScheme.primary,
                        colors.accentSecondary
                      )
                    )
                  )
                  .border(0.75.dp, Color.White.copy(alpha = 0.38f), emblemShape),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  imageVector = Icons.Default.CloudDownload,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.size(JaasTheme.iconSize.md)
                )
              }
              Spacer(modifier = Modifier.width(spacing.sm))
              Text(
                text = stringResource(R.string.app_name),
                style = JaasTheme.typography.sectionHeading,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }

            Row(
              horizontalArrangement = Arrangement.spacedBy(0.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              PremiumGlassIconButton(
                onClick = onOpenSocialMedia,
                icon = Icons.Default.Share,
                contentDescription = "Social Media Grabber",
                isSquircle = true,
                modifier = Modifier.testTag("quick_social_media_button")
              )

              PremiumGlassIconButton(
                onClick = onAddClick,
                icon = Icons.Default.Add,
                contentDescription = "Add download",
                selected = true,
                isSquircle = true,
                modifier = Modifier.testTag("quick_add_button")
              )
            }
          }
        }

        // Tonal Expressive Hero Speed & Storage Card (36dp corners, ~226dp tall)
        item {
          val heroShape = RoundedCornerShape(radius.heroCard)
          val heroStatusText = when {
            isInitializing -> "Connecting"
            isDownloading -> "Downloading"
            state.activeDownloads.isNotEmpty() -> "Queued"
            else -> "Idle"
          }

          val heroGlassColor = if (colors.isDark) {
            colors.heroContainer.copy(alpha = (colors.glassSurfaceAlpha + 0.12f).coerceIn(0.40f, 0.70f))
          } else {
            colors.heroContainer.copy(alpha = 0.92f)
          }
          val heroBorder = BorderStroke(
            width = if (colors.isDark) 0.9.dp else elevation.glassBorderWidth,
            brush = Brush.linearGradient(
              colors = if (colors.isDark) {
                listOf(
                  Color.White.copy(alpha = 0.38f),
                  MaterialTheme.colorScheme.primary.copy(alpha = 0.50f),
                  colors.accentSecondary.copy(alpha = 0.28f)
                )
              } else {
                listOf(
                  Color.White.copy(alpha = 0.48f),
                  colors.heroWave.copy(alpha = 0.30f)
                )
              },
              start = Offset.Zero,
              end = Offset(900f, 500f)
            )
          )

          Surface(
            shape = heroShape,
            color = heroGlassColor,
            tonalElevation = elevation.none,
            shadowElevation = elevation.none,
            border = heroBorder,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 124.dp)
              .shadow(
                elevation = if (colors.isDark) 6.dp else 2.dp,
                shape = heroShape,
                ambientColor = Color.Black.copy(alpha = 0.4f),
                spotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (colors.isDark) 0.30f else 0.12f)
              )
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 124.dp)
                .liquidGlassSurfaceDecoration(
                  shape = heroShape,
                  accentColor = MaterialTheme.colorScheme.primary,
                  isDark = colors.isDark,
                  glowAlpha = if (colors.isDark) 0.22f else 0.10f,
                  specularIntensity = if (colors.isDark) 0.30f else 0.20f,
                  nestingDepth = 0
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(
                    text = stringResource(R.string.current_speed_label),
                    style = JaasTheme.typography.secondary,
                    color = colors.heroMutedText
                  )
                  Surface(
                    shape = RoundedCornerShape(radius.chip),
                    color = if (colors.isDark) colors.heroBadge.copy(alpha = 0.65f) else colors.heroBadge,
                    border = if (colors.isDark) {
                      BorderStroke(0.75.dp, colors.heroWave.copy(alpha = 0.38f))
                    } else null,
                    tonalElevation = elevation.none,
                    shadowElevation = elevation.none
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                      if (isDownloading || isInitializing) {
                        Box(
                          modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(colors.heroOnContainer)
                        )
                      }
                      Text(
                        text = heroStatusText,
                        style = JaasTheme.typography.navLabel,
                        color = colors.heroOnContainer,
                        maxLines = 1
                      )
                    }
                  }
                }

                Row(
                  verticalAlignment = Alignment.Bottom,
                  horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                  Text(
                    text = formattedSpeedValue,
                    style = JaasTheme.typography.dashboardNumber,
                    color = colors.heroOnContainer,
                    maxLines = 1
                  )
                  Text(
                    text = speedUnitLabel,
                    style = JaasTheme.typography.sectionHeading,
                    color = colors.heroMutedText,
                    modifier = Modifier.padding(bottom = 5.dp),
                    maxLines = 1
                  )
                }

                // Sine wave speed indicator in light purple
                Canvas(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                ) {
                  val width = size.width
                  val height = size.height
                  val activePhase = if (isDownloading) wavePhase else 0f
                  val amplitude = if (isDownloading) height * 0.36f else height * 0.20f
                  val path = Path().apply {
                    val steps = 48
                    for (i in 0..steps) {
                      val x = (i.toFloat() / steps) * width
                      val angle = (i.toFloat() / steps) * (Math.PI * 5.0).toFloat() + activePhase
                      val y = height / 2f + sin(angle.toDouble()).toFloat() * amplitude
                      if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                  }
                  drawPath(
                    path = path,
                    color = colors.heroWave,
                    style = Stroke(width = 4.0f, cap = StrokeCap.Round)
                  )
                }

                AnimatedVisibility(
                  visible = state.activeDownloads.isNotEmpty() && state.overallActiveProgress > 0f,
                  enter = fadeIn(),
                  exit = fadeOut()
                ) {
                  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                      Text(
                        text = "Queue progress",
                        style = JaasTheme.typography.metadata,
                        color = colors.heroMutedText
                      )
                      Text(
                        text = "${(state.overallActiveProgress * 100).toInt()}%",
                        style = JaasTheme.typography.navLabel,
                        color = colors.heroOnContainer
                      )
                    }
                    ExpressiveLinearProgressBar(
                      progress = state.overallActiveProgress,
                      barColor = colors.heroWave,
                      trackColor = colors.heroBadge,
                      barHeight = 5.dp,
                      showStopDot = false
                    )
                  }
                }
              }

              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HorizontalDivider(
                  color = colors.heroOnContainer.copy(alpha = 0.16f)
                )

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                      text = stringResource(R.string.total_storage_label),
                      style = JaasTheme.typography.secondary,
                      color = colors.heroMutedText
                    )
                    if (state.totalUploadSpeedBps > 0L) {
                      Text(
                        text = "Upload ${LocaleHelper.formatSpeedWithUnit(state.totalUploadSpeedBps, speedDisplayUnit)}",
                        style = JaasTheme.typography.metadata,
                        color = colors.heroMutedText
                      )
                    }
                  }
                  Text(
                    text = formattedStorage,
                    style = JaasTheme.typography.sectionHeading,
                    color = colors.heroOnContainer
                  )
                }
              }
            }
          }
        }

        // Three Equal Tonal Stat Tiles: Active, Completed, Failed
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            StatCard(
              title = stringResource(R.string.active_label),
              value = state.activeDownloads.size.toString(),
              icon = Icons.Default.Download,
              containerColor = MaterialTheme.colorScheme.primaryContainer,
              contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.weight(1f)
            )
            StatCard(
              title = stringResource(R.string.completed_label),
              value = state.completedDownloads.size.toString(),
              icon = Icons.Default.CheckCircle,
              containerColor = colors.successContainer,
              contentColor = colors.onSuccessContainer,
              modifier = Modifier.weight(1f)
            )
            StatCard(
              title = stringResource(R.string.failed_label),
              value = state.failedDownloads.size.toString(),
              icon = Icons.Default.Error,
              containerColor = colors.errorContainer,
              contentColor = colors.onErrorContainer,
              modifier = Modifier.weight(1f)
            )
          }
        }

        // Section Header: Active queue (n) + Pause/Resume quick toggle when queue is populated
        item {
          PremiumSectionHeader(
            title = "Active queue (${state.activeDownloads.size})",
            trailingContent = if (state.activeDownloads.isNotEmpty()) {
              {
                val toggleLabel = if (hasRunningTasks) "Pause all" else "Resume all"
                val toggleIcon = if (hasRunningTasks) Icons.Default.Pause else Icons.Default.PlayArrow
                PremiumGlassButton(
                  text = toggleLabel,
                  leadingIcon = toggleIcon,
                  style = PremiumButtonStyle.Glass,
                  onClick = {
                    state.activeDownloads.forEach { task ->
                      val isRunning = task.status == DownloadStatus.DOWNLOADING ||
                        task.status == DownloadStatus.QUEUED ||
                        task.status == DownloadStatus.INITIALIZING ||
                        task.status == DownloadStatus.RETRYING
                      if (hasRunningTasks && isRunning) {
                        onPauseResume(task.id, task.status)
                      } else if (!hasRunningTasks && task.status == DownloadStatus.PAUSED) {
                        onPauseResume(task.id, task.status)
                      }
                    }
                  }
                )
              }
            } else null,
            modifier = Modifier.padding(top = spacing.xxs)
          )
        }

        // Initializing / loading banner when downloads are starting
        if (isInitializing) {
          item {
            PremiumGlassCard(
              elevated = true,
              highlighted = true,
              contentPadding = PaddingValues(horizontal = spacing.cardPadding, vertical = spacing.md)
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
              ) {
                CircularProgressIndicator(
                  modifier = Modifier.size(20.dp),
                  strokeWidth = 2.5.dp,
                  color = MaterialTheme.colorScheme.primary
                )
                Text(
                  text = "Preparing download connection",
                  style = JaasTheme.typography.cardTitle,
                  color = MaterialTheme.colorScheme.onSurface
                )
              }
            }
          }
        }

        // Queue items or polished Liquid Glass empty state card
        if (state.activeDownloads.isEmpty()) {
          item {
            PremiumGlassCard(
              elevated = true,
              contentPadding = PaddingValues(horizontal = spacing.md, vertical = 16.dp)
            ) {
              Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
              ) {
                val badgeShape = RoundedCornerShape(radius.chip)
                Box(
                  modifier = Modifier
                    .size(40.dp)
                    .clip(badgeShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                  contentAlignment = Alignment.Center
                ) {
                  Icon(
                    imageVector = Icons.Default.DownloadDone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(JaasTheme.iconSize.lg)
                  )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                  text = stringResource(R.string.no_active_downloads),
                  style = JaasTheme.typography.cardTitle,
                  color = MaterialTheme.colorScheme.onSurface
                )
              }
            }
          }
        } else {
          items(state.activeDownloads, key = { it.id }) { task ->
            DownloadTaskCard(
              task = task,
              runtimeInfo = state.runtimeInfo[task.id],
              segments = state.segmentsByTask[task.id].orEmpty(),
              speedDisplayUnit = state.settings.speedDisplayUnit,
              onPauseResume = { onPauseResume(task.id, task.status) },
              onCancel = { onCancel(task.id) },
              onOpen = { onOpen(task) },
              onRename = { onRename(task) },
              onShare = { onShare(task) },
              onRemoveFromList = { onRemoveFromList(task.id) },
              onDeleteFile = { onDeleteFile(task.id) },
              isFileMissing = task.id in state.missingFileTaskIds,
              onLocateFile = { onLocateFile(task) },
              onOpenTorrentDetails = { onOpenTorrentDetails(task.id) }
            )
          }
        }
      }
    }

    if (state.isAddDialogVisible) {
      AddDownloadDialog(
        settings = state.settings,
        onDismiss = onDismissDialog,
        onStartDownload = { url, name, subfolder, connections, startPaused, wifiOnly, speedLimit ->
          onConfirmAddDetailed(url, name, subfolder, connections, startPaused, wifiOnly, speedLimit)
        },
        onChooseTorrentFile = onChooseTorrentFile
      )
    }
  }
}

@Composable
fun StatCard(
  title: String,
  value: String,
  icon: ImageVector,
  containerColor: Color,
  contentColor: Color,
  modifier: Modifier = Modifier
) {
  val colors = JaasTheme.colors
  val radius = JaasTheme.radius
  val elevation = JaasTheme.elevation
  val cardShape = RoundedCornerShape(radius.card)

  val statColor = if (colors.isGlassTheme) {
    containerColor.copy(alpha = if (colors.isDark) 0.44f else 0.78f)
  } else containerColor
  val statBorder = if (colors.isGlassTheme) {
    BorderStroke(
      elevation.glassBorderWidth,
      Brush.linearGradient(
        colors = listOf(
          Color.White.copy(alpha = if (colors.isDark) 0.26f else 0.42f),
          contentColor.copy(alpha = if (colors.isDark) 0.34f else 0.22f)
        )
      )
    )
  } else null

  Surface(
    shape = cardShape,
    color = statColor,
    tonalElevation = elevation.none,
    shadowElevation = elevation.none,
    border = statBorder,
    modifier = modifier.heightIn(min = 58.dp)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .then(
          if (colors.isGlassTheme) {
            Modifier.liquidGlassSurfaceDecoration(
              shape = cardShape,
              accentColor = contentColor,
              isDark = colors.isDark,
              glowAlpha = if (colors.isDark) 0.12f else 0.04f,
              specularIntensity = if (colors.isDark) 0.22f else 0.22f,
              nestingDepth = 0
            )
          } else Modifier
        )
        .padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Icon(
          imageVector = icon,
          contentDescription = title,
          tint = contentColor,
          modifier = Modifier.size(JaasTheme.iconSize.sm)
        )
        Text(
          text = value,
          style = JaasTheme.typography.statNumber,
          color = contentColor,
          maxLines = 1
        )
      }
      Text(
        text = title,
        style = JaasTheme.typography.metadata,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}
