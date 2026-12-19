package com.example.ui.settings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.blendColors
import com.example.ui.theme.liquidGlassSurfaceDecoration
import kotlin.math.roundToInt

enum class SettingsCategoryId(val tagKey: String) {
  GENERAL("general"),
  APPEARANCE("appearance"),
  APPEARANCE_STUDIO("appearance_studio"),
  NAVIGATION("navigation"),
  DOWNLOADS("downloads"),
  NETWORK("network"),
  STORAGE("storage"),
  BROWSER("browser"),
  TORRENT("torrent"),
  SCHEDULER("scheduler"),
  NOTIFICATIONS("notifications"),
  BACKUP("backup"),
  ABOUT("about")
}

data class SettingsCategoryMeta(
  val id: SettingsCategoryId,
  val title: String,
  val subtitle: String,
  val icon: ImageVector,
  val keywords: List<String>,
  val isPrimary: Boolean = true
)

fun buildSettingsCategories(): List<SettingsCategoryMeta> = listOf(
  SettingsCategoryMeta(
    id = SettingsCategoryId.GENERAL,
    title = "General Behavior",
    subtitle = "Auto-queue, warnings & confirm prompts",
    icon = Icons.Default.Tune,
    keywords = listOf("auto-queue", "duplicate", "confirm", "delete", "general", "behavior")
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.APPEARANCE,
    title = "Appearance & Language",
    subtitle = "AMOLED dark mode, colors, glass & language",
    icon = Icons.Default.Palette,
    keywords = listOf("appearance", "dark", "amoled", "theme", "language", "english", "malayalam", "translate", "glass", "preset", "transparency", "blur", "color", "palette", "studio", "background", "wallpaper", "gallery")
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.APPEARANCE_STUDIO,
    title = "Appearance Studio",
    subtitle = "Background image, dynamic colors & Liquid Glass",
    icon = Icons.Default.Palette,
    keywords = listOf("studio", "background", "wallpaper", "gallery", "image", "gradient", "solid", "preset", "color", "hex", "rgb", "hsv", "tint", "glow", "reflection", "blur", "opacity", "icon", "text")
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.NAVIGATION,
    title = "Navigation Bar",
    subtitle = "Reorder, hide & resize floating navigation",
    icon = Icons.Default.Tune,
    keywords = listOf("navigation", "nav", "bottom", "bar", "floating", "capsule", "reorder", "drag", "hide", "show", "buttons", "compact", "height", "width", "size", "social")
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.DOWNLOADS,
    title = "Downloads & Engine Limits",
    subtitle = "Simultaneous downloads, connections & retry",
    icon = Icons.Default.Download,
    keywords = listOf("downloads", "simultaneous", "connections", "retry", "engine", "limit", "queue")
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.NETWORK,
    title = "Network & Bandwidth",
    subtitle = "Wi-Fi only, mobile data & speed limits",
    icon = Icons.Default.Wifi,
    keywords = listOf("network", "wifi", "mobile", "metered", "speed", "bandwidth", "cap", "throttle", "unit")
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.STORAGE,
    title = "Storage & Files",
    subtitle = "SAF folder, conflict policy & auto-categorize",
    icon = Icons.Default.Folder,
    keywords = listOf("storage", "saf", "folder", "conflict", "categorize", "space", "files", "directory")
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.BROWSER,
    title = "Browser & Security",
    subtitle = "Strict SSL validation & cookie cache",
    icon = Icons.Default.Public,
    keywords = listOf("browser", "ssl", "cookie", "webview", "privacy", "security")
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.TORRENT,
    title = "Torrent & Seeding",
    subtitle = "Auto-seed, DHT, torrent limits & stop ratio",
    icon = Icons.Default.Hub,
    keywords = listOf("torrent", "seed", "dht", "peer", "ratio", "bittorrent", "upload")
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.SCHEDULER,
    title = "Scheduler & Priority",
    subtitle = "Delayed start, queue priority & analytics",
    icon = Icons.Default.Schedule,
    keywords = listOf("scheduler", "delay", "priority", "timed", "queue", "analytics", "statistics")
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.NOTIFICATIONS,
    title = "Notifications & Sound",
    subtitle = "Download alerts & completion sound",
    icon = Icons.Default.Notifications,
    keywords = listOf("notification", "sound", "alert", "finish", "complete"),
    isPrimary = false
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.BACKUP,
    title = "Backup & Restore",
    subtitle = "Export JSON backup, import or reset defaults",
    icon = Icons.Default.CloudUpload,
    keywords = listOf("backup", "restore", "export", "import", "reset", "json"),
    isPrimary = false
  ),
  SettingsCategoryMeta(
    id = SettingsCategoryId.ABOUT,
    title = "About JAAS Download Pro",
    subtitle = "Version & app information",
    icon = Icons.Default.Info,
    keywords = listOf("about", "version", "jaas", "download", "info"),
    isPrimary = false
  )
)

