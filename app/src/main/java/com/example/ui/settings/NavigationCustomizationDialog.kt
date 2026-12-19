package com.example.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.settings.NavigationStudioConfig
import com.example.data.settings.SettingsValidator
import com.example.ui.navigation.FloatingGlassOvalNavBar
import com.example.ui.navigation.Screen
import com.example.ui.navigation.resolveScreenForRoute
import com.example.ui.theme.JaasGlobalGlassBackdrop
import com.example.ui.theme.JaasTheme
import java.util.Locale
import kotlin.math.roundToInt

private enum class NavStudioTab(val label: String) {
  ITEMS("Buttons"),
  SIZE("Size & Spacing")
}

@Composable
fun NavigationCustomizationDialog(
  savedSettings: DownloadSettingsEntity,
  onApply: (DownloadSettingsEntity) -> Unit,
  onDismiss: () -> Unit
) {
  val initialConfig = remember(savedSettings.glassComponentOverridesJson) {
    NavigationStudioConfig.fromOverridesJson(savedSettings.glassComponentOverridesJson)
  }

  var draftConfig by remember(initialConfig) { mutableStateOf(initialConfig) }
  var activeTab by remember { mutableStateOf(NavStudioTab.ITEMS) }
  var previewRoute by remember { mutableStateOf(Screen.Home.route) }
  var infoMessage by remember { mutableStateOf<String?>(null) }

  val visibleScreens = remember(draftConfig) {
    draftConfig.visibleRoutes().mapNotNull(::resolveScreenForRoute)
      .ifEmpty { listOf(Screen.Home, Screen.Settings) }
  }
  val effectivePreviewRoute = if (visibleScreens.any { it.route == previewRoute }) {
    previewRoute
  } else {
    visibleScreens.first().route
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      dismissOnBackPress = true,
      dismissOnClickOutside = false,
      decorFitsSystemWindows = false
    )
  ) {
    val statusPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val primaryColor = MaterialTheme.colorScheme.primary
    val colors = JaasTheme.colors
    val panelShape = RoundedCornerShape(24.dp)
    val panelBg = if (colors.isDark) Color(0xEC07040E) else Color(0xF2FAF6FF)

    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = if (colors.isDark) 0.70f else 0.42f))
        .imePadding()
        .padding(
          start = 10.dp,
          end = 10.dp,
          top = statusPad + 8.dp,
          bottom = navPad + 8.dp
        ),
      contentAlignment = Alignment.Center
    ) {
      Surface(
        shape = panelShape,
        color = panelBg,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(
          width = 0.9.dp,
          brush = Brush.linearGradient(
            listOf(
              Color.White.copy(alpha = if (colors.isDark) 0.34f else 0.72f),
              primaryColor.copy(alpha = 0.48f)
            )
          )
        ),
        modifier = Modifier
          .widthIn(max = 560.dp)
          .fillMaxWidth()
          .fillMaxHeight(0.92f)
          .clip(panelShape)
          .testTag("nav_studio_dialog")
      ) {
        Column(modifier = Modifier.fillMaxSize()) {
          // Header
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            SettingsTonalIconSquare(icon = Icons.Default.Tune)
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Navigation Customization",
                style = JaasTheme.typography.sectionHeading,
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = "${visibleScreens.size} visible · ${draftConfig.widthFraction.times(100).roundToInt()}% × ${draftConfig.heightDp.roundToInt()}dp",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.testTag("nav_studio_btn_close")
            ) {
              Icon(Icons.Default.Close, contentDescription = "Close Navigation Customization", modifier = Modifier.size(20.dp))
            }
          }

          // Pinned live Floating Navigation preview
          val previewShape = RoundedCornerShape(18.dp)
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 6.dp)
              .height(104.dp)
              .clip(previewShape)
              .border(0.8.dp, colors.glassBorder.copy(alpha = 0.5f), previewShape)
              .testTag("nav_studio_preview_card"),
            contentAlignment = Alignment.BottomCenter
          ) {
            JaasGlobalGlassBackdrop(modifier = Modifier.fillMaxSize())
            Text(
              text = "Live Preview",
              style = JaasTheme.typography.metadata,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier
                .align(Alignment.TopStart)
                .padding(horizontal = 10.dp, vertical = 6.dp)
            )
            FloatingGlassOvalNavBar(
              items = visibleScreens,
              currentRoute = effectivePreviewRoute,
              config = draftConfig,
              onSelectRoute = { previewRoute = it },
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
            )
          }

          // Tabs
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            NavStudioTab.entries.forEach { tab ->
              FilterChip(
                selected = activeTab == tab,
                onClick = { activeTab = tab },
                label = { Text(tab.label, style = JaasTheme.typography.button) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("nav_studio_tab_${tab.name.lowercase(Locale.US)}")
              )
            }
          }

          HorizontalDivider(thickness = 0.75.dp, color = colors.glassBorder.copy(alpha = 0.35f))

          // Scrollable content
          Column(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            when (activeTab) {
              NavStudioTab.ITEMS -> {
                if (!infoMessage.isNullOrBlank()) {
                  Text(
                    text = infoMessage!!,
                    style = JaasTheme.typography.metadata,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 2.dp)
                  )
                }

                NavigationItemsTabContent(
                  config = draftConfig,
                  onConfigChange = { next, message ->
                    draftConfig = next.sanitize()
                    infoMessage = message
                  }
                )
              }

              NavStudioTab.SIZE -> {
                NavigationSizeTabContent(
                  config = draftConfig,
                  onConfigChange = { draftConfig = it.sanitize() }
                )
              }
            }
          }

          HorizontalDivider(thickness = 0.75.dp, color = colors.glassBorder.copy(alpha = 0.4f))

          // Footer: Cancel / Reset / Apply
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            TextButton(
              onClick = onDismiss,
              modifier = Modifier.testTag("nav_studio_btn_cancel")
            ) {
              Text("Cancel")
            }
            OutlinedButton(
              onClick = {
                draftConfig = NavigationStudioConfig()
                infoMessage = "Preview reset to default layout. Tap Apply to save."
              },
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.testTag("nav_studio_btn_reset")
            ) {
              Text("Reset")
            }
            Spacer(modifier = Modifier.weight(1f))
            Button(
              onClick = {
                val merged = draftConfig.mergeIntoOverridesJson(savedSettings.glassComponentOverridesJson)
                val validated = SettingsValidator.validate(
                  savedSettings.copy(glassComponentOverridesJson = merged)
                )
                onApply(validated)
                onDismiss()
              },
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.testTag("nav_studio_btn_apply")
            ) {
              Text("Apply")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun NavigationItemsTabContent(
  config: NavigationStudioConfig,
  onConfigChange: (NavigationStudioConfig, String?) -> Unit
) {
  val density = LocalDensity.current
  val colors = JaasTheme.colors
  val latestConfig by rememberUpdatedState(config)
  val latestOnConfigChange by rememberUpdatedState(onConfigChange)

  var draggingRoute by remember { mutableStateOf<String?>(null) }
  var dragOffsetY by remember { mutableFloatStateOf(0f) }
  var rowStepHeightPx by remember { mutableFloatStateOf(with(density) { 68.dp.toPx() }) }

  val hiddenRoutes = config.orderedRoutes.filter { it in config.hiddenRoutes }

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = "Drag handle or arrows to reorder",
        style = JaasTheme.typography.cardTitle,
        color = MaterialTheme.colorScheme.onSurface
      )
      Text(
        text = "Settings stays visible so customization remains accessible.",
        style = JaasTheme.typography.metadata,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    if (hiddenRoutes.isNotEmpty()) {
      TextButton(
        onClick = {
          onConfigChange(config.copy(hiddenRoutes = emptySet()), "All supported navigation buttons shown.")
        },
        modifier = Modifier.testTag("nav_btn_show_all")
      ) {
        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(" Show all")
      }
    }
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("nav_reorder_list"),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    config.orderedRoutes.forEachIndexed { index, route ->
      val screen = resolveScreenForRoute(route)
      if (screen != null) {
        key(route) {
          val label = stringResource(screen.labelRes)
        val isVisible = config.isRouteVisible(route)
        val canHide = config.canHideRoute(route)
        val isDragging = draggingRoute == route
        val elevationScale by animateFloatAsState(
          targetValue = if (isDragging) 1.025f else 1f,
          label = "nav_row_drag_scale"
        )
        val rowShape = RoundedCornerShape(14.dp)

        Surface(
          shape = rowShape,
          color = if (isDragging) {
            MaterialTheme.colorScheme.primary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
          } else {
            colors.glassSurfaceElevated
          },
          border = BorderStroke(
            width = if (isDragging) 1.2.dp else 0.75.dp,
            color = if (isDragging) MaterialTheme.colorScheme.primary else colors.glassBorder.copy(alpha = 0.45f)
          ),
          modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 1f else 0f)
            .onSizeChanged { size ->
              if (size.height > 0) {
                rowStepHeightPx = size.height.toFloat() + with(density) { 6.dp.toPx() }
              }
            }
            .graphicsLayer {
              translationY = if (isDragging) dragOffsetY else 0f
              scaleX = elevationScale
              scaleY = elevationScale
            }
            .testTag("nav_config_row_$route")
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 2.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            // Drag handle (48dp touch target)
            Box(
              modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .pointerInput(route) {
                  detectDragGestures(
                    onDragStart = {
                      draggingRoute = route
                      dragOffsetY = 0f
                    },
                    onDragEnd = {
                      draggingRoute = null
                      dragOffsetY = 0f
                    },
                    onDragCancel = {
                      draggingRoute = null
                      dragOffsetY = 0f
                    },
                    onDrag = { change, dragAmount ->
                      change.consume()
                      dragOffsetY += dragAmount.y
                      val threshold = rowStepHeightPx.coerceAtLeast(40f)
                      val currentIndex = latestConfig.orderedRoutes.indexOf(route)
                      if (currentIndex >= 0) {
                        if (dragOffsetY >= threshold && currentIndex < latestConfig.orderedRoutes.lastIndex) {
                          latestOnConfigChange(latestConfig.moveRoute(currentIndex, currentIndex + 1), null)
                          dragOffsetY -= threshold
                        } else if (dragOffsetY <= -threshold && currentIndex > 0) {
                          latestOnConfigChange(latestConfig.moveRoute(currentIndex, currentIndex - 1), null)
                          dragOffsetY += threshold
                        }
                      }
                    }
                  )
                }
                .testTag("nav_drag_handle_$route"),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = Icons.Default.DragIndicator,
                contentDescription = "Drag to reorder $label",
                tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
              )
            }

            Icon(
              imageVector = if (isVisible) screen.selectedIcon else screen.unselectedIcon,
              contentDescription = null,
              tint = if (isVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
              modifier = Modifier.size(20.dp)
            )

            Column(
              modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
            ) {
              Text(
                text = label,
                style = JaasTheme.typography.cardTitle,
                color = if (isVisible) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              val hint = when {
                route == NavigationStudioConfig.ROUTE_SETTINGS -> "Always visible"
                route == NavigationStudioConfig.ROUTE_SOCIAL_MEDIA && !isVisible -> "Hidden · Open from Home or Queue"
                !isVisible -> "Hidden"
                else -> "Visible · #${index + 1}"
              }
              Text(
                text = hint,
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }

            // Accessible Up / Down controls (48dp touch targets)
            IconButton(
              onClick = {
                if (index > 0) onConfigChange(config.moveRoute(index, index - 1), null)
              },
              enabled = index > 0,
              modifier = Modifier.testTag("nav_move_up_$route")
            ) {
              Icon(
                imageVector = Icons.Default.ArrowUpward,
                contentDescription = "Move $label up",
                modifier = Modifier.size(18.dp)
              )
            }
            IconButton(
              onClick = {
                if (index < config.orderedRoutes.lastIndex) onConfigChange(config.moveRoute(index, index + 1), null)
              },
              enabled = index < config.orderedRoutes.lastIndex,
              modifier = Modifier.testTag("nav_move_down_$route")
            ) {
              Icon(
                imageVector = Icons.Default.ArrowDownward,
                contentDescription = "Move $label down",
                modifier = Modifier.size(18.dp)
              )
            }

            Switch(
              checked = isVisible,
              enabled = !isVisible || canHide,
              onCheckedChange = { checked ->
                if (!checked && !canHide) {
                  val msg = if (route == NavigationStudioConfig.ROUTE_SETTINGS) {
                    "Settings stays visible so you can always reopen Navigation Customization."
                  } else {
                    "At least one navigation destination must remain visible."
                  }
                  onConfigChange(config, msg)
                } else {
                  onConfigChange(config.setRouteVisible(route, checked), null)
                }
              },
              modifier = Modifier.testTag("nav_visibility_switch_$route")
            )
          }
        }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NavigationSizeTabContent(
  config: NavigationStudioConfig,
  onConfigChange: (NavigationStudioConfig) -> Unit
) {
  Text("Quick Size Presets", style = JaasTheme.typography.cardTitle)
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    FilterChip(
      selected = config.heightDp <= 51f && config.widthFraction <= 0.88f,
      onClick = {
        val p = NavigationStudioConfig.compactPreset()
        onConfigChange(
          config.copy(
            widthFraction = p.widthFraction,
            heightDp = p.heightDp,
            horizontalPaddingDp = p.horizontalPaddingDp,
            verticalPaddingDp = p.verticalPaddingDp,
            iconSizeDp = p.iconSizeDp,
            labelSizeSp = p.labelSizeSp,
            itemSpacingDp = p.itemSpacingDp,
            cornerRadiusDp = p.cornerRadiusDp
          )
        )
      },
      label = { Text("Compact") },
      modifier = Modifier.testTag("nav_preset_compact")
    )
    FilterChip(
      selected = config.heightDp in 57f..59f && config.widthFraction >= 0.99f,
      onClick = {
        val p = NavigationStudioConfig()
        onConfigChange(
          config.copy(
            widthFraction = p.widthFraction,
            heightDp = p.heightDp,
            horizontalPaddingDp = p.horizontalPaddingDp,
            verticalPaddingDp = p.verticalPaddingDp,
            iconSizeDp = p.iconSizeDp,
            labelSizeSp = p.labelSizeSp,
            itemSpacingDp = p.itemSpacingDp,
            cornerRadiusDp = p.cornerRadiusDp
          )
        )
      },
      label = { Text("Default") },
      modifier = Modifier.testTag("nav_preset_default")
    )
    FilterChip(
      selected = config.heightDp >= 67f,
      onClick = {
        val p = NavigationStudioConfig.spaciousPreset()
        onConfigChange(
          config.copy(
            widthFraction = p.widthFraction,
            heightDp = p.heightDp,
            horizontalPaddingDp = p.horizontalPaddingDp,
            verticalPaddingDp = p.verticalPaddingDp,
            iconSizeDp = p.iconSizeDp,
            labelSizeSp = p.labelSizeSp,
            itemSpacingDp = p.itemSpacingDp,
            cornerRadiusDp = p.cornerRadiusDp
          )
        )
      },
      label = { Text("Spacious") },
      modifier = Modifier.testTag("nav_preset_spacious")
    )
  }

  HorizontalDivider(thickness = 0.75.dp, color = JaasTheme.colors.glassBorder.copy(alpha = 0.3f))

  NavSliderRow(
    label = "Navigation Width",
    valueLabel = "${(config.widthFraction * 100).roundToInt()}%",
    value = config.widthFraction,
    range = NavigationStudioConfig.MIN_WIDTH_FRACTION..NavigationStudioConfig.MAX_WIDTH_FRACTION,
    testTag = "nav_slider_width",
    onValueChange = { onConfigChange(config.copy(widthFraction = it)) }
  )
  NavSliderRow(
    label = "Navigation Height",
    valueLabel = "${config.heightDp.roundToInt()} dp",
    value = config.heightDp,
    range = NavigationStudioConfig.MIN_HEIGHT_DP..NavigationStudioConfig.MAX_HEIGHT_DP,
    testTag = "nav_slider_height",
    onValueChange = { onConfigChange(config.copy(heightDp = it)) }
  )
  NavSliderRow(
    label = "Horizontal Padding",
    valueLabel = "${config.horizontalPaddingDp.roundToInt()} dp",
    value = config.horizontalPaddingDp,
    range = NavigationStudioConfig.MIN_HORIZONTAL_PADDING_DP..NavigationStudioConfig.MAX_HORIZONTAL_PADDING_DP,
    testTag = "nav_slider_h_padding",
    onValueChange = { onConfigChange(config.copy(horizontalPaddingDp = it)) }
  )
  NavSliderRow(
    label = "Vertical Padding",
    valueLabel = "${config.verticalPaddingDp.roundToInt()} dp",
    value = config.verticalPaddingDp,
    range = NavigationStudioConfig.MIN_VERTICAL_PADDING_DP..NavigationStudioConfig.MAX_VERTICAL_PADDING_DP,
    testTag = "nav_slider_v_padding",
    onValueChange = { onConfigChange(config.copy(verticalPaddingDp = it)) }
  )
  NavSliderRow(
    label = "Icon Size",
    valueLabel = "${config.iconSizeDp.roundToInt()} dp",
    value = config.iconSizeDp,
    range = NavigationStudioConfig.MIN_ICON_SIZE_DP..NavigationStudioConfig.MAX_ICON_SIZE_DP,
    testTag = "nav_slider_icon_size",
    onValueChange = { onConfigChange(config.copy(iconSizeDp = it)) }
  )
  NavSliderRow(
    label = "Label Text Size",
    valueLabel = String.format(Locale.US, "%.1f sp", config.labelSizeSp),
    value = config.labelSizeSp,
    range = NavigationStudioConfig.MIN_LABEL_SIZE_SP..NavigationStudioConfig.MAX_LABEL_SIZE_SP,
    testTag = "nav_slider_label_size",
    onValueChange = { onConfigChange(config.copy(labelSizeSp = it)) }
  )
  NavSliderRow(
    label = "Item Spacing",
    valueLabel = "${config.itemSpacingDp.roundToInt()} dp",
    value = config.itemSpacingDp,
    range = NavigationStudioConfig.MIN_ITEM_SPACING_DP..NavigationStudioConfig.MAX_ITEM_SPACING_DP,
    testTag = "nav_slider_item_spacing",
    onValueChange = { onConfigChange(config.copy(itemSpacingDp = it)) }
  )
  NavSliderRow(
    label = "Capsule Corner Radius",
    valueLabel = "${config.cornerRadiusDp.roundToInt()} dp",
    value = config.cornerRadiusDp,
    range = NavigationStudioConfig.MIN_CORNER_RADIUS_DP..NavigationStudioConfig.MAX_CORNER_RADIUS_DP,
    testTag = "nav_slider_corner_radius",
    onValueChange = { onConfigChange(config.copy(cornerRadiusDp = it)) }
  )
}

@Composable
private fun NavSliderRow(
  label: String,
  valueLabel: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  testTag: String,
  onValueChange: (Float) -> Unit
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(label, style = JaasTheme.typography.secondary, color = MaterialTheme.colorScheme.onSurface)
      Text(valueLabel, style = JaasTheme.typography.metadata, color = MaterialTheme.colorScheme.primary)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onValueChange,
      valueRange = range,
      modifier = Modifier.testTag(testTag)
    )
  }
}
