package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.entity.DownloadSettingsEntity
import com.example.ui.theme.JaasTheme

@Composable
fun LiquidGlassControlCenter(
  settings: DownloadSettingsEntity,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit
) {
  val activePreset = GlassStylePreset.fromId(settings.glassStylePreset)
  val customProfiles = remember(settings.customGlassProfilesJson) {
    CustomGlassProfile.parseListJson(settings.customGlassProfilesJson)
  }
  var showCreateDialog by remember { mutableStateOf(false) }
  var profileNameToSave by remember { mutableStateOf("Custom Profile") }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp)
  ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          SettingsTonalIconSquare(icon = Icons.Default.Tune)
          Text("Liquid Glass Control Center", style = JaasTheme.typography.cardTitle)
        }
        Box(
          modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
          Text(
            text = activePreset.label,
            style = JaasTheme.typography.metadata,
            color = MaterialTheme.colorScheme.primary
          )
        }
      }

      // Five Glass Presets
      Text("Glass Style Presets", style = JaasTheme.typography.navLabel)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        GlassStylePreset.entries.forEach { preset ->
          val isSelected = activePreset == preset && settings.activeCustomGlassProfileId.isBlank()
          FilterChip(
            selected = isSelected,
            onClick = {
              onUpdateSettings(
                settings.copy(
                  glassStylePreset = preset.id,
                  glassTransparency = preset.transparency,
                  backgroundBlur = preset.blur,
                  glassBorderIntensity = preset.border,
                  backgroundTintIntensity = preset.tint,
                  activeCustomGlassProfileId = ""
                )
              )
            },
            label = { Text(preset.label) },
            modifier = Modifier.testTag("glass_preset_${preset.id}")
          )
        }
      }

      Text("Glass Transparency (${(settings.glassTransparency * 100).toInt()}%):", style = JaasTheme.typography.secondary)
      Slider(
        value = settings.glassTransparency,
        onValueChange = { onUpdateSettings(settings.copy(glassTransparency = it)) },
        valueRange = 0.05f..0.45f,
        modifier = Modifier.testTag("slider_glass_transparency")
      )

      Text("Background Blur (${settings.backgroundBlur.toInt()} dp):", style = JaasTheme.typography.secondary)
      Slider(
        value = settings.backgroundBlur,
        onValueChange = { onUpdateSettings(settings.copy(backgroundBlur = it)) },
        valueRange = 0f..30f,
        modifier = Modifier.testTag("slider_background_blur")
      )

      Text("Glass Border Intensity:", style = JaasTheme.typography.secondary)
      Slider(
        value = settings.glassBorderIntensity,
        onValueChange = { onUpdateSettings(settings.copy(glassBorderIntensity = it)) },
        valueRange = 0.1f..0.8f,
        modifier = Modifier.testTag("slider_border_intensity")
      )

      Text("Background Tint Intensity (${(settings.backgroundTintIntensity * 100).toInt()}%):", style = JaasTheme.typography.secondary)
      Slider(
        value = settings.backgroundTintIntensity,
        onValueChange = { onUpdateSettings(settings.copy(backgroundTintIntensity = it)) },
        valueRange = 0.0f..0.5f,
        modifier = Modifier.testTag("slider_tint_intensity")
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text("Glass Glow", style = JaasTheme.typography.cardTitle, modifier = Modifier.weight(1f))
        Switch(
          checked = settings.glassGlowEnabled,
          onCheckedChange = { onUpdateSettings(settings.copy(glassGlowEnabled = it)) },
          modifier = Modifier.testTag("switch_glass_glow")
        )
      }
      if (settings.glassGlowEnabled) {
        Text("Glow Intensity (${(settings.glassGlowStrength * 100).toInt()}%):", style = JaasTheme.typography.secondary)
        Slider(
          value = settings.glassGlowStrength,
          onValueChange = { onUpdateSettings(settings.copy(glassGlowStrength = it)) },
          valueRange = 0.0f..1.0f,
          modifier = Modifier.testTag("slider_glow_strength")
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text("Glass Reflection", style = JaasTheme.typography.cardTitle, modifier = Modifier.weight(1f))
        Switch(
          checked = settings.glassReflectionEnabled,
          onCheckedChange = { onUpdateSettings(settings.copy(glassReflectionEnabled = it)) },
          modifier = Modifier.testTag("switch_glass_reflection")
        )
      }
      if (settings.glassReflectionEnabled) {
        Text("Reflection Intensity (${(settings.glassReflectionIntensity * 100).toInt()}%):", style = JaasTheme.typography.secondary)
        Slider(
          value = settings.glassReflectionIntensity,
          onValueChange = { onUpdateSettings(settings.copy(glassReflectionIntensity = it)) },
          valueRange = 0.0f..1.0f,
          modifier = Modifier.testTag("slider_reflection_intensity")
        )
      }

      // Reduced Effects & High Contrast Toggles
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text("Reduced Effects", style = JaasTheme.typography.cardTitle, modifier = Modifier.weight(1f))
        Switch(
          checked = settings.glassReducedEffects,
          onCheckedChange = { onUpdateSettings(settings.copy(glassReducedEffects = it)) },
          modifier = Modifier.testTag("switch_reduced_effects")
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text("High Contrast Glass", style = JaasTheme.typography.cardTitle, modifier = Modifier.weight(1f))
        Switch(
          checked = settings.glassHighContrastEnabled,
          onCheckedChange = { onUpdateSettings(settings.copy(glassHighContrastEnabled = it)) },
          modifier = Modifier.testTag("switch_high_contrast")
        )
      }

      // Custom Glass Profiles Management
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text("Custom Profiles (${customProfiles.size})", style = JaasTheme.typography.cardTitle)
        Button(
          onClick = { showCreateDialog = true },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.testTag("btn_save_profile")
        ) {
          Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Save Profile", style = JaasTheme.typography.button)
        }
      }

      if (showCreateDialog) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = JaasTheme.colors.glassSurfaceElevated,
          border = BorderStroke(1.dp, JaasTheme.colors.glassBorder)
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedTextField(
              value = profileNameToSave,
              onValueChange = { profileNameToSave = it },
              label = { Text("Profile Name") },
              singleLine = true,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = {
                  val newProfile = CustomGlassProfile(
                    name = profileNameToSave.ifBlank { "Custom Profile" },
                    transparency = settings.glassTransparency,
                    blur = settings.backgroundBlur,
                    border = settings.glassBorderIntensity,
                    tint = settings.backgroundTintIntensity,
                    presetId = settings.glassStylePreset
                  )
                  val updated = customProfiles + newProfile
                  onUpdateSettings(
                    settings.copy(
                      customGlassProfilesJson = CustomGlassProfile.listToJson(updated),
                      activeCustomGlassProfileId = newProfile.id
                    )
                  )
                  showCreateDialog = false
                },
                shape = RoundedCornerShape(10.dp)
              ) {
                Text("Confirm")
              }
              OutlinedButton(
                onClick = { showCreateDialog = false },
                shape = RoundedCornerShape(10.dp)
              ) {
                Text("Cancel")
              }
            }
          }
        }
      }

      if (customProfiles.isNotEmpty()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          customProfiles.forEach { profile ->
            val isActive = settings.activeCustomGlassProfileId == profile.id
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else JaasTheme.colors.glassSurfaceElevated,
              border = BorderStroke(if (isActive) 1.5.dp else 1.dp, if (isActive) MaterialTheme.colorScheme.primary else JaasTheme.colors.glassBorder),
              modifier = Modifier
                .clickable {
                  onUpdateSettings(
                    settings.copy(
                      glassTransparency = profile.transparency,
                      backgroundBlur = profile.blur,
                      glassBorderIntensity = profile.border,
                      backgroundTintIntensity = profile.tint,
                      glassStylePreset = profile.presetId,
                      activeCustomGlassProfileId = profile.id
                    )
                  )
                }
                .testTag("profile_chip_${profile.id}")
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Text(profile.name, style = JaasTheme.typography.navLabel, color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                IconButton(
                  onClick = {
                    val updated = customProfiles.filter { it.id != profile.id }
                    onUpdateSettings(settings.copy(customGlassProfilesJson = CustomGlassProfile.listToJson(updated)))
                  },
                  modifier = Modifier.size(48.dp)
                ) {
                  Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = Color.Red, modifier = Modifier.size(16.dp))
                }
              }
            }
          }
        }
      }
    }
}
