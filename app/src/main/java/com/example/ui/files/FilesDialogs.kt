package com.example.ui.files

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.files.DuplicateGroup
import com.example.files.FileCategorizer
import com.example.files.ManagedFileItem
import com.example.ui.theme.JaasTheme
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FileDetailsDialog(
  item: ManagedFileItem,
  sha256: String?,
  isComputingHash: Boolean,
  onDismiss: () -> Unit
) {
  val dateFormatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    icon = {
      Box(
        modifier = Modifier
          .size(48.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
      ) {
        Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
      }
    },
    title = { Text("File Information", style = MaterialTheme.typography.titleLarge) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DetailRow("Name", item.name)
        DetailRow("Extension", item.extension.ifEmpty { "None" })
        DetailRow("MIME Type", item.mimeType)
        DetailRow("Size", "${FileCategorizer.formatBytes(item.sizeBytes)} (${item.sizeBytes} bytes)")
        item.createdAtMillis?.let {
          DetailRow("Created", dateFormatter.format(Date(it)))
        }
        DetailRow("Modified", dateFormatter.format(Date(item.modifiedAtMillis)))
        DetailRow("Location", item.storageLocation)
        if (item.localFile != null) {
          DetailRow("App Storage Folder", item.localFile.parentFile?.name ?: "Downloads")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = "SHA-256: ",
            style = JaasTheme.typography.navLabel
          )
          if (isComputingHash) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Calculating...", style = MaterialTheme.typography.bodySmall)
          } else {
            Text(
              text = sha256 ?: "Unavailable",
              style = MaterialTheme.typography.bodySmall,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onDismiss, shape = RoundedCornerShape(18.dp)) { Text("Close") }
    }
  )
}

@Composable
private fun DetailRow(label: String, value: String) {
  Column {
    Text(
      text = label,
      style = JaasTheme.typography.navLabel,
      color = MaterialTheme.colorScheme.primary
    )
    Text(
      text = value,
      style = JaasTheme.typography.secondary,
      color = MaterialTheme.colorScheme.onSurface
    )
  }
}

@Composable
fun RenameFileDialog(
  item: ManagedFileItem,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit
) {
  var name by remember(item) { mutableStateOf(item.name) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = { Text("Rename File", style = MaterialTheme.typography.titleLarge) },
    text = {
      TextField(
        value = name,
        onValueChange = { name = it },
        singleLine = true,
        label = { Text("New file name") },
        shape = RoundedCornerShape(16.dp),
        colors = TextFieldDefaults.colors(
          focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
          unfocusedContainerColor = JaasTheme.colors.glassSurface,
          focusedIndicatorColor = Color.Transparent,
          unfocusedIndicatorColor = Color.Transparent
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("file_rename_input")
      )
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(name) },
        enabled = name.isNotBlank(),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.testTag("file_rename_confirm_button")
      ) { Text("Rename") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    }
  )
}

@Composable
fun BulkRenameDialog(
  count: Int,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit
) {
  var prefix by remember { mutableStateOf("file") }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = { Text("Bulk Rename ($count files)", style = MaterialTheme.typography.titleLarge) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "Pattern: ${prefix}_1.ext, ${prefix}_2.ext",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextField(
          value = prefix,
          onValueChange = { prefix = it },
          singleLine = true,
          label = { Text("Base name prefix") },
          shape = RoundedCornerShape(16.dp),
          colors = TextFieldDefaults.colors(
            focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
            unfocusedContainerColor = JaasTheme.colors.glassSurface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("bulk_rename_prefix_input")
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(prefix) },
        enabled = prefix.isNotBlank(),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.testTag("bulk_rename_confirm_button")
      ) { Text("Rename All") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    }
  )
}

