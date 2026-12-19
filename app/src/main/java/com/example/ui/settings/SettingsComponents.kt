package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.ExpressiveSwitch
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.liquidGlassSurfaceDecoration

@Composable
fun SettingsSectionHeader(title: String, icon: ImageVector? = null) {
  Row(
    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp, start = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    if (icon != null) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp)
      )
    }
    Text(
      text = title,
      style = JaasTheme.typography.sectionHeading,
      color = MaterialTheme.colorScheme.primary
    )
  }
}

@Composable
fun SettingsCard(
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit
) {
  val colors = JaasTheme.colors
  val elevation = JaasTheme.elevation
  val shape = RoundedCornerShape(JaasTheme.radius.card)
  val containerColor = if (colors.isGlassTheme) colors.glassSurface else colors.surfaceContainer
  val glassDeco = if (colors.isGlassTheme) {
    Modifier.liquidGlassSurfaceDecoration(
      shape = shape,
      accentColor = MaterialTheme.colorScheme.primary,
      isDark = colors.isDark,
      specularIntensity = 0.22f
    )
  } else {
    Modifier
  }

  Surface(
    shape = shape,
    color = containerColor,
    tonalElevation = elevation.none,
    shadowElevation = elevation.none,
    border = when {
      colors.isGlassTheme -> BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.5f))
      colors.isDark -> BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.16f))
      else -> null
    },
    modifier = modifier
      .fillMaxWidth()
      .clip(shape)
      .then(glassDeco)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 4.dp, horizontal = 2.dp),
      content = content
    )
  }
}

@Composable
fun SettingsTonalIconSquare(
  icon: ImageVector,
  isDestructive: Boolean = false
) {
  val colors = JaasTheme.colors
  val containerBg = if (isDestructive) colors.errorContainer else MaterialTheme.colorScheme.primaryContainer
  val iconTint = if (isDestructive) colors.onErrorContainer else MaterialTheme.colorScheme.primary
  Box(
    modifier = Modifier
      .size(36.dp)
      .clip(RoundedCornerShape(11.dp))
      .background(containerBg),
    contentAlignment = Alignment.Center
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = iconTint,
      modifier = Modifier.size(18.dp)
    )
  }
}

@Composable
fun SettingsSwitchRow(
  icon: ImageVector,
  title: String,
  subtitle: String? = null,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String? = null
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .defaultMinSize(minHeight = 52.dp)
      .clickable { onCheckedChange(!checked) }
      .padding(horizontal = 14.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Row(
      modifier = Modifier
        .weight(1f)
        .padding(end = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      SettingsTonalIconSquare(icon = icon)
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = JaasTheme.typography.cardTitle,
          color = MaterialTheme.colorScheme.onSurface
        )
        if (!subtitle.isNullOrBlank()) {
          Text(
            text = subtitle,
            style = JaasTheme.typography.secondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }
    ExpressiveSwitch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
    )
  }
}

@Composable
fun SettingsActionRow(
  icon: ImageVector,
  title: String,
  subtitle: String? = null,
  onClick: () -> Unit,
  isDestructive: Boolean = false,
  showTrailingArrow: Boolean = false,
  testTag: String? = null
) {
  val titleColor = if (isDestructive) JaasTheme.colors.onErrorContainer else MaterialTheme.colorScheme.onSurface

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .defaultMinSize(minHeight = 52.dp)
      .let { if (testTag != null) it.testTag(testTag) else it }
      .clickable(onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    SettingsTonalIconSquare(icon = icon, isDestructive = isDestructive)
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
      Text(
        text = title,
        style = JaasTheme.typography.cardTitle,
        color = titleColor
      )
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = JaasTheme.typography.secondary,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
    if (showTrailingArrow) {
      Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
  }
}

@Composable
fun ResetSettingsConfirmDialog(
  onConfirm: () -> Unit,
  onDismiss: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = { Text("Reset All Settings?", style = MaterialTheme.typography.titleLarge) },
    text = {
      Text(
        "All download limits, network rules, scheduler options, appearance, and language preferences will be restored to defaults. Your download tasks and files will not be deleted.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        shape = RoundedCornerShape(JaasTheme.radius.button),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.testTag("confirm_reset_settings_button")
      ) {
        Text("Reset")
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
fun SettingsBackupDialog(
  isExport: Boolean,
  initialJson: String,
  onImportConfirm: (String) -> Unit,
  onDismiss: () -> Unit
) {
  var jsonText by remember(initialJson) { mutableStateOf(initialJson) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = {
      Text(
        if (isExport) "Settings Backup JSON" else "Import Settings JSON",
        style = MaterialTheme.typography.titleLarge
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = if (isExport) {
            "Copy to back up settings."
          } else {
            "Paste exported JSON below."
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextField(
          value = jsonText,
          onValueChange = { if (!isExport) jsonText = it },
          readOnly = isExport,
          minLines = 6,
          maxLines = 10,
          shape = RoundedCornerShape(JaasTheme.radius.button),
          colors = TextFieldDefaults.colors(
            focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
            unfocusedContainerColor = JaasTheme.colors.glassSurface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_backup_json_field")
        )
      }
    },
    confirmButton = {
      if (isExport) {
        Button(onClick = onDismiss, shape = RoundedCornerShape(JaasTheme.radius.button)) {
          Text("Done")
        }
      } else {
        Button(
          onClick = { onImportConfirm(jsonText) },
          shape = RoundedCornerShape(JaasTheme.radius.button),
          modifier = Modifier.testTag("confirm_import_settings_button")
        ) {
          Text("Import")
        }
      }
    },
    dismissButton = {
      if (!isExport) {
        TextButton(onClick = onDismiss) {
          Text("Cancel")
        }
      }
    }
  )
}