@Composable
fun SettingsCategoryRow(
  category: SettingsCategoryMeta,
  isSelected: Boolean,
  onSelect: (anchorCenterYPx: Float) -> Unit,
  modifier: Modifier = Modifier
) {
  var centerYPx by remember { mutableFloatStateOf(-1f) }
  val colors = JaasTheme.colors
  val activeBg = if (isSelected) {
    MaterialTheme.colorScheme.primary.copy(alpha = if (colors.isDark) 0.16f else 0.08f)
  } else {
    Color.Transparent
  }

  Row(
    modifier = modifier
      .fillMaxWidth()
      .defaultMinSize(minHeight = 56.dp)
      .onGloballyPositioned { coords ->
        if (coords.isAttached) {
          centerYPx = coords.positionInWindow().y + (coords.size.height / 2f)
        }
      }
      .background(activeBg)
      .clickable { onSelect(centerYPx) }
      .padding(horizontal = 12.dp, vertical = 8.dp)
      .testTag("settings_category_item_${category.id.tagKey}"),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    SettingsTonalIconSquare(icon = category.icon)
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
      Text(
        text = category.title,
        style = JaasTheme.typography.cardTitle,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Text(
        text = category.subtitle,
        style = JaasTheme.typography.metadata,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
    Icon(
      imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
      contentDescription = "Open ${category.title}",
      tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(20.dp)
    )
  }
}

@Composable
fun SettingsCategoryPopup(
  category: SettingsCategoryMeta,
  anchorCenterYPx: Float,
  onDismiss: () -> Unit,
  content: @Composable ColumnScope.() -> Unit
) {
  val colors = JaasTheme.colors
  val density = LocalDensity.current
  val primaryColor = MaterialTheme.colorScheme.primary

  var visible by remember(category.id) { mutableStateOf(false) }
  LaunchedEffect(category.id) {
    visible = true
  }

  val scale by animateFloatAsState(
    targetValue = if (visible) 1f else 0.94f,
    animationSpec = spring(stiffness = Spring.StiffnessMedium),
    label = "settings_popup_scale"
  )
  val alphaAnim by animateFloatAsState(
    targetValue = if (visible) 1f else 0f,
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "settings_popup_alpha"
  )

  val popupShape = RoundedCornerShape(22.dp)
  val popupBg = if (colors.isDark) {
    blendColors(Color(0xFF07040E), primaryColor, (0.06f + colors.backgroundTintIntensity * 0.14f).coerceIn(0.06f, 0.20f))
      .copy(alpha = (0.90f - colors.glassTransparency * 0.16f).coerceIn(0.82f, 0.95f))
  } else {
    blendColors(Color(0xFFFAF6FF), primaryColor, (0.02f + colors.backgroundTintIntensity * 0.08f).coerceIn(0.02f, 0.10f))
      .copy(alpha = 0.95f)
  }
  val borderBrush = Brush.linearGradient(
    colors = if (colors.isDark) {
      listOf(
        Color.White.copy(alpha = 0.34f),
        primaryColor.copy(alpha = (0.48f + colors.glassBorderIntensity * 0.30f).coerceIn(0.36f, 0.78f)),
        colors.accentSecondary.copy(alpha = 0.28f)
      )
    } else {
      listOf(
        Color.White.copy(alpha = 0.72f),
        primaryColor.copy(alpha = 0.32f)
      )
    },
    start = Offset.Zero,
    end = Offset(800f, 600f)
  )

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      dismissOnBackPress = true,
      dismissOnClickOutside = true,
      decorFitsSystemWindows = false
    )
  ) {
    val statusTopPx = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
    val navBottomPx = with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() }
    val edgeMarginPx = with(density) { 14.dp.toPx() }

    BoxWithConstraints(
      modifier = Modifier
        .fillMaxSize()
        .imePadding()
    ) {
      val containerHeightPx = with(density) { maxHeight.toPx() }
      var popupHeightPx by remember(category.id) { mutableFloatStateOf(0f) }

      val minTopPx = statusTopPx + edgeMarginPx
      val maxBottomPx = (containerHeightPx - navBottomPx - edgeMarginPx).coerceAtLeast(minTopPx + 120f)
      val availableHeightDp = with(density) { (maxBottomPx - minTopPx).toDp() }.coerceAtLeast(220.dp)
      val maxPopupHeightDp = (availableHeightDp * 0.80f).coerceIn(220.dp, 600.dp)

      val targetYOffsetPx = if (popupHeightPx > 1f) {
        val preferredTop = if (anchorCenterYPx > 0f) {
          anchorCenterYPx - (popupHeightPx * 0.35f)
        } else {
          minTopPx + (maxBottomPx - minTopPx - popupHeightPx) / 2f
        }
        val maxTopPx = (maxBottomPx - popupHeightPx).coerceAtLeast(minTopPx)
        preferredTop.coerceIn(minTopPx, maxTopPx)
      } else {
        minTopPx + (maxBottomPx - minTopPx) * 0.10f
      }

      // Outside-tap scrim
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = (if (colors.isDark) 0.62f else 0.36f) * alphaAnim))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onDismiss
          )
          .testTag("settings_popup_scrim")
      )

      // Positioned Liquid Glass popup panel
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .offset { IntOffset(x = 0, y = targetYOffsetPx.roundToInt()) }
          .padding(horizontal = 14.dp),
        contentAlignment = Alignment.TopCenter
      ) {
        Surface(
          shape = popupShape,
          color = popupBg,
          tonalElevation = 0.dp,
          shadowElevation = 0.dp,
          border = BorderStroke(if (colors.isDark) 0.95.dp else 0.8.dp, borderBrush),
          modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .heightIn(max = maxPopupHeightDp)
            .onSizeChanged { popupHeightPx = it.height.toFloat() }
            .graphicsLayer {
              scaleX = scale
              scaleY = scale
              alpha = alphaAnim
            }
            .shadow(
              elevation = if (colors.isDark) 16.dp else 8.dp,
              shape = popupShape,
              ambientColor = Color.Black.copy(alpha = 0.65f),
              spotColor = primaryColor.copy(alpha = if (colors.isDark) 0.40f else 0.18f)
            )
            .clip(popupShape)
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = {}
            )
            .testTag("settings_category_popup")
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .liquidGlassSurfaceDecoration(
                shape = popupShape,
                accentColor = primaryColor,
                isDark = colors.isDark,
                glowAlpha = if (colors.isDark) 0.18f else 0.08f,
                specularIntensity = if (colors.isDark) 0.28f else 0.20f,
                nestingDepth = 0
              )
          ) {
            // Pinned popup header
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              SettingsTonalIconSquare(icon = category.icon)
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
              ) {
                Text(
                  text = category.title,
                  style = JaasTheme.typography.sectionHeading,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
                Text(
                  text = category.subtitle,
                  style = JaasTheme.typography.metadata,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
              IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("btn_close_category_popup")
              ) {
                Icon(
                  imageVector = Icons.Default.Close,
                  contentDescription = "Close ${category.title}",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(20.dp)
                )
              }
            }

            HorizontalDivider(
              thickness = 0.75.dp,
              color = JaasTheme.colors.glassBorder.copy(alpha = if (colors.isDark) 0.42f else 0.28f)
            )

            // Scrollable category content
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
              content = content
            )
          }
        }
      }
    }
  }
}
