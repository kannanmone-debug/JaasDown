package com.example.ui.torrent

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.entity.DownloadTaskEntity
import com.example.data.entity.TorrentFileEntity
import com.example.data.model.DownloadStatus
import com.example.ui.components.ExpressiveLinearProgressBar
import com.example.ui.components.PremiumButtonStyle
import com.example.ui.components.PremiumGlassButton
import com.example.ui.components.PremiumGlassCard
import com.example.ui.components.PremiumGlassIconButton
import com.example.ui.components.PremiumStatusChip
import com.example.ui.components.PremiumStatusTone
import com.example.ui.theme.JaasTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TorrentDetailsScreen(
  viewModel: TorrentDetailsViewModel,
  onBack: () -> Unit
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val task = state.task
  val files = state.files
  val runtime = state.runtimeInfo

  var sequentialEnabled by remember { mutableStateOf(false) }
  var stopRatioInput by remember(task?.stopRatio) { mutableStateOf(task?.stopRatio?.toString() ?: "1.0") }
  var stopMinsInput by remember(task?.stopSeedingMinutes) { mutableStateOf(task?.stopSeedingMinutes?.toString() ?: "60") }
  var uploadLimitInput by remember(task?.uploadLimitBps) { mutableStateOf((task?.uploadLimitBps ?: 0).toString()) }

  if (task == null) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .testTag("torrent_details_screen"),
      contentAlignment = Alignment.Center
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        Text(
          text = "Loading torrent details...",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onBack) {
          Text("Go Back")
        }
      }
    }
    return
  }

  val progress = if (task.fileSize > 0L) {
    (task.downloadedBytes.toFloat() / task.fileSize.toFloat()).coerceIn(0f, 1f)
  } else if (task.status == DownloadStatus.COMPLETED) 1f else 0f

  val speedBps = runtime?.speedBps ?: 0L
  val uploadSpeedBps = runtime?.uploadSpeedBps ?: 0L
  val peers = runtime?.peerCount ?: 0
  val seeds = runtime?.seedCount ?: 0
  val isSeeding = task.isSeeding || runtime?.isSeeding == true
  val isPaused = task.isPaused
  val availability = runtime?.availability ?: -1f
  val connectionStatus = runtime?.connectionStatus ?: if (isPaused) "Paused" else "Idle"
  val etaSeconds = runtime?.etaSeconds
  val trackers = runtime?.trackers.orEmpty()

  Scaffold(
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = task.fileName.ifBlank { "Torrent Details" },
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = JaasTheme.colors.glassSurfaceElevated,
          titleContentColor = MaterialTheme.colorScheme.onBackground
        )
      )
    }
  ) { padding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding)
        .testTag("torrent_details_screen"),
      contentPadding = PaddingValues(
        start = JaasTheme.spacing.screenHorizontal,
        end = JaasTheme.spacing.screenHorizontal,
        top = JaasTheme.spacing.sm,
        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 20.dp
      ),
      verticalArrangement = Arrangement.spacedBy(JaasTheme.spacing.sectionGap)
    ) {
      // 1. Summary Header Card
      item {
        PremiumGlassCard(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              PremiumStatusChip(
                label = when {
                  isSeeding -> "Seeding ($connectionStatus)"
                  task.status == DownloadStatus.COMPLETED -> "Completed"
                  isPaused -> "Paused"
                  else -> connectionStatus
                },
                tone = when {
                  isSeeding -> PremiumStatusTone.Active
                  task.status == DownloadStatus.COMPLETED -> PremiumStatusTone.Success
                  isPaused -> PremiumStatusTone.Neutral
                  else -> PremiumStatusTone.Active
                },
                showDot = !isPaused && task.status != DownloadStatus.COMPLETED
              )
              Text(
                text = "${(progress * 100).toInt()}%",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
              )
            }

            ExpressiveLinearProgressBar(
              progress = progress,
              modifier = Modifier.fillMaxWidth()
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text(
                text = "Size: ${formatBytes(task.fileSize)}",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              Text(
                text = "Done: ${formatBytes(task.downloadedBytes)}",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }

            if (etaSeconds != null && etaSeconds > 0L) {
              Text(
                text = "ETA: ${formatDuration(etaSeconds)}",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.primary
              )
            }

            if (task.infoHash.isNotBlank()) {
              Text(
                text = "InfoHash: ${task.infoHash}",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

            // Real-time telemetry: Speed, peers, seeds, availability
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Column {
                Text(text = "Download Speed", style = JaasTheme.typography.metadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(text = formatSpeed(speedBps), style = JaasTheme.typography.cardTitle, color = MaterialTheme.colorScheme.primary)
              }
              Column {
                Text(text = "Upload Speed", style = JaasTheme.typography.metadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(text = formatSpeed(uploadSpeedBps), style = JaasTheme.typography.cardTitle, color = MaterialTheme.colorScheme.secondary)
              }
              Column(horizontalAlignment = Alignment.End) {
                Text(text = "Peers / Seeds", style = JaasTheme.typography.metadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(text = "$peers / $seeds", style = JaasTheme.typography.cardTitle, color = MaterialTheme.colorScheme.onSurface)
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text(
                text = "Uploaded: ${formatBytes(task.uploadBytes)}",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              Text(
                text = "Share Ratio: ${"%.2f".format(task.seedingRatio)}",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }

            if (availability >= 0f) {
              Text(
                text = "Swarm Availability: ${"%.2f".format(availability)} copies",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }

            if (task.seedingDurationSeconds > 0L) {
              Text(
                text = "Seeding Duration: ${formatDuration(task.seedingDurationSeconds)}",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }
      }

      // 2. Action Controls (Pause/Resume, Recheck, Reannounce)
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          PremiumGlassButton(
            text = if (isPaused) "Resume" else "Pause",
            onClick = { viewModel.pauseResume(isPaused) },
            modifier = Modifier.weight(1f),
            style = PremiumButtonStyle.Glass,
            leadingIcon = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause
          )
          PremiumGlassButton(
            text = "Recheck",
            onClick = { viewModel.forceRecheck() },
            modifier = Modifier.weight(1f),
            style = PremiumButtonStyle.Glass,
            leadingIcon = Icons.Default.Refresh
          )
          PremiumGlassButton(
            text = "Announce",
            onClick = { viewModel.forceReannounce() },
            modifier = Modifier.weight(1f),
            style = PremiumButtonStyle.Glass,
            leadingIcon = Icons.Default.Hub
          )
        }
      }

      // 3. Speed & Bandwidth Controls
      item {
        PremiumGlassCard(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Text(
              text = "Per-Torrent Speed Limits",
              style = JaasTheme.typography.cardTitle,
              color = MaterialTheme.colorScheme.onSurface
            )

            Text(
              text = "Download Speed Limit",
              style = JaasTheme.typography.secondary,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              OutlinedButton(
                onClick = { viewModel.setDownloadLimit(0) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
              ) {
                Text("Unlimited", style = MaterialTheme.typography.bodySmall)
              }
              OutlinedButton(
                onClick = { viewModel.setDownloadLimit(512 * 1024) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
              ) {
                Text("512 KB/s", style = MaterialTheme.typography.bodySmall)
              }
              OutlinedButton(
                onClick = { viewModel.setDownloadLimit(2 * 1024 * 1024) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
              ) {
                Text("2 MB/s", style = MaterialTheme.typography.bodySmall)
              }
            }

            Text(
              text = "Upload Speed Limit",
              style = JaasTheme.typography.secondary,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              OutlinedButton(
                onClick = { viewModel.setUploadLimit(0) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
              ) {
                Text("Unlimited", style = MaterialTheme.typography.bodySmall)
              }
              OutlinedButton(
                onClick = { viewModel.setUploadLimit(256 * 1024) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
              ) {
                Text("256 KB/s", style = MaterialTheme.typography.bodySmall)
              }
              OutlinedButton(
                onClick = { viewModel.setUploadLimit(1024 * 1024) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
              ) {
                Text("1 MB/s", style = MaterialTheme.typography.bodySmall)
              }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column {
                Text("Sequential Download", style = MaterialTheme.typography.bodyMedium)
                Text("Download pieces in order", style = JaasTheme.typography.metadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              Switch(
                checked = sequentialEnabled,
                onCheckedChange = {
                  sequentialEnabled = it
                  viewModel.setSequentialDownload(it)
                }
              )
            }
          }
        }
      }

      // 4. Auto-Seed Controls
      item {
        PremiumGlassCard(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Text(
              text = "Seeding & Auto-Seed Policies",
              style = JaasTheme.typography.cardTitle,
              color = MaterialTheme.colorScheme.onSurface
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              OutlinedTextField(
                value = stopRatioInput,
                onValueChange = { stopRatioInput = it },
                label = { Text("Stop Ratio (e.g. 1.5)") },
                modifier = Modifier.weight(1f),
                singleLine = true
              )
              OutlinedTextField(
                value = stopMinsInput,
                onValueChange = { stopMinsInput = it },
                label = { Text("Stop Mins (0=never)") },
                modifier = Modifier.weight(1f),
                singleLine = true
              )
            }

            OutlinedTextField(
              value = uploadLimitInput,
              onValueChange = { uploadLimitInput = it },
              label = { Text("Upload Speed Cap (Bytes/sec, 0=unlimited)") },
              modifier = Modifier.fillMaxWidth(),
              singleLine = true
            )

            Button(
              onClick = {
                val ratio = stopRatioInput.toFloatOrNull() ?: 1.0f
                val mins = stopMinsInput.toLongOrNull() ?: 60L
                val uploadCap = uploadLimitInput.toIntOrNull() ?: 0
                viewModel.updateSeedingPolicies(ratio, mins, uploadCap)
              },
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(12.dp)
            ) {
              Text("Apply Seeding Policies")
            }
          }
        }
      }

      // 5. Trackers Information Section
      item {
        PremiumGlassCard(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "Trackers (${trackers.size})",
                style = JaasTheme.typography.cardTitle,
                color = MaterialTheme.colorScheme.onSurface
              )
              TextButton(onClick = { viewModel.forceReannounce() }) {
                Text("Reannounce")
              }
            }

            if (trackers.isEmpty()) {
              Text(
                text = "No trackers (DHT only)",
                style = JaasTheme.typography.secondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            } else {
              trackers.forEach { tracker ->
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Text(
                      text = tracker.url,
                      style = JaasTheme.typography.body,
                      modifier = Modifier.weight(1f),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                    PremiumStatusChip(
                      label = tracker.status,
                      tone = when (tracker.status) {
                        "Working" -> PremiumStatusTone.Success
                        "Updating" -> PremiumStatusTone.Active
                        "Error" -> PremiumStatusTone.Error
                        else -> PremiumStatusTone.Neutral
                      }
                    )
                  }
                  if (tracker.message != null) {
                    Text(
                      text = tracker.message,
                      style = JaasTheme.typography.metadata,
                      color = if (tracker.status == "Error") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                  }
                  if (tracker.numFails > 0) {
                    Text(
                      text = "Failures: ${tracker.numFails}",
                      style = JaasTheme.typography.metadata,
                      color = MaterialTheme.colorScheme.error
                    )
                  }
                  HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                }
              }
            }
          }
        }
      }

      // 6. File Priority Management
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Torrent Files (${files.size})",
            style = JaasTheme.typography.cardTitle,
            color = MaterialTheme.colorScheme.onSurface
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
              files.forEach { f -> viewModel.updateFilePriority(f.fileIndex, 4) }
            }) {
              Text("Select All")
            }
            TextButton(onClick = {
              files.forEach { f -> viewModel.updateFilePriority(f.fileIndex, 0) }
            }) {
              Text("Skip All")
            }
          }
        }
      }

      items(files, key = { "${it.taskId}_${it.fileIndex}" }) { file ->
        val fileProgress = if (file.sizeBytes > 0L) {
          (file.downloadedBytes.toFloat() / file.sizeBytes.toFloat()).coerceIn(0f, 1f)
        } else 0f

        PremiumGlassCard(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = file.relativePath,
                style = JaasTheme.typography.body,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              PremiumStatusChip(
                label = when (file.priority) {
                  0 -> "Skipped"
                  1 -> "Low"
                  7 -> "High"
                  else -> "Normal"
                },
                tone = when (file.priority) {
                  0 -> PremiumStatusTone.Error
                  7 -> PremiumStatusTone.Active
                  else -> PremiumStatusTone.Neutral
                }
              )
            }

            ExpressiveLinearProgressBar(
              progress = fileProgress,
              modifier = Modifier.fillMaxWidth()
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "${formatBytes(file.downloadedBytes)} / ${formatBytes(file.sizeBytes)}",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                  onClick = { viewModel.updateFilePriority(file.fileIndex, 0) },
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                  Text("Skip", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(
                  onClick = { viewModel.updateFilePriority(file.fileIndex, 4) },
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                  Text("Normal", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(
                  onClick = { viewModel.updateFilePriority(file.fileIndex, 7) },
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                  Text("High", style = MaterialTheme.typography.bodySmall)
                }
              }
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

private fun formatSpeed(bytesPerSecond: Long): String {
  if (bytesPerSecond <= 0L) return "0 KB/s"
  return "${formatBytes(bytesPerSecond)}/s"
}

private fun formatDuration(seconds: Long): String {
  if (seconds < 60) return "${seconds}s"
  val mins = seconds / 60
  val secs = seconds % 60
  if (mins < 60) return "${mins}m ${secs}s"
  val hours = mins / 60
  return "${hours}h ${mins % 60}m"
}
