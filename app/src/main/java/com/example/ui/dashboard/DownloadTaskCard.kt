package com.example.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.entity.DownloadSegmentEntity
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import com.example.ui.components.ExpressiveLinearProgressBar
import com.example.ui.components.PremiumGlassIconButton
import com.example.ui.components.PremiumStatusChip
import com.example.ui.components.PremiumStatusTone
import com.example.ui.main.DownloadRuntimeInfo
import com.example.ui.settings.LocaleHelper
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.liquidGlassSurfaceDecoration

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadTaskCard(
  task: DownloadTaskEntity,
  onPauseResume: () -> Unit,
  onCancel: () -> Unit,
  runtimeInfo: DownloadRuntimeInfo? = null,
  segments: List<DownloadSegmentEntity> = emptyList(),
  onRetry: (() -> Unit)? = null,
  speedDisplayUnit: String = "AUTO",
  onOpen: () -> Unit = {},
  onRename: () -> Unit = {},
  onShare: () -> Unit = {},
  onRemoveFromList: () -> Unit = {},
  onDeleteFile: () -> Unit = {},
  isSelected: Boolean = false,
  isSelectionMode: Boolean = false,
  onSelectToggle: () -> Unit = {},
  isFileMissing: Boolean = false,
  onLocateFile: () -> Unit = {},
  onOpenTorrentDetails: (() -> Unit)? = null
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val colors = JaasTheme.colors
  val radius = JaasTheme.radius
  val elevation = JaasTheme.elevation

  val rawProgress = if (task.fileSize > 0L) {
    (task.downloadedBytes.toFloat() / task.fileSize.toFloat()).coerceIn(0f, 1f)
  } else if (task.status == DownloadStatus.COMPLETED) 1f else 0f

  val formattedSize = if (task.fileSize > 0) formatBytes(task.fileSize) else "Unknown size"
  val formattedDownloaded = formatBytes(task.downloadedBytes)

  val speedBps = runtimeInfo?.speedBps ?: 0L
  val uploadSpeedBps = runtimeInfo?.uploadSpeedBps ?: 0L
  val speedText = if (speedBps > 0L || uploadSpeedBps > 0L) {
    val downStr = if (speedBps > 0L) "↓ ${LocaleHelper.formatSpeedWithUnit(speedBps, speedDisplayUnit)}" else ""
    val upStr = if (uploadSpeedBps > 0L) "↑ ${LocaleHelper.formatSpeedWithUnit(uploadSpeedBps, speedDisplayUnit)}" else ""
    listOf(downStr, upStr).filter { it.isNotBlank() }.joinToString(" · ")
  } else when (task.status) {
    DownloadStatus.DOWNLOADING -> "0 B/s"
    DownloadStatus.PAUSED -> "Paused"
    DownloadStatus.COMPLETED -> when {
      isFileMissing -> "File missing"
      task.isSeeding -> "Seeding"
      else -> formattedSize
    }
    DownloadStatus.FAILED -> "Failed"
    DownloadStatus.CANCELLED -> "Cancelled"
    else -> "Waiting"
  }

  val connCount = runtimeInfo?.activeConnections?.takeIf { it > 0 } ?: task.connectionCount
  val etaText = if (task.status == DownloadStatus.DOWNLOADING && runtimeInfo?.etaSeconds != null && runtimeInfo.etaSeconds > 0L) {
    " · ETA ${formatEta(runtimeInfo.etaSeconds)}"
  } else ""

  val sizeLine = if (task.status == DownloadStatus.COMPLETED) {
    formattedSize
  } else {
    "$formattedDownloaded / $formattedSize"
  }

  val isNetworkWait = !task.errorMessage.isNullOrBlank() && (
    task.errorMessage.contains("internet", ignoreCase = true) ||
      task.errorMessage.contains("Wi-Fi", ignoreCase = true) ||
      task.errorMessage.contains("network", ignoreCase = true) ||
      task.errorMessage.contains("metered", ignoreCase = true) ||
      task.errorMessage.contains("Mobile data", ignoreCase = true)
    )

  val (statusTone, statusLabel) = when {
    isNetworkWait && task.status != DownloadStatus.COMPLETED -> PremiumStatusTone.Waiting to "Waiting"
    task.status == DownloadStatus.COMPLETED && isFileMissing -> PremiumStatusTone.Error to "File missing"
    task.status == DownloadStatus.COMPLETED -> PremiumStatusTone.Success to "Completed"
    task.status == DownloadStatus.CANCELLED -> PremiumStatusTone.Error to "Cancelled"
    task.status == DownloadStatus.FAILED -> PremiumStatusTone.Error to "Failed"
    task.status == DownloadStatus.DOWNLOADING -> PremiumStatusTone.Active to "Downloading"
    task.status == DownloadStatus.PAUSED -> PremiumStatusTone.Neutral to "Paused"
    task.status == DownloadStatus.QUEUED -> PremiumStatusTone.Active to "Queued"
    task.status == DownloadStatus.INITIALIZING -> PremiumStatusTone.Active to "Starting"
    task.status == DownloadStatus.RETRYING -> PremiumStatusTone.Active to "Retrying"
    else -> PremiumStatusTone.Neutral to "Pending"
  }

  val barColor = when {
    isNetworkWait -> colors.tealWaiting
    task.status == DownloadStatus.COMPLETED && isFileMissing -> colors.onErrorContainer
    task.status == DownloadStatus.COMPLETED -> colors.onSuccessContainer
    task.status == DownloadStatus.CANCELLED || task.status == DownloadStatus.FAILED -> colors.onErrorContainer
    else -> MaterialTheme.colorScheme.primary
  }

  val isActiveVisual = task.status == DownloadStatus.DOWNLOADING || isSelected
  val cardContainer = when {
    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (colors.isDark) 0.42f else 0.55f)
    colors.isGlassTheme -> if (isActiveVisual) colors.glassSurfaceElevated else colors.glassSurface
    else -> colors.surfaceContainer
  }
  val borderStroke = when {
    isSelected -> BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary)
    colors.isGlassTheme -> BorderStroke(elevation.glassBorderWidth, if (isActiveVisual) colors.glassBorderStrong.copy(alpha = 0.65f) else colors.glassBorder.copy(alpha = 0.45f))
    colors.isDark -> BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.18f))
    else -> null
  }

  val cardShape = RoundedCornerShape(radius.card)
  val glassDeco = if (colors.isGlassTheme) {
    Modifier.liquidGlassSurfaceDecoration(
      shape = cardShape,
      accentColor = MaterialTheme.colorScheme.primary,
      isDark = colors.isDark,
      specularIntensity = 0.22f
    )
  } else {
    Modifier
  }

  Surface(
    shape = cardShape,
    color = cardContainer,
    tonalElevation = elevation.none,
    shadowElevation = elevation.none,
    border = borderStroke,
    modifier = Modifier
      .fillMaxWidth()
      .clip(cardShape)
      .then(glassDeco)
      .combinedClickable(
        onClick = {
          if (isSelectionMode) {
            onSelectToggle()
          } else if (task.isTorrent && onOpenTorrentDetails != null) {
            onOpenTorrentDetails()
          } else if (task.status == DownloadStatus.COMPLETED) {
            if (isFileMissing) onLocateFile() else onOpen()
          } else if (task.status == DownloadStatus.CANCELLED || task.status == DownloadStatus.FAILED) {
            menuExpanded = true
          }
        },
        onLongClick = { onSelectToggle() }
      )
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 9.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        if (isSelectionMode) {
          Checkbox(
            checked = isSelected,
            onCheckedChange = { onSelectToggle() }
          )
        }

        val iconBg = when {
          isNetworkWait -> colors.tealWaitingContainer
          task.status == DownloadStatus.COMPLETED && isFileMissing -> colors.errorContainer
          task.status == DownloadStatus.COMPLETED -> colors.successContainer
          task.status == DownloadStatus.CANCELLED || task.status == DownloadStatus.FAILED -> colors.errorContainer
          else -> MaterialTheme.colorScheme.primaryContainer
        }
        val iconTint = when {
          isNetworkWait -> colors.tealWaiting
          task.status == DownloadStatus.COMPLETED && isFileMissing -> colors.onErrorContainer
          task.status == DownloadStatus.COMPLETED -> colors.onSuccessContainer
          task.status == DownloadStatus.CANCELLED || task.status == DownloadStatus.FAILED -> colors.onErrorContainer
          else -> MaterialTheme.colorScheme.onPrimaryContainer
        }
        val iconShape = RoundedCornerShape(radius.squircle)
        Box(
          modifier = Modifier
            .size(36.dp)
            .clip(iconShape)
            .background(iconBg),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = resolveFileIcon(task),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(JaasTheme.iconSize.md)
          )
        }

        // File name (Card Title) + Status chip + size text (Small Metadata)
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
          Text(
            text = task.fileName,
            style = JaasTheme.typography.cardTitle,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            PremiumStatusChip(
              label = statusLabel,
              tone = statusTone,
              showDot = task.status == DownloadStatus.DOWNLOADING
            )
            Text(
              text = sizeLine,
              style = JaasTheme.typography.metadata,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false)
            )
          }
        }

        // State-Based 40dp round tonal action button + Overflow Menu
        Box {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp)
          ) {
            if (task.isTorrent && onOpenTorrentDetails != null) {
              PremiumGlassIconButton(
                onClick = onOpenTorrentDetails,
                icon = Icons.Default.Hub,
                contentDescription = "Torrent controls for ${task.fileName}",
                selected = false,
                modifier = Modifier.testTag("btn_torrent_${task.id}")
              )
            }
            when (task.status) {
              DownloadStatus.DOWNLOADING, DownloadStatus.INITIALIZING, DownloadStatus.RETRYING -> {
                PremiumGlassIconButton(
                  onClick = onPauseResume,
                  icon = Icons.Default.Pause,
                  contentDescription = "Pause ${task.fileName}",
                  selected = true
                )
                PremiumGlassIconButton(
                  onClick = { menuExpanded = true },
                  icon = Icons.Default.MoreVert,
                  contentDescription = "More actions for ${task.fileName}",
                  selected = menuExpanded,
                  modifier = Modifier.testTag("btn_menu_${task.id}")
                )
              }
              DownloadStatus.PAUSED, DownloadStatus.QUEUED -> {
                PremiumGlassIconButton(
                  onClick = onPauseResume,
                  icon = Icons.Default.PlayArrow,
                  contentDescription = "Continue ${task.fileName}",
                  selected = false
                )
                PremiumGlassIconButton(
                  onClick = { menuExpanded = true },
                  icon = Icons.Default.MoreVert,
                  contentDescription = "More actions for ${task.fileName}",
                  selected = menuExpanded,
                  modifier = Modifier.testTag("btn_menu_${task.id}")
                )
              }
              DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                if (onRetry != null) {
                  PremiumGlassIconButton(
                    onClick = onRetry,
                    icon = Icons.Default.Refresh,
                    contentDescription = "Retry ${task.fileName}",
                    selected = false
                  )
                } else {
                  PremiumGlassIconButton(
                    onClick = { menuExpanded = true },
                    icon = Icons.Default.MoreVert,
                    contentDescription = "More actions for ${task.fileName}",
                    selected = menuExpanded,
                    modifier = Modifier.testTag("btn_menu_${task.id}")
                  )
                }
              }
              DownloadStatus.COMPLETED -> {
                if (isFileMissing) {
                  PremiumGlassIconButton(
                    onClick = onLocateFile,
                    icon = Icons.Default.FolderOpen,
                    contentDescription = "Locate missing file ${task.fileName}",
                    selected = false,
                    modifier = Modifier.testTag("btn_locate_${task.id}")
                  )
                }
                PremiumGlassIconButton(
                  onClick = { menuExpanded = true },
                  icon = Icons.Default.MoreVert,
                  contentDescription = "More actions for ${task.fileName}",
                  selected = menuExpanded,
                  modifier = Modifier.testTag("btn_menu_${task.id}")
                )
              }
            }
          }

          DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            containerColor = JaasTheme.colors.glassSurfaceElevated
          ) {
            if (task.isTorrent && onOpenTorrentDetails != null) {
              DropdownMenuItem(
                text = { Text("Torrent Controls & Files") },
                leadingIcon = { Icon(Icons.Default.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { menuExpanded = false; onOpenTorrentDetails() }
              )
            }
            when (task.status) {
              DownloadStatus.COMPLETED -> {
                if (isFileMissing) {
                  DropdownMenuItem(
                    text = { Text("Locate File") },
                    leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = { menuExpanded = false; onLocateFile() }
                  )
                }
                DropdownMenuItem(
                  text = { Text("Open") },
                  leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                  onClick = { menuExpanded = false; onOpen() }
                )
                DropdownMenuItem(
                  text = { Text("Rename / Edit") },
                  leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                  onClick = { menuExpanded = false; onRename() }
                )
                DropdownMenuItem(
                  text = { Text("Share") },
                  leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                  onClick = { menuExpanded = false; onShare() }
                )
                DropdownMenuItem(
                  text = { Text("Remove from Downloads List") },
                  leadingIcon = { Icon(Icons.Default.PlaylistRemove, contentDescription = null) },
                  onClick = { menuExpanded = false; onRemoveFromList() }
                )
                DropdownMenuItem(
                  text = { Text("Delete File") },
                  leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                  onClick = { menuExpanded = false; onDeleteFile() }
                )
              }
              DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                if (onRetry != null) {
                  DropdownMenuItem(
                    text = { Text("Retry") },
                    leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                    onClick = { menuExpanded = false; onRetry() }
                  )
                }
                DropdownMenuItem(
                  text = { Text("Remove from List") },
                  leadingIcon = { Icon(Icons.Default.PlaylistRemove, contentDescription = null) },
                  onClick = { menuExpanded = false; onRemoveFromList() }
                )
                DropdownMenuItem(
                  text = { Text("Delete File") },
                  leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                  onClick = { menuExpanded = false; onDeleteFile() }
                )
              }
              else -> {
                DropdownMenuItem(
                  text = { Text(if (task.status == DownloadStatus.DOWNLOADING) "Pause" else "Resume") },
                  leadingIcon = {
                    Icon(
                      if (task.status == DownloadStatus.DOWNLOADING) Icons.Default.Pause else Icons.Default.PlayArrow,
                      contentDescription = null
                    )
                  },
                  onClick = { menuExpanded = false; onPauseResume() }
                )
                DropdownMenuItem(
                  text = { Text("Cancel Download") },
                  leadingIcon = { Icon(Icons.Default.Close, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                  onClick = { menuExpanded = false; onCancel() }
                )
                DropdownMenuItem(
                  text = { Text("Remove Task") },
                  leadingIcon = { Icon(Icons.Default.PlaylistRemove, contentDescription = null) },
                  onClick = { menuExpanded = false; onRemoveFromList() }
                )
              }
            }
          }
        }
      }

      // Compact 7dp expressive progress bar with stop dot
      ExpressiveLinearProgressBar(
        progress = rawProgress,
        barColor = barColor,
        trackColor = colors.track,
        barHeight = 7.dp,
        showStopDot = true
      )

      // Segment mini bars when multi-connection active
      if (segments.size > 1 && task.status != DownloadStatus.COMPLETED) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
          segments.forEach { seg ->
            val segLen = (seg.endByte - seg.startByte + 1L).coerceAtLeast(1L)
            val segProg = (seg.downloadedBytes.toFloat() / segLen.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
              progress = { segProg },
              modifier = Modifier
                .weight(1f)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp)),
              color = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
              trackColor = colors.track
            )
          }
        }
      }

      // Network waiting message in Teal or error / missing file message
      val displayMessage = when {
        task.status == DownloadStatus.COMPLETED && isFileMissing -> "File missing or moved from storage"
        !task.errorMessage.isNullOrBlank() -> task.errorMessage
        else -> null
      }
      if (!displayMessage.isNullOrBlank()) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          if (isNetworkWait) {
            Icon(
              imageVector = Icons.Default.WifiOff,
              contentDescription = null,
              tint = colors.tealWaiting,
              modifier = Modifier.size(15.dp)
            )
          }
          Text(
            text = displayMessage,
            style = JaasTheme.typography.navLabel,
            color = when {
              isNetworkWait -> colors.tealWaiting
              isFileMissing || task.status == DownloadStatus.FAILED || task.status == DownloadStatus.CANCELLED -> colors.onErrorContainer
              else -> MaterialTheme.colorScheme.primary
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
          )
        }
      }

      // Footer row: Progress % & Connections (+ live speed when active) on left, source URL on right
      val leftFooterText = if (task.status == DownloadStatus.DOWNLOADING && speedBps > 0L) {
        "${(rawProgress * 100).toInt()}% · ${connCount}x · $speedText$etaText"
      } else {
        "${(rawProgress * 100).toInt()}% · ${connCount}x"
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = leftFooterText,
          style = if (task.status == DownloadStatus.DOWNLOADING) JaasTheme.typography.navLabel else JaasTheme.typography.metadata,
          color = if (task.status == DownloadStatus.DOWNLOADING) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false)
        )
        Text(
          text = task.url,
          style = JaasTheme.typography.metadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.End,
          modifier = Modifier.weight(1f)
        )
      }
    }
  }
}