@Composable
fun DeleteConfirmationDialog(
  items: List<ManagedFileItem>,
  onDismiss: () -> Unit,
  onConfirm: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    icon = {
      Box(
        modifier = Modifier
          .size(48.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(JaasTheme.colors.errorContainer),
        contentAlignment = Alignment.Center
      ) {
        Icon(Icons.Default.DeleteForever, contentDescription = null, tint = JaasTheme.colors.onErrorContainer)
      }
    },
    title = {
      Text(
        if (items.size == 1) "Delete File?" else "Delete ${items.size} Files?",
        style = MaterialTheme.typography.titleLarge
      )
    },
    text = {
      Text(
        text = if (items.size == 1) {
          "Are you sure you want to permanently delete '${items.first().name}'?"
        } else {
          "Are you sure you want to permanently delete ${items.size} selected files? This action cannot be undone."
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.testTag("file_delete_confirm_button")
      ) { Text("Delete") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    }
  )
}

@Composable
fun CreateFolderDialog(
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit
) {
  var folderName by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = { Text("Create Folder", style = MaterialTheme.typography.titleLarge) },
    text = {
      TextField(
        value = folderName,
        onValueChange = { folderName = it },
        singleLine = true,
        label = { Text("Folder name") },
        placeholder = { Text("e.g. Work_Docs") },
        shape = RoundedCornerShape(16.dp),
        colors = TextFieldDefaults.colors(
          focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
          unfocusedContainerColor = JaasTheme.colors.glassSurface,
          focusedIndicatorColor = Color.Transparent,
          unfocusedIndicatorColor = Color.Transparent
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("create_folder_input")
      )
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(folderName) },
        enabled = folderName.isNotBlank(),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.testTag("create_folder_confirm_button")
      ) { Text("Create") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    }
  )
}

@Composable
fun MoveCopyDestinationDialog(
  request: MoveCopyRequest,
  subfolders: List<File>,
  safTreeUris: List<Uri>,
  onDismiss: () -> Unit,
  onChooseLocalDir: (File) -> Unit,
  onChooseSafUri: (Uri) -> Unit
) {
  val actionTitle = if (request.isMove) "Move" else "Copy"
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = { Text("$actionTitle ${request.items.size} item(s) to...", style = MaterialTheme.typography.titleLarge) },
    text = {
      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 280.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        items(subfolders, key = { it.absolutePath }) { dir ->
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = JaasTheme.colors.glassSurface,
            modifier = Modifier
              .fillMaxWidth()
              .clickable { onChooseLocalDir(dir) }
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = if (dir == subfolders.firstOrNull()) "JAAS Downloads (Root)" else dir.name,
                style = JaasTheme.typography.button
              )
            }
          }
        }
        items(safTreeUris, key = { it.toString() }) { safUri ->
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = JaasTheme.colors.glassSurface,
            modifier = Modifier
              .fillMaxWidth()
              .clickable { onChooseSafUri(safUri) }
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(Icons.Default.SdStorage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = "SAF Folder: ${safUri.lastPathSegment ?: safUri.toString()}",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    }
  )
}

@Composable
fun DuplicateFilesDialog(
  groups: List<DuplicateGroup>,
  onDismiss: () -> Unit,
  onRequestDeleteDuplicates: (List<ManagedFileItem>) -> Unit
) {
  val selectedToDelete = remember(groups) { mutableStateMapOf<String, Boolean>() }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = { Text("Duplicate Files (${groups.size} groups)", style = MaterialTheme.typography.titleLarge) },
    text = {
      if (groups.isEmpty()) {
        Text(
          "No exact duplicate files were found (verified by size + SHA-256).",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Duplicates are confirmed by file size and SHA-256 hash. Select copies you want to delete:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 300.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            items(groups, key = { "${it.fileSize}_${it.sha256}" }) { group ->
              Surface(
                shape = RoundedCornerShape(18.dp),
                color = JaasTheme.colors.glassSurface,
                modifier = Modifier.fillMaxWidth()
              ) {
                Column(modifier = Modifier.padding(12.dp)) {
                  Text(
                    text = "${FileCategorizer.formatBytes(group.fileSize)} · SHA-256: ${group.sha256.take(12)}...",
                    style = JaasTheme.typography.navLabel,
                    color = MaterialTheme.colorScheme.primary
                  )
                  Spacer(modifier = Modifier.height(4.dp))
                  group.files.forEach { file ->
                    val checked = selectedToDelete[file.id] == true
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedToDelete[file.id] = !checked }
                        .padding(vertical = 2.dp)
                    ) {
                      Checkbox(
                        checked = checked,
                        onCheckedChange = { selectedToDelete[file.id] = it }
                      )
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = file.name,
                          style = MaterialTheme.typography.bodySmall,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis
                        )
                        Text(
                          text = file.storageLocation,
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      val chosen = groups.flatMap { it.files }.filter { selectedToDelete[it.id] == true }
      if (groups.isNotEmpty()) {
        Button(
          onClick = { onRequestDeleteDuplicates(chosen) },
          enabled = chosen.isNotEmpty(),
          shape = RoundedCornerShape(18.dp),
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("duplicates_delete_selected_button")
        ) {
          Text("Delete (${chosen.size})")
        }
      } else {
        Button(onClick = onDismiss, shape = RoundedCornerShape(18.dp)) { Text("Done") }
      }
    },
    dismissButton = {
      if (groups.isNotEmpty()) {
        TextButton(onClick = onDismiss) { Text("Close") }
      }
    }
  )
}

@Composable
fun PermissionGuidanceDialog(
  message: String,
  onDismiss: () -> Unit,
  onGrantSafAccess: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    icon = {
      Box(
        modifier = Modifier
          .size(48.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
      ) {
        Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
      }
    },
    title = { Text("Folder Access Needed", style = MaterialTheme.typography.titleLarge) },
    text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
    confirmButton = {
      Button(
        onClick = {
          onDismiss()
          onGrantSafAccess()
        },
        shape = RoundedCornerShape(18.dp)
      ) {
        Text("Grant SAF Folder")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    }
  )
}
