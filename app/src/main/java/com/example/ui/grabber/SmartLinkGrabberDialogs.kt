package com.example.ui.grabber

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JaasTheme
import kotlinx.coroutines.launch

@Composable
fun SmartLinkGrabberDialog(
  initialUrl: String = "",
  onDismiss: () -> Unit,
  onDownloadNow: (url: String, filename: String, subfolder: String) -> Unit,
  onSchedule: (url: String, filename: String) -> Unit
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var urlInput by remember { mutableStateOf(initialUrl) }
  var isAnalyzing by remember { mutableStateOf(false) }
  var analysisResult by remember { mutableStateOf<LinkAnalysisResult?>(null) }
  var filename by remember { mutableStateOf("download_file") }
  var subfolder by remember { mutableStateOf("") }

  LaunchedEffect(Unit) {
    if (urlInput.isBlank()) {
      val clip = ClipboardLinkDetector.getClipboardLink(context)
      if (clip != null) {
        urlInput = clip
      }
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = { Text("Smart Link Grabber", style = MaterialTheme.typography.titleLarge) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        TextField(
          value = urlInput,
          onValueChange = {
            urlInput = it
            if (filename.isBlank() || filename == "download_file") {
              filename = LinkValidationManager.extractFilenameFromUrl(it)
            }
          },
          label = { Text("Enter or Paste URL / Magnet") },
          shape = RoundedCornerShape(16.dp),
          colors = TextFieldDefaults.colors(
            focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
            unfocusedContainerColor = JaasTheme.colors.glassSurface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
          ),
          modifier = Modifier.fillMaxWidth(),
          trailingIcon = {
            IconButton(onClick = {
              val clip = ClipboardLinkDetector.getClipboardLink(context)
              if (clip != null) {
                urlInput = clip
                filename = LinkValidationManager.extractFilenameFromUrl(clip)
              }
            }) {
              Icon(Icons.Default.ContentPaste, contentDescription = "Paste from Clipboard")
            }
          }
        )

        FilledTonalButton(
          onClick = {
            if (LinkValidationManager.isValidDownloadUrl(urlInput)) {
              isAnalyzing = true
              scope.launch {
                val res = LinkAnalyzer.analyze(urlInput.trim())
                analysisResult = res
                if (res.filename.isNotBlank() && res.filename != "download_file") {
                  filename = res.filename
                }
                isAnalyzing = false
              }
            }
          },
          shape = RoundedCornerShape(18.dp),
          modifier = Modifier.fillMaxWidth(),
          enabled = urlInput.isNotBlank() && !isAnalyzing
        ) {
          if (isAnalyzing) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Analyzing Link...")
          } else {
            Text("Analyze Link")
          }
        }

        if (analysisResult != null) {
          val res = analysisResult!!
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = JaasTheme.colors.glassSurface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Text("Analysis Results", style = JaasTheme.typography.button)
              Text("Valid: ${res.isValid}", style = MaterialTheme.typography.bodySmall)
              Text("Size: ${if (res.contentLength > 0) "${res.contentLength / 1024} KB" else "Unknown"}", style = MaterialTheme.typography.bodySmall)
              Text("Type: ${res.contentType.ifBlank { "Unknown" }}", style = MaterialTheme.typography.bodySmall)
              Text("Range Supported: ${res.acceptsRanges}", style = MaterialTheme.typography.bodySmall)
              if (res.error != null) {
                Text("Note: ${res.error}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
              }
            }
          }
        }

        TextField(
          value = filename,
          onValueChange = { filename = it },
          label = { Text("Filename") },
          shape = RoundedCornerShape(16.dp),
          colors = TextFieldDefaults.colors(
            focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
            unfocusedContainerColor = JaasTheme.colors.glassSurface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
          ),
          modifier = Modifier.fillMaxWidth(),
          singleLine = true
        )

        TextField(
          value = subfolder,
          onValueChange = { subfolder = it },
          label = { Text("Destination Subfolder (Optional)") },
          shape = RoundedCornerShape(16.dp),
          colors = TextFieldDefaults.colors(
            focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
            unfocusedContainerColor = JaasTheme.colors.glassSurface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
          ),
          modifier = Modifier.fillMaxWidth(),
          singleLine = true
        )
      }
    },
    confirmButton = {
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        TextButton(onClick = {
          if (LinkValidationManager.isValidDownloadUrl(urlInput)) {
            onSchedule(urlInput.trim(), filename.ifBlank { "download" })
          }
        }) {
          Text("Schedule")
        }
        Button(
          onClick = {
            if (LinkValidationManager.isValidDownloadUrl(urlInput)) {
              onDownloadNow(urlInput.trim(), filename.ifBlank { "download" }, subfolder.trim())
            }
          },
          shape = RoundedCornerShape(18.dp),
          enabled = LinkValidationManager.isValidDownloadUrl(urlInput)
        ) {
          Text("Download Now")
        }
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
fun BatchImportDialog(
  onDismiss: () -> Unit,
  onImportBatch: (List<String>) -> Unit
) {
  var rawText by remember { mutableStateOf("") }
  var parsedLinks by remember { mutableStateOf<List<String>>(emptyList()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = { Text("Batch Link Import", style = MaterialTheme.typography.titleLarge) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Text("One URL per line", style = MaterialTheme.typography.bodyMedium)
        TextField(
          value = rawText,
          onValueChange = {
            rawText = it
            parsedLinks = BatchLinkImporter.parseBatch(it)
          },
          shape = RoundedCornerShape(18.dp),
          colors = TextFieldDefaults.colors(
            focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
            unfocusedContainerColor = JaasTheme.colors.glassSurface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(150.dp),
          placeholder = { Text("https://example.com/file1.zip\nhttps://example.com/file2.zip") }
        )
        Text("Valid links detected: ${parsedLinks.size}", style = JaasTheme.typography.secondary)
      }
    },
    confirmButton = {
      Button(
        onClick = { onImportBatch(parsedLinks) },
        shape = RoundedCornerShape(18.dp),
        enabled = parsedLinks.isNotEmpty()
      ) {
        Text("Import ${parsedLinks.size} Links")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}