private fun resolveFileIcon(task: DownloadTaskEntity): ImageVector {
  if (task.isTorrent) return Icons.Default.Hub
  val ext = task.fileName.substringAfterLast('.', "").lowercase()
  val mime = task.mimeType.lowercase()
  return when {
    ext in setOf("mp4", "mkv", "webm", "avi", "mov") || mime.startsWith("video/") -> Icons.Default.Movie
    ext in setOf("mp3", "m4a", "aac", "flac", "wav", "ogg") || mime.startsWith("audio/") -> Icons.Default.MusicNote
    ext in setOf("jpg", "jpeg", "png", "webp", "gif") || mime.startsWith("image/") -> Icons.Default.Image
    ext == "pdf" || mime == "application/pdf" -> Icons.Default.PictureAsPdf
    ext == "apk" -> Icons.Default.Android
    ext in setOf("zip", "rar", "7z", "tar", "gz", "iso") -> Icons.Default.FolderZip
    ext in setOf("doc", "docx", "txt", "csv", "xls", "xlsx", "ppt", "pptx") -> Icons.Default.Description
    else -> Icons.AutoMirrored.Filled.InsertDriveFile
  }
}

fun formatBytes(bytes: Long): String {
  if (bytes < 1024) return "$bytes B"
  val kb = bytes / 1024.0
  if (kb < 1024) return String.format("%.1f KB", kb)
  val mb = kb / 1024.0
  if (mb < 1024) return String.format("%.1f MB", mb)
  val gb = mb / 1024.0
  return String.format("%.2f GB", gb)
}

fun formatSpeed(bytesPerSecond: Long): String {
  if (bytesPerSecond <= 0L) return "0 KB/s"
  return "${formatBytes(bytesPerSecond)}/s"
}

fun formatEta(seconds: Long): String {
  if (seconds < 60) return "${seconds}s"
  val mins = seconds / 60
  val secs = seconds % 60
  if (mins < 60) return "${mins}m ${secs}s"
  val hours = mins / 60
  return "${hours}h ${mins % 60}m"
}
