package com.example.ui.dashboard

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.repository.DownloadRepository
import com.example.ui.components.ExpressiveChip
import com.example.ui.components.ExpressiveSwitch
import com.example.ui.components.expressivePressScale
import com.example.ui.grabber.ClipboardLinkDetector
import com.example.ui.grabber.LinkAnalysisResult
import com.example.ui.grabber.LinkAnalyzer
import com.example.ui.grabber.LinkValidationManager
import com.example.ui.theme.JaasGlobalGlassBackdrop
import com.example.ui.theme.JaasTheme
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddDownloadDialog(
  settings: DownloadSettingsEntity,
  initialUrl: String = "",
  onDismiss: () -> Unit,
  onStartDownload: (
    url: String,
    fileName: String,
    subfolder: String,
    connections: Int,
    startPaused: Boolean,
    wifiOnly: Boolean,
    speedLimitBps: Long
  ) -> Unit,
  onChooseTorrentFile: (Uri) -> Unit = {}
) {
  val context = LocalContext.current
  var urlInput by remember { mutableStateOf(initialUrl) }
  var nameInput by remember { mutableStateOf("") }
  var userEditedName by remember { mutableStateOf(false) }
  var subfolderInput by remember { mutableStateOf("") }
  var selectedConnections by remember(settings.defaultConnectionCount) {
    mutableIntStateOf(DownloadRepository.sanitizeConnectionCount(settings.defaultConnectionCount))
  }
  var wifiOnly by remember(settings.wifiOnly) { mutableStateOf(settings.wifiOnly) }
  var selectedSpeedLimit by remember(settings.perDownloadSpeedLimit) {
    mutableLongStateOf(settings.perDownloadSpeedLimit)
  }

  var isAnalyzing by remember { mutableStateOf(false) }
  var analysisResult by remember { mutableStateOf<LinkAnalysisResult?>(null) }

  // Pre-fill from clipboard if empty on first open
  LaunchedEffect(Unit) {
    if (urlInput.isBlank()) {
      val clip = ClipboardLinkDetector.getClipboardLink(context)
      if (!clip.isNullOrBlank()) {
        urlInput = clip
        nameInput = LinkValidationManager.extractFilenameFromUrl(clip)
      }
    }
  }

  // Auto-analyze valid links cleanly with short debounce
  LaunchedEffect(urlInput) {
    val trimmed = urlInput.trim()
    if (trimmed.isBlank()) {
      analysisResult = null
      isAnalyzing = false
      return@LaunchedEffect
    }
    if (!userEditedName) {
      val guessed = LinkValidationManager.extractFilenameFromUrl(trimmed)
      if (guessed.isNotBlank()) nameInput = guessed
    }
    if (LinkValidationManager.isValidDownloadUrl(trimmed)) {
      delay(350)
      isAnalyzing = true
      val res = LinkAnalyzer.analyze(trimmed)
      analysisResult = res
      if (!userEditedName && res.filename.isNotBlank() && res.filename != "download_file") {
        nameInput = res.filename
      }
      isAnalyzing = false
    } else {
      analysisResult = null
      isAnalyzing = false
    }
  }

  val isValidLink = LinkValidationManager.isValidDownloadUrl(urlInput)
  val detectedName = nameInput.ifBlank {
    analysisResult?.filename?.takeIf { it.isNotBlank() }
      ?: LinkValidationManager.extractFilenameFromUrl(urlInput).ifBlank { "New download file" }
  }
  val fileExtension = detectedName.substringAfterLast('.', "").uppercase().take(6).ifBlank {
    if (urlInput.trim().startsWith("magnet:", ignoreCase = true)) "MAGNET" else "FILE"
  }
  val detectedSizeText = when {
    isAnalyzing -> "Analyzing link..."
    analysisResult != null && analysisResult!!.contentLength > 0L ->
      formatBytes(analysisResult!!.contentLength)
    isValidLink -> "Size detected on start"
    else -> "HTTP, HTTPS, or Magnet link"
  }

  val speedPresets = listOf(
    "Unlimited" to 0L,
    "512 KB/s" to 512L * 1024L,
    "1 MB/s" to 1024L * 1024L,
    "2 MB/s" to 2L * 1024L * 1024L,
    "5 MB/s" to 5L * 1024L * 1024L
  )

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      JaasGlobalGlassBackdrop(modifier = Modifier.fillMaxSize())
      Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Transparent
      ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .statusBarsPadding()
          .navigationBarsPadding()
      ) {
        // Top Header: Back button + "New download"
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(48.dp)
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              tint = MaterialTheme.colorScheme.onBackground
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "New download",
            style = JaasTheme.typography.screenTitle,
            color = MaterialTheme.colorScheme.onBackground
          )
        }

        Column(
          modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
          val torrentPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
          ) { uri ->
            if (uri != null) {
              onChooseTorrentFile(uri)
            }
          }

          OutlinedButton(
            onClick = {
              torrentPickerLauncher.launch(arrayOf("application/x-bittorrent", "application/x-torrent", "application/octet-stream", "*/*"))
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp)
          ) {
            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Choose .torrent file from device", style = JaasTheme.typography.button)
          }

          // Filled text field "Download link" with Paste button
          TextField(
            value = urlInput,
            onValueChange = { urlInput = it },
            label = { Text("Download link") },
            placeholder = { Text("https://example.com/file.zip") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = TextFieldDefaults.colors(
              focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
              unfocusedContainerColor = JaasTheme.colors.glassSurface,
              focusedIndicatorColor = Color.Transparent,
              unfocusedIndicatorColor = Color.Transparent,
              disabledIndicatorColor = Color.Transparent
            ),
            trailingIcon = {
              Surface(
                onClick = {
                  val clip = ClipboardLinkDetector.getClipboardLink(context)
                  if (clip != null) {
                    urlInput = clip
                    if (!userEditedName) {
                      nameInput = LinkValidationManager.extractFilenameFromUrl(clip)
                    }
                  }
                },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                  .padding(end = 6.dp)
                  .minimumInteractiveComponentSize()
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.ContentPaste,
                    contentDescription = "Paste link",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp)
                  )
                  Text(
                    text = "Paste",
                    style = JaasTheme.typography.navLabel,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                  )
                }
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("input_url")
          )

          // Detected-file card (type badge, name, size, "Ready" chip)
          Card(
            shape = RoundedCornerShape(JaasTheme.radius.dialog),
            colors = CardDefaults.cardColors(containerColor = JaasTheme.colors.glassSurface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
              ) {
                // Type badge squircle
                Box(
                  modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                  contentAlignment = Alignment.Center
                ) {
                  Text(
                    text = fileExtension,
                    style = JaasTheme.typography.navLabel,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1
                  )
                }

                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = detectedName,
                    style = JaasTheme.typography.cardTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text = detectedSizeText,
                    style = JaasTheme.typography.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }

                // Ready / Checking / Waiting chip
                val (chipBg, chipFg, chipText) = when {
                  isAnalyzing -> Triple(
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.onPrimaryContainer,
                    "Checking"
                  )
                  isValidLink -> Triple(
                    JaasTheme.colors.successContainer,
                    JaasTheme.colors.onSuccessContainer,
                    "Ready"
                  )
                  urlInput.isBlank() -> Triple(
                    JaasTheme.colors.glassSurfaceElevated,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    "Waiting"
                  )
                  else -> Triple(
                    JaasTheme.colors.errorContainer,
                    JaasTheme.colors.onErrorContainer,
                    "Invalid"
                  )
                }
                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = chipBg
                ) {
                  Text(
                    text = chipText,
                    style = JaasTheme.typography.navLabel,
                    color = chipFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                  )
                }
              }

              // Optional File Name override field
              TextField(
                value = nameInput,
                onValueChange = {
                  nameInput = it
                  userEditedName = it.isNotBlank()
                },
                label = { Text("File name (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                  focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
                  unfocusedContainerColor = JaasTheme.colors.glassSurface,
                  focusedIndicatorColor = Color.Transparent,
                  unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("input_filename")
              )
            }
          }

          // Options group card
          Text(
            text = "Options",
            style = JaasTheme.typography.sectionHeading,
            color = MaterialTheme.colorScheme.primary
          )

          Card(
            shape = RoundedCornerShape(JaasTheme.radius.dialog),
            colors = CardDefaults.cardColors(containerColor = JaasTheme.colors.glassSurface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
              // Save to
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
              ) {
                Box(
                  modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                  contentAlignment = Alignment.Center
                ) {
                  Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                  )
                }
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Save to",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                  )
                  Text(
                    text = settings.storageDisplayName.ifBlank { "JAAS Downloads (Default)" } +
                      if (subfolderInput.isNotBlank()) " / ${subfolderInput.trim()}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }

              AnimatedVisibility(visible = urlInput.trim().startsWith("magnet:", ignoreCase = true) || subfolderInput.isNotEmpty()) {
                TextField(
                  value = subfolderInput,
                  onValueChange = { subfolderInput = it },
                  label = { Text("Subfolder (optional)") },
                  singleLine = true,
                  shape = RoundedCornerShape(16.dp),
                  colors = TextFieldDefaults.colors(
                    focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
                    unfocusedContainerColor = JaasTheme.colors.glassSurface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                  ),
                  modifier = Modifier.fillMaxWidth()
                )
              }

              HorizontalDivider(color = JaasTheme.colors.track)

              // Speed limit
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(
                    text = "Speed limit",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                  )
                  Text(
                    text = speedPresets.firstOrNull { it.second == selectedSpeedLimit }?.first
                      ?: formatSpeed(selectedSpeedLimit),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                  )
                }
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  speedPresets.forEach { (label, bps) ->
                    ExpressiveChip(
                      selected = selectedSpeedLimit == bps,
                      label = label,
                      onClick = { selectedSpeedLimit = bps }
                    )
                  }
                }
              }

              HorizontalDivider(color = JaasTheme.colors.track)

              // Connections chips (1x 2x 4x 8x 16x 32x)
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(
                    text = "Connections",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                  )
                  Text(
                    text = "${selectedConnections}x",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                  )
                }
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  DownloadRepository.ALLOWED_CONNECTION_COUNTS.forEach { count ->
                    ExpressiveChip(
                      selected = selectedConnections == count,
                      label = "${count}x",
                      onClick = { selectedConnections = count }
                    )
                  }
                }
              }

              HorizontalDivider(color = JaasTheme.colors.track)

              // Wi-Fi only switch
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                  modifier = Modifier.weight(1f)
                ) {
                  Box(
                    modifier = Modifier
                      .size(40.dp)
                      .clip(RoundedCornerShape(12.dp))
                      .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                  ) {
                    Icon(
                      imageVector = Icons.Default.Wifi,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(20.dp)
                    )
                  }
                  Text(
                    text = "Wi-Fi only",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                  )
                }
                ExpressiveSwitch(
                  checked = wifiOnly,
                  onCheckedChange = { wifiOnly = it }
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(8.dp))
        }

        // Bottom CTA buttons: Large purple "Start download" + text button "Add to queue"
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          val startInteraction = remember { MutableInteractionSource() }
          Button(
            onClick = {
              if (urlInput.isNotBlank()) {
                onStartDownload(
                  urlInput.trim(),
                  nameInput.trim(),
                  subfolderInput.trim(),
                  selectedConnections,
                  false,
                  wifiOnly,
                  selectedSpeedLimit
                )
              }
            },
            enabled = urlInput.isNotBlank(),
            interactionSource = startInteraction,
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier
              .fillMaxWidth()
              .height(58.dp)
              .expressivePressScale(startInteraction)
              .testTag("confirm_download_button")
          ) {
            Icon(
              imageVector = Icons.Default.Download,
              contentDescription = null,
              modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Start download",
              style = JaasTheme.typography.button
            )
          }

          TextButton(
            onClick = {
              if (urlInput.isNotBlank()) {
                onStartDownload(
                  urlInput.trim(),
                  nameInput.trim(),
                  subfolderInput.trim(),
                  selectedConnections,
                  true,
                  wifiOnly,
                  selectedSpeedLimit
                )
              }
            },
            enabled = urlInput.isNotBlank(),
            modifier = Modifier.heightIn(min = 48.dp)
          ) {
            Text(
              text = "Add to queue",
              style = JaasTheme.typography.button,
              color = MaterialTheme.colorScheme.primary
            )
          }
        }
      }
      }
    }
  }
}
