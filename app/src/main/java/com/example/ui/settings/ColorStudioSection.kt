package com.example.ui.settings

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.settings.AppearanceStudioConfig
import com.example.data.settings.SettingsValidator
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.parseHexColor
import java.util.Locale
import kotlin.math.roundToInt

enum class ColorStudioTarget(val id: String, val label: String, val optional: Boolean = false) {
  PRIMARY("PRIMARY", "Primary", false),
  SECONDARY("SECONDARY", "Secondary", false),
  BACKGROUND("BACKGROUND", "Background", true),
  GLASS_TINT("GLASS_TINT", "Glass Tint", true),
  NAV_ACTIVE("NAV_ACTIVE", "Nav Active", true),
  TEXT("TEXT", "Text", true),
  ICON("ICON", "Icon", true)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorStudioSection(
  settings: DownloadSettingsEntity,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit,
  onResetSettings: () -> Unit = {},
  appearanceConfig: AppearanceStudioConfig? = null,
  onUpdateAppearanceConfig: ((AppearanceStudioConfig) -> Unit)? = null,
  showActionButtons: Boolean = true
) {
  val config = appearanceConfig ?: remember(settings.glassComponentOverridesJson) {
    AppearanceStudioConfig.fromOverridesJson(settings.glassComponentOverridesJson)
  }
  val isLiveDraftMode = !showActionButtons

  var editingTarget by remember { mutableStateOf(ColorStudioTarget.PRIMARY) }
  var draftPrimaryHex by remember(settings.primaryColorHex, isLiveDraftMode) {
    mutableStateOf(settings.primaryColorHex)
  }
  var draftSecondaryHex by remember(settings.secondaryColorHex, isLiveDraftMode) {
    mutableStateOf(settings.secondaryColorHex)
  }
  var draftThemeMode by remember(settings.themeMode, isLiveDraftMode) {
    mutableStateOf(settings.themeMode)
  }

  val fallbackForTarget = when (editingTarget) {
    ColorStudioTarget.PRIMARY -> "#4B0082"
    ColorStudioTarget.SECONDARY -> "#6B2EB8"
    ColorStudioTarget.BACKGROUND -> if (JaasTheme.colors.isDark) "#000000" else "#FBF8FF"
    ColorStudioTarget.GLASS_TINT -> draftPrimaryHex
    ColorStudioTarget.NAV_ACTIVE -> draftPrimaryHex
    ColorStudioTarget.TEXT -> if (JaasTheme.colors.isDark) "#F5EFFD" else "#1D1A22"
    ColorStudioTarget.ICON -> if (JaasTheme.colors.isDark) "#C9BFE0" else "#4A4458"
  }

  val rawActiveHex = when (editingTarget) {
    ColorStudioTarget.PRIMARY -> if (isLiveDraftMode) settings.primaryColorHex else draftPrimaryHex
    ColorStudioTarget.SECONDARY -> if (isLiveDraftMode) settings.secondaryColorHex else draftSecondaryHex
    ColorStudioTarget.BACKGROUND -> config.backgroundColorHex
    ColorStudioTarget.GLASS_TINT -> config.glassTintColorHex
    ColorStudioTarget.NAV_ACTIVE -> config.navActiveColorHex
    ColorStudioTarget.TEXT -> config.textColorHex
    ColorStudioTarget.ICON -> config.iconColorHex
  }
  val activeDisplayHex = rawActiveHex.ifBlank { fallbackForTarget }
  val parsedColor = parseHexColor(activeDisplayHex, Color(0xFF4B0082))

  val hsv = remember(activeDisplayHex) {
    FloatArray(3).also { arr ->
      AndroidColor.RGBToHSV(
        (parsedColor.red * 255).roundToInt().coerceIn(0, 255),
        (parsedColor.green * 255).roundToInt().coerceIn(0, 255),
        (parsedColor.blue * 255).roundToInt().coerceIn(0, 255),
        arr
      )
    }
  }

  var hue by remember(editingTarget, activeDisplayHex) { mutableFloatStateOf(hsv[0]) }
  var saturation by remember(editingTarget, activeDisplayHex) { mutableFloatStateOf(hsv[1]) }
  var value by remember(editingTarget, activeDisplayHex) { mutableFloatStateOf(hsv[2]) }
  var hexInput by remember(editingTarget, activeDisplayHex) { mutableStateOf(activeDisplayHex) }

  fun emitHex(hex: String) {
    val norm = SettingsValidator.normalizeHexColorOrNull(hex) ?: return
    when (editingTarget) {
      ColorStudioTarget.PRIMARY -> {
        draftPrimaryHex = norm
        if (isLiveDraftMode) onUpdateSettings(settings.copy(primaryColorHex = norm))
      }
      ColorStudioTarget.SECONDARY -> {
        draftSecondaryHex = norm
        if (isLiveDraftMode) onUpdateSettings(settings.copy(secondaryColorHex = norm))
      }
      ColorStudioTarget.BACKGROUND -> {
        val next = config.copy(backgroundColorHex = norm)
        if (onUpdateAppearanceConfig != null) onUpdateAppearanceConfig(next)
        else if (isLiveDraftMode) {
          onUpdateSettings(settings.copy(glassComponentOverridesJson = next.mergeIntoOverridesJson(settings.glassComponentOverridesJson)))
        }
      }
      ColorStudioTarget.GLASS_TINT -> {
        val next = config.copy(glassTintColorHex = norm)
        if (onUpdateAppearanceConfig != null) onUpdateAppearanceConfig(next)
        else if (isLiveDraftMode) {
          onUpdateSettings(settings.copy(glassComponentOverridesJson = next.mergeIntoOverridesJson(settings.glassComponentOverridesJson)))
        }
      }
      ColorStudioTarget.NAV_ACTIVE -> {
        val next = config.copy(navActiveColorHex = norm)
        if (onUpdateAppearanceConfig != null) onUpdateAppearanceConfig(next)
        else if (isLiveDraftMode) {
          onUpdateSettings(settings.copy(glassComponentOverridesJson = next.mergeIntoOverridesJson(settings.glassComponentOverridesJson)))
        }
      }
      ColorStudioTarget.TEXT -> {
        val next = config.copy(textColorHex = norm)
        if (onUpdateAppearanceConfig != null) onUpdateAppearanceConfig(next)
        else if (isLiveDraftMode) {
          onUpdateSettings(settings.copy(glassComponentOverridesJson = next.mergeIntoOverridesJson(settings.glassComponentOverridesJson)))
        }
      }
      ColorStudioTarget.ICON -> {
        val next = config.copy(iconColorHex = norm)
        if (onUpdateAppearanceConfig != null) onUpdateAppearanceConfig(next)
        else if (isLiveDraftMode) {
          onUpdateSettings(settings.copy(glassComponentOverridesJson = next.mergeIntoOverridesJson(settings.glassComponentOverridesJson)))
        }
      }
    }
  }

  fun clearOptionalTarget() {
    val next = when (editingTarget) {
      ColorStudioTarget.BACKGROUND -> config.copy(backgroundColorHex = "")
      ColorStudioTarget.GLASS_TINT -> config.copy(glassTintColorHex = "")
      ColorStudioTarget.NAV_ACTIVE -> config.copy(navActiveColorHex = "")
      ColorStudioTarget.TEXT -> config.copy(textColorHex = "")
      ColorStudioTarget.ICON -> config.copy(iconColorHex = "")
      else -> return
    }
    if (onUpdateAppearanceConfig != null) onUpdateAppearanceConfig(next)
    else onUpdateSettings(settings.copy(glassComponentOverridesJson = next.mergeIntoOverridesJson(settings.glassComponentOverridesJson)))
  }

  fun updateFromHsv(h: Float, s: Float, v: Float) {
    hue = h.coerceIn(0f, 360f)
    saturation = s.coerceIn(0f, 1f)
    value = v.coerceIn(0f, 1f)
    val rgbInt = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value))
    val hex = String.format(Locale.US, "#%06X", 0xFFFFFF and rgbInt)
    hexInput = hex
    emitHex(hex)
  }

  fun updateFromRgb(r: Int, g: Int, b: Int) {
    val hex = String.format(Locale.US, "#%02X%02X%02X", r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    hexInput = hex
    val arr = FloatArray(3)
    AndroidColor.RGBToHSV(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255), arr)
    hue = arr[0]
    saturation = arr[1]
    value = arr[2]
    emitHex(hex)
  }

  val activeMode = if (isLiveDraftMode) settings.themeMode else draftThemeMode

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 12.dp, vertical = 8.dp),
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
        SettingsTonalIconSquare(icon = Icons.Default.Palette)
        Text("Dynamic Color Studio", style = JaasTheme.typography.cardTitle)
      }
      Box(
        modifier = Modifier
          .clip(CircleShape)
          .background(parsedColor.copy(alpha = 0.2f))
          .padding(horizontal = 10.dp, vertical = 4.dp)
      ) {
        Text(
          text = editingTarget.label,
          style = JaasTheme.typography.metadata,
          color = MaterialTheme.colorScheme.onSurface
        )
      }
    }

    // Mode Selector: Single vs Dual
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilterChip(
        selected = activeMode != "DUAL",
        onClick = {
          draftThemeMode = "SINGLE"
          if (editingTarget == ColorStudioTarget.SECONDARY) editingTarget = ColorStudioTarget.PRIMARY
          if (isLiveDraftMode) {
            onUpdateSettings(settings.copy(themeMode = "SINGLE"))
          }
        },
        label = { Text("Single Color") },
        modifier = Modifier.testTag("chip_single_color")
      )
      FilterChip(
        selected = activeMode == "DUAL",
        onClick = {
          draftThemeMode = "DUAL"
          if (isLiveDraftMode) {
            onUpdateSettings(settings.copy(themeMode = "DUAL"))
          }
        },
        label = { Text("Dual Color") },
        modifier = Modifier.testTag("chip_dual_color")
      )
    }

    // 7 Dynamic Color Targets
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      ColorStudioTarget.entries
        .filter { it != ColorStudioTarget.SECONDARY || activeMode == "DUAL" }
        .forEach { target ->
          FilterChip(
            selected = editingTarget == target,
            onClick = { editingTarget = target },
            label = { Text(target.label, style = JaasTheme.typography.metadata) },
            modifier = Modifier.testTag("studio_color_target_${target.id.lowercase(Locale.US)}")
          )
        }
    }

    if (editingTarget.optional && rawActiveHex.isNotBlank()) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Custom ${editingTarget.label}: $rawActiveHex",
          style = JaasTheme.typography.metadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = { clearOptionalTarget() }) {
          Text("Use Default")
        }
      }
    }

    // Quick Color Palettes
    Text("Preset Palettes", style = JaasTheme.typography.navLabel)
    val quickPalettes = listOf(
      "Purple" to "#4B0082",
      "Violet" to "#8A2BE2",
      "Blue" to "#0056B3",
      "Cyan" to "#00B4D8",
      "Teal" to "#008080",
      "Green" to "#2E8B57",
      "Emerald" to "#198754",
      "Orange" to "#E85D04",
      "Red" to "#DC2626",
      "Pink" to "#EC4899",
      "Rose" to "#F43F5E",
      "Amber" to "#D97706",
      "Black" to "#000000",
      "Obsidian" to "#0D0816",
      "Pearl" to "#FBF8FF"
    )
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      quickPalettes.forEach { (name, hex) ->
        val col = parseHexColor(hex, Color.Gray)
        val isSelected = activeDisplayHex.equals(hex, ignoreCase = true)
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(36.dp)
            .clip(CircleShape)
            .background(col)
            .border(
              width = if (isSelected) 2.5.dp else 1.dp,
              color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
              shape = CircleShape
            )
            .clickable {
              hexInput = hex
              emitHex(hex)
            }
            .testTag("palette_$name"),
          contentAlignment = Alignment.Center
        ) {
          if (isSelected) {
            Icon(
              imageVector = Icons.Default.Check,
              contentDescription = null,
              tint = if (col.red * 0.299f + col.green * 0.587f + col.blue * 0.114f > 0.6f) Color.Black else Color.White,
              modifier = Modifier.size(16.dp)
            )
          }
        }
      }
    }

    // 2D HSV Color Picker
    Text("Saturation & Brightness", style = JaasTheme.typography.navLabel)
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(148.dp)
        .clip(RoundedCornerShape(14.dp))
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
        .pointerInput(hue, editingTarget) {
          detectDragGestures { change, _ ->
            val s = change.position.x.coerceIn(0f, size.width.toFloat()) / size.width.toFloat()
            val v = 1f - (change.position.y.coerceIn(0f, size.height.toFloat()) / size.height.toFloat())
            updateFromHsv(hue, s, v)
          }
        }
        .pointerInput(hue, editingTarget) {
          detectTapGestures { offset ->
            val s = offset.x.coerceIn(0f, size.width.toFloat()) / size.width.toFloat()
            val v = 1f - (offset.y.coerceIn(0f, size.height.toFloat()) / size.height.toFloat())
            updateFromHsv(hue, s, v)
          }
        }
        .testTag("hsv_picker_2d")
    ) {
      val pureHueColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
      Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(brush = Brush.horizontalGradient(listOf(Color.White, pureHueColor)))
        drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        val thumbX = saturation * size.width
        val thumbY = (1f - value) * size.height
        drawCircle(color = Color.White, radius = 9.dp.toPx(), center = Offset(thumbX, thumbY))
        drawCircle(color = parsedColor, radius = 7.dp.toPx(), center = Offset(thumbX, thumbY), style = Stroke(width = 2.5.dp.toPx()))
      }
    }

    // Hue Spectrum Bar
    Text("Hue (${hue.roundToInt()}°)", style = JaasTheme.typography.navLabel)
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(30.dp)
        .clip(RoundedCornerShape(15.dp))
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(15.dp))
        .pointerInput(editingTarget) {
          detectDragGestures { change, _ ->
            val h = (change.position.x.coerceIn(0f, size.width.toFloat()) / size.width.toFloat()) * 360f
            updateFromHsv(h, saturation, value)
          }
        }
        .pointerInput(editingTarget) {
          detectTapGestures { offset ->
            val h = (offset.x.coerceIn(0f, size.width.toFloat()) / size.width.toFloat()) * 360f
            updateFromHsv(h, saturation, value)
          }
        }
        .testTag("hue_spectrum_bar")
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val rainbow = (0..6).map { i -> Color(AndroidColor.HSVToColor(floatArrayOf(i * 60f, 1f, 1f))) }
        drawRect(brush = Brush.horizontalGradient(rainbow))
        val thumbX = (hue / 360f) * size.width
        drawCircle(color = Color.White, radius = 10.dp.toPx(), center = Offset(thumbX, size.height / 2f))
        drawCircle(color = parsedColor, radius = 7.5.dp.toPx(), center = Offset(thumbX, size.height / 2f), style = Stroke(width = 2.5.dp.toPx()))
      }
    }

    // RGB Adjustment Sliders
    val rInt = (parsedColor.red * 255).roundToInt().coerceIn(0, 255)
    val gInt = (parsedColor.green * 255).roundToInt().coerceIn(0, 255)
    val bInt = (parsedColor.blue * 255).roundToInt().coerceIn(0, 255)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text("RGB ($rInt, $gInt, $bInt)", style = JaasTheme.typography.navLabel)
      RgbSliderRow("R", rInt, Color(0xFFEF4444)) { updateFromRgb(it, gInt, bInt) }
      RgbSliderRow("G", gInt, Color(0xFF22C55E)) { updateFromRgb(rInt, it, bInt) }
      RgbSliderRow("B", bInt, Color(0xFF3B82F6)) { updateFromRgb(rInt, gInt, it) }
    }

    // HEX Editor
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(44.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(parsedColor)
          .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
      )
      val normalizedHex = SettingsValidator.normalizeHexColorOrNull(hexInput)
      val isHexError = hexInput.isNotEmpty() && normalizedHex == null

      OutlinedTextField(
        value = hexInput,
        onValueChange = { input ->
          hexInput = input
          val norm = SettingsValidator.normalizeHexColorOrNull(input)
          if (norm != null) {
            emitHex(norm)
          }
        },
        isError = isHexError,
        label = { Text("${editingTarget.label} HEX (#RRGGBB)") },
        supportingText = if (isHexError) {
          { Text("Enter valid 6-digit hex (e.g. #8A2BE2)") }
        } else null,
        modifier = Modifier
          .weight(1f)
          .testTag("input_hex_color"),
        singleLine = true,
        shape = RoundedCornerShape(14.dp)
      )
    }

    if (showActionButtons) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = JaasTheme.colors.glassSurfaceElevated,
        border = BorderStroke(JaasTheme.elevation.glassBorderWidth, parsedColor.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Button(
            onClick = {},
            colors = ButtonDefaults.buttonColors(containerColor = parseHexColor(draftPrimaryHex, parsedColor)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.height(36.dp)
          ) {
            Text("Primary", style = JaasTheme.typography.button)
          }
          if (activeMode == "DUAL") {
            Button(
              onClick = {},
              colors = ButtonDefaults.buttonColors(containerColor = parseHexColor(draftSecondaryHex, Color.Cyan)),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.height(36.dp)
            ) {
              Text("Secondary", style = JaasTheme.typography.button)
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Button(
          onClick = {
            val resolvedMode = if (draftThemeMode == "SINGLE" && settings.themeMode.uppercase() in setOf("PEARL_LIGHT", "AMOLED_DARK", "SYSTEM_DEFAULT")) {
              settings.themeMode
            } else {
              draftThemeMode
            }
            onUpdateSettings(
              settings.copy(
                themeMode = resolvedMode,
                primaryColorHex = draftPrimaryHex,
                secondaryColorHex = draftSecondaryHex
              )
            )
          },
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .weight(1f)
            .testTag("btn_apply_color_studio")
        ) {
          Text("Apply Changes", style = JaasTheme.typography.button)
        }
        OutlinedButton(
          onClick = {
            onResetSettings()
            draftPrimaryHex = "#4B0082"
            draftSecondaryHex = "#6B2EB8"
            draftThemeMode = "SINGLE"
          },
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .weight(1f)
            .testTag("btn_reset_color_studio")
        ) {
          Text("Reset Defaults", style = JaasTheme.typography.button)
        }
      }
    }
  }
}

@Composable
private fun RgbSliderRow(
  channel: String,
  value: Int,
  accent: Color,
  onChange: (Int) -> Unit
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Text(
      text = channel,
      style = JaasTheme.typography.metadata,
      color = accent,
      modifier = Modifier.size(16.dp)
    )
    Slider(
      value = value.toFloat(),
      onValueChange = { onChange(it.roundToInt().coerceIn(0, 255)) },
      valueRange = 0f..255f,
      modifier = Modifier.weight(1f)
    )
    Text(
      text = value.toString(),
      style = JaasTheme.typography.metadata,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(28.dp)
    )
  }
}
