package com.example.ui.browser

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.entity.BrowserHistoryEntity
import com.example.ui.components.ExpressiveLinearProgressBar
import com.example.ui.components.PremiumButtonStyle
import com.example.ui.components.PremiumGlassButton
import com.example.ui.components.PremiumGlassCard
import com.example.ui.components.PremiumSectionHeader
import com.example.ui.components.PremiumStatusChip
import com.example.ui.components.PremiumStatusTone
import com.example.ui.components.expressivePressScale
import com.example.ui.theme.JaasTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class QuickAccessItem(
  val title: String,
  val subtitle: String,
  val url: String,
  val icon: ImageVector
)

private val DefaultQuickAccessSites = listOf(
  QuickAccessItem("Google", "Search", "https://www.google.com", Icons.Default.Search),
  QuickAccessItem("Wikipedia", "Encyclopedia", "https://www.wikipedia.org", Icons.AutoMirrored.Filled.MenuBook),
  QuickAccessItem("Archive.org", "Open Media", "https://archive.org", Icons.Default.Inventory2),
  QuickAccessItem("GitHub", "Releases", "https://github.com", Icons.Default.Code),
  QuickAccessItem("Wikimedia", "Commons", "https://commons.wikimedia.org", Icons.Default.PermMedia),
  QuickAccessItem("Ubuntu", "ISO Mirrors", "https://ubuntu.com/download", Icons.Default.Album)
)

@Composable
internal fun BrowserTopBar(
  activeTab: BrowserTabState,
  tabCount: Int,
  addressInput: String,
  onAddressInputChange: (String) -> Unit,
  onClearAddress: () -> Unit,
  onPasteAddress: () -> Unit,
  onSubmitAddress: () -> Unit,
  onOpenTabSwitcher: () -> Unit
) {
  val colors = JaasTheme.colors
  val spacing = JaasTheme.spacing
  val elevation = JaasTheme.elevation

  val barContainerColor = if (activeTab.isPrivate) {
    colors.glassSurfaceElevated
  } else {
    colors.glassSurface
  }
  val topBorderColor = when {
    activeTab.sslWarningMessage != null -> colors.onErrorContainer.copy(alpha = 0.45f)
    activeTab.isPrivate -> colors.glassBorderStrong
    else -> colors.glassBorder
  }

  Surface(
    tonalElevation = elevation.none,
    shadowElevation = elevation.none,
    color = barContainerColor
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            brush = Brush.verticalGradient(
              colors = listOf(
                if (activeTab.isPrivate) colors.violetGlow.copy(alpha = 0.7f) else colors.glassHighlight.copy(
                  alpha = if (colors.isDark) 0.05f else 0.25f
                ),
                Color.Transparent
              )
            )
          )
          .statusBarsPadding()
          .padding(horizontal = spacing.screenHorizontal, vertical = 4.dp),
        contentAlignment = Alignment.Center
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 820.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          // Top row: Security badge + Page title + Status chip + Tab switcher pill
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier
                .weight(1f)
                .padding(end = 6.dp)
            ) {
              Box(
                modifier = Modifier
                  .size(26.dp)
                  .clip(RoundedCornerShape(JaasTheme.radius.chip))
                  .background(
                    when {
                      activeTab.sslWarningMessage != null -> colors.errorContainer
                      activeTab.isPrivate -> MaterialTheme.colorScheme.primaryContainer
                      activeTab.isSecureHttps -> MaterialTheme.colorScheme.primaryContainer
                      else -> colors.glassSurfaceElevated
                    }
                  )
                  .border(
                    width = elevation.glassBorderWidth,
                    color = when {
                      activeTab.sslWarningMessage != null -> colors.onErrorContainer.copy(alpha = 0.30f)
                      activeTab.isPrivate || activeTab.isSecureHttps -> colors.glassBorder.copy(alpha = 0.55f)
                      else -> colors.glassBorder.copy(alpha = 0.40f)
                    },
                    shape = RoundedCornerShape(JaasTheme.radius.chip)
                  ),
                contentAlignment = Alignment.Center
              ) {
              Icon(
                imageVector = when {
                  activeTab.isPrivate -> Icons.Default.VisibilityOff
                  activeTab.sslWarningMessage != null -> Icons.Default.GppBad
                  activeTab.isSecureHttps -> Icons.Default.Lock
                  else -> Icons.Default.LockOpen
                },
                contentDescription = when {
                  activeTab.isPrivate -> "Private browsing tab"
                  activeTab.sslWarningMessage != null -> "SSL error blocked"
                  activeTab.isSecureHttps -> "Secure HTTPS connection"
                  else -> "Insecure HTTP connection"
                },
                tint = when {
                  activeTab.sslWarningMessage != null -> colors.onErrorContainer
                  activeTab.isPrivate || activeTab.isSecureHttps -> MaterialTheme.colorScheme.onPrimaryContainer
                  else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(JaasTheme.iconSize.sm)
              )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = if (activeTab.isPrivate) "Private · ${activeTab.title}" else activeTab.title,
                style = JaasTheme.typography.cardTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
              )
              val subtitleText: String? = when {
                activeTab.sslWarningMessage != null -> "Certificate blocked"
                activeTab.isLoading && activeTab.progress in 1..99 -> "Loading ${activeTab.progress}%"
                activeTab.showNewTabPage && activeTab.isPrivate -> "Private session"
                activeTab.showNewTabPage -> null
                activeTab.isSecureHttps -> "Encrypted HTTPS"
                else -> "Unencrypted HTTP"
              }
              if (subtitleText != null) {
                Text(
                  text = subtitleText,
                  style = JaasTheme.typography.metadata,
                  color = if (activeTab.sslWarningMessage != null) {
                    colors.onErrorContainer
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            if (activeTab.isLoading && activeTab.progress in 1..99) {
              PremiumStatusChip(
                label = "${activeTab.progress}%",
                tone = PremiumStatusTone.Active,
                showDot = true
              )
            } else if (activeTab.isPrivate) {
              PremiumStatusChip(
                label = "Private",
                tone = PremiumStatusTone.Active,
                leadingIcon = Icons.Default.Shield
              )
            }

            Surface(
              onClick = onOpenTabSwitcher,
              shape = RoundedCornerShape(JaasTheme.radius.chip),
              color = MaterialTheme.colorScheme.primaryContainer,
              border = BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = 0.55f)),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("browser_tabs_button")
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.Tab,
                  contentDescription = "Open tabs ($tabCount)",
                  tint = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                  text = tabCount.toString(),
                  style = JaasTheme.typography.button,
                  color = MaterialTheme.colorScheme.onPrimaryContainer
                )
              }
            }
          }
        }

        // Compact Liquid Glass pill URL / Search bar with Clear, Paste & Go controls
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
          contentAlignment = Alignment.Center
        ) {
          Surface(
            shape = RoundedCornerShape(50),
            color = colors.glassSurfaceElevated,
            border = BorderStroke(
              width = elevation.glassBorderWidth,
              color = if (activeTab.sslWarningMessage != null) {
                colors.onErrorContainer.copy(alpha = 0.45f)
              } else {
                colors.glassBorder.copy(alpha = if (colors.isDark) 0.42f else 0.55f)
              }
            ),
            shadowElevation = elevation.none,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 44.dp)
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(
                imageVector = if (activeTab.isPrivate) Icons.Default.VisibilityOff else Icons.Default.Public,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(JaasTheme.iconSize.sm)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Box(
                modifier = Modifier
                  .weight(1f)
                  .padding(vertical = 4.dp),
                contentAlignment = Alignment.CenterStart
              ) {
                if (addressInput.isEmpty()) {
                  Text(
                    text = "Search or type URL",
                    style = JaasTheme.typography.body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
                BasicTextField(
                  value = addressInput,
                  onValueChange = onAddressInputChange,
                  singleLine = true,
                  textStyle = JaasTheme.typography.body.copy(
                    color = MaterialTheme.colorScheme.onSurface
                  ),
                  cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                  keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                  keyboardActions = KeyboardActions(onGo = { onSubmitAddress() }),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("browser_address_input")
                )
              }
              if (addressInput.isNotEmpty()) {
                IconButton(
                  onClick = onClearAddress,
                  modifier = Modifier
                    .size(48.dp)
                    .testTag("browser_clear_address_button")
                ) {
                  Box(
                    modifier = Modifier
                      .size(28.dp)
                      .clip(CircleShape)
                      .background(colors.glassSurfaceElevated),
                    contentAlignment = Alignment.Center
                  ) {
                    Icon(
                      imageVector = Icons.Default.Close,
                      contentDescription = "Clear address",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(14.dp)
                    )
                  }
                }
              }
              IconButton(
                onClick = onPasteAddress,
                modifier = Modifier
                  .size(48.dp)
                  .testTag("browser_paste_address_button")
              ) {
                Box(
                  modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(colors.glassSurfaceElevated),
                  contentAlignment = Alignment.Center
                ) {
                  Icon(
                    imageVector = Icons.Default.ContentPaste,
                    contentDescription = "Paste address",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                  )
                }
              }
              IconButton(
                onClick = onSubmitAddress,
                modifier = Modifier
                  .size(48.dp)
                  .testTag("browser_go_button")
              ) {
                Box(
                  modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                  contentAlignment = Alignment.Center
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Go to address",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp)
                  )
                }
              }
            }
          }
        }

        AnimatedVisibility(visible = activeTab.isLoading) {
          ExpressiveLinearProgressBar(
            progress = (activeTab.progress / 100f).coerceIn(0.06f, 1f),
            barHeight = 3.dp,
            showStopDot = false
          )
        }

        AnimatedVisibility(visible = activeTab.isPrivate) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (colors.isDark) 0.55f else 0.85f),
            shape = RoundedCornerShape(JaasTheme.radius.squircle),
            border = BorderStroke(elevation.glassBorderWidth, colors.glassBorderStrong),
            modifier = Modifier.fillMaxWidth()
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
              Icon(
                imageVector = Icons.Default.VisibilityOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(15.dp)
              )
              Text(
                text = "Private Tab: History won't be saved; cookies & cache clear on close.",
                style = JaasTheme.typography.metadata,
                color = MaterialTheme.colorScheme.onPrimaryContainer
              )
            }
          }
        }

        AnimatedVisibility(visible = activeTab.sslWarningMessage != null) {
          Surface(
            color = colors.errorContainer,
            shape = RoundedCornerShape(JaasTheme.radius.squircle),
            border = BorderStroke(elevation.glassBorderWidth, colors.onErrorContainer.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth()
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Security,
                contentDescription = "SSL error warning",
                tint = colors.onErrorContainer,
                modifier = Modifier.size(18.dp)
              )
              Text(
                text = activeTab.sslWarningMessage.orEmpty(),
                style = JaasTheme.typography.secondary,
                color = colors.onErrorContainer
              )
            }
          }
        }
      }
      }
      HorizontalDivider(
        thickness = elevation.glassBorderWidth,
        color = topBorderColor.copy(alpha = 0.45f)
      )
    }
  }
}

@Composable
internal fun BrowserBottomToolbar(
  activeTab: BrowserTabState,
  onBack: () -> Unit,
  onForward: () -> Unit,
  onRefreshOrStop: () -> Unit,
  onHome: () -> Unit,
  onFindDownloads: () -> Unit,
  onOpenHistory: () -> Unit
) {
  val colors = JaasTheme.colors
  val elevation = JaasTheme.elevation

  Surface(
    color = colors.glassSurfaceElevated,
    tonalElevation = elevation.none,
    shadowElevation = elevation.none,
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      HorizontalDivider(
        thickness = elevation.glassBorderWidth,
        color = colors.glassBorder.copy(alpha = if (colors.isDark) 0.35f else 0.45f)
      )
      BoxWithConstraints(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            brush = Brush.verticalGradient(
              colors = listOf(
                colors.glassHighlight.copy(alpha = if (colors.isDark) 0.05f else 0.25f),
                Color.Transparent
              )
            )
          ),
        contentAlignment = Alignment.Center
      ) {
        val isCompactWidth = maxWidth < 360.dp

        Row(
          modifier = Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .padding(horizontal = if (isCompactWidth) 2.dp else 6.dp, vertical = 1.dp),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically
        ) {
          ToolbarNavIconButton(
            onClick = onBack,
            enabled = activeTab.canGoBack && !activeTab.showNewTabPage,
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
            modifier = Modifier.testTag("browser_back_button")
          )
          ToolbarNavIconButton(
            onClick = onForward,
            enabled = activeTab.canGoForward && !activeTab.showNewTabPage,
            icon = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = "Forward",
            modifier = Modifier.testTag("browser_forward_button")
          )
          ToolbarNavIconButton(
            onClick = onRefreshOrStop,
            enabled = activeTab.isLoading || !activeTab.showNewTabPage,
            icon = if (activeTab.isLoading) Icons.Default.Close else Icons.Default.Refresh,
            contentDescription = if (activeTab.isLoading) "Stop loading" else "Reload",
            modifier = Modifier.testTag("browser_refresh_stop_button")
          )
          ToolbarNavIconButton(
            onClick = onHome,
            enabled = true,
            highlighted = activeTab.showNewTabPage,
            icon = Icons.Default.Home,
            contentDescription = "Home",
            modifier = Modifier.testTag("browser_home_button")
          )

          // Compact tonal "Find" (clipboard/page download scan) pill
          Surface(
            onClick = onFindDownloads,
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("browser_clipboard_button")
          ) {
            Row(
              modifier = Modifier.padding(
                horizontal = if (isCompactWidth) 8.dp else 12.dp,
                vertical = 7.dp
              ),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(if (isCompactWidth) 4.dp else 5.dp)
            ) {
              Icon(
                imageVector = Icons.Default.ContentPasteSearch,
                contentDescription = "Find downloads on this page",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(if (isCompactWidth) 15.dp else 16.dp)
              )
              Text(
                text = "Find",
                style = JaasTheme.typography.navLabel,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1
              )
            }
          }

          ToolbarNavIconButton(
            onClick = onOpenHistory,
            enabled = true,
            icon = Icons.Default.History,
            contentDescription = "History",
            modifier = Modifier.testTag("browser_history_button")
          )
        }
      }
    }
  }
}

@Composable
private fun ToolbarNavIconButton(
  onClick: () -> Unit,
  enabled: Boolean,
  icon: ImageVector,
  contentDescription: String,
  modifier: Modifier = Modifier,
  highlighted: Boolean = false
) {
  val colors = JaasTheme.colors
  val tint = when {
    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    highlighted -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurface
  }
  IconButton(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier.size(48.dp)
  ) {
    Box(
      modifier = Modifier
        .size(34.dp)
        .clip(CircleShape)
        .background(
          if (highlighted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
          else Color.Transparent
        )
        .then(
          if (highlighted) Modifier.border(JaasTheme.elevation.glassBorderWidth, colors.glassBorderStrong, CircleShape)
          else Modifier
        ),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier.size(JaasTheme.iconSize.md)
      )
    }
  }
}

@Composable
internal fun NewTabQuickAccessPage(
  isPrivate: Boolean,
  recentHistory: List<BrowserHistoryEntity>,
  onOpenUrl: (String) -> Unit
) {
  val colors = JaasTheme.colors
  val spacing = JaasTheme.spacing
  val elevation = JaasTheme.elevation

  Surface(
    color = Color.Transparent,
    modifier = Modifier.fillMaxSize()
  ) {
    BoxWithConstraints(
      modifier = Modifier.fillMaxSize(),
      contentAlignment = Alignment.TopCenter
    ) {
      val columnCount = 3
      val chunkedSites = remember(columnCount) { DefaultQuickAccessSites.chunked(columnCount) }

      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 760.dp)
          .testTag("browser_new_tab_list"),
        contentPadding = PaddingValues(
          start = spacing.screenHorizontal,
          end = spacing.screenHorizontal,
          top = spacing.xs,
          bottom = spacing.md
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        item {
          PremiumSectionHeader(
            title = "Quick access",
            leadingIcon = Icons.Default.Explore
          )
        }

        items(chunkedSites) { rowSites ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            rowSites.forEach { site ->
              val interactionSource = remember { MutableInteractionSource() }
              Surface(
                onClick = { onOpenUrl(site.url) },
                interactionSource = interactionSource,
                shape = RoundedCornerShape(JaasTheme.radius.squircle),
                color = colors.glassSurfaceElevated,
                shadowElevation = elevation.none,
                border = BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = if (colors.isDark) 0.25f else 0.35f)),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 66.dp)
                  .expressivePressScale(interactionSource, pressedScale = 0.96f)
              ) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .background(
                      brush = Brush.verticalGradient(
                        colors = listOf(
                          colors.glassHighlight.copy(alpha = if (colors.isDark) 0.05f else 0.25f),
                          Color.Transparent
                        )
                      )
                    )
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.Center
                ) {
                  Box(
                    modifier = Modifier
                      .size(28.dp)
                      .clip(RoundedCornerShape(9.dp))
                      .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                  ) {
                    Icon(
                      imageVector = site.icon,
                      contentDescription = site.title,
                      tint = MaterialTheme.colorScheme.onPrimaryContainer,
                      modifier = Modifier.size(15.dp)
                    )
                  }
                  Spacer(modifier = Modifier.height(4.dp))
                  Text(
                    text = site.title,
                    style = JaasTheme.typography.button,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                  )
                  Text(
                    text = site.subtitle,
                    style = JaasTheme.typography.metadata,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                  )
                }
              }
            }
            repeat(columnCount - rowSites.size) {
              Spacer(modifier = Modifier.weight(1f))
            }
          }
        }

        if (!isPrivate) {
          item {
            Spacer(modifier = Modifier.height(2.dp))
            PremiumSectionHeader(
              title = "Recent",
              leadingIcon = Icons.Default.History
            )
          }

          if (recentHistory.isEmpty()) {
            item {
              PremiumGlassCard(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                  Box(
                    modifier = Modifier
                      .size(30.dp)
                      .clip(RoundedCornerShape(9.dp))
                      .background(colors.glassSurfaceElevated),
                    contentAlignment = Alignment.Center
                  ) {
                    Icon(
                      imageVector = Icons.Default.HistoryToggleOff,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(16.dp)
                    )
                  }
                  Text(
                    text = "No recent pages",
                    style = JaasTheme.typography.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
              }
            }
          } else {
            items(recentHistory, key = { it.id }) { entry ->
              PremiumGlassCard(
                onClick = { onOpenUrl(entry.url) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Box(
                    modifier = Modifier
                      .size(30.dp)
                      .clip(RoundedCornerShape(9.dp))
                      .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                  ) {
                    Icon(
                      imageVector = Icons.Default.History,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onPrimaryContainer,
                      modifier = Modifier.size(16.dp)
                    )
                  }
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = entry.title.ifBlank { entry.url },
                      style = JaasTheme.typography.cardTitle,
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                    Text(
                      text = entry.url,
                      style = JaasTheme.typography.metadata,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                  }
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open ${entry.title.ifBlank { entry.url }}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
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

@Composable
internal fun DownloadConfirmationDialog(
  candidate: DownloadCandidate,
  destinationPath: String,
  duplicateWarningUrl: String?,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit
) {
  val colors = JaasTheme.colors
  var fileName by remember(candidate) { mutableStateOf(candidate.fileName) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = colors.glassSurfaceElevated,
    icon = {
      Box(
        modifier = Modifier
          .size(50.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(MaterialTheme.colorScheme.primaryContainer)
          .border(JaasTheme.elevation.glassBorderWidth, colors.glassBorderStrong, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Default.Download,
          contentDescription = "Confirm download",
          tint = MaterialTheme.colorScheme.onPrimaryContainer
        )
      }
    },
    title = {
      Text(
        text = "Confirm Download",
        style = MaterialTheme.typography.titleLarge
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (duplicateWarningUrl != null) {
          Surface(
            color = colors.errorContainer,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(JaasTheme.elevation.glassBorderWidth, colors.onErrorContainer.copy(alpha = 0.25f))
          ) {
            Text(
              text = "An active download for this URL already exists.",
              style = MaterialTheme.typography.bodySmall,
              color = colors.onErrorContainer,
              modifier = Modifier.padding(10.dp)
            )
          }
        }
        OutlinedTextField(
          value = fileName,
          onValueChange = { fileName = it },
          label = { Text("File name") },
          singleLine = true,
          shape = RoundedCornerShape(JaasTheme.radius.buttonSmall),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("download_confirm_filename_input")
        )
        PremiumGlassCard(
          contentPadding = PaddingValues(12.dp)
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "URL: ${candidate.url}",
              style = JaasTheme.typography.secondary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
              text = "Type: ${candidate.mimeType} · Size: ${BrowserUrlUtils.formatDisplayFileSize(candidate.contentLength)}",
              style = JaasTheme.typography.button,
              color = MaterialTheme.colorScheme.onSurface
            )
            Text(
              text = "Save to: $destinationPath",
              style = JaasTheme.typography.metadata,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
    },
    confirmButton = {
      PremiumGlassButton(
        text = "Start Download",
        onClick = { onConfirm(fileName) },
        enabled = duplicateWarningUrl == null && fileName.isNotBlank(),
        style = PremiumButtonStyle.Primary,
        leadingIcon = Icons.Default.Download,
        modifier = Modifier.testTag("download_confirm_start_button")
      )
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("download_confirm_cancel_button")
      ) {
        Text("Cancel")
      }
    }
  )
}

@Composable
internal fun TabSwitcherDialog(
  tabs: List<BrowserTabState>,
  activeTabId: String,
  onDismiss: () -> Unit,
  onSelectTab: (String) -> Unit,
  onCloseTab: (String) -> Unit,
  onNewTab: () -> Unit,
  onNewPrivateTab: () -> Unit
) {
  val colors = JaasTheme.colors
  val privateCount = tabs.count { it.isPrivate }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = colors.glassSurfaceElevated,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Tabs (${tabs.size})",
          style = MaterialTheme.typography.titleLarge
        )
        if (privateCount > 0) {
          PremiumStatusChip(
            label = "$privateCount Private",
            tone = PremiumStatusTone.Active,
            leadingIcon = Icons.Default.VisibilityOff
          )
        }
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          PremiumGlassButton(
            text = "New Tab",
            onClick = onNewTab,
            style = PremiumButtonStyle.Primary,
            leadingIcon = Icons.Default.Add,
            modifier = Modifier
              .weight(1f)
              .testTag("new_normal_tab_button")
          )
          PremiumGlassButton(
            text = "Private",
            onClick = onNewPrivateTab,
            style = PremiumButtonStyle.Glass,
            leadingIcon = Icons.Default.VisibilityOff,
            modifier = Modifier
              .weight(1f)
              .testTag("new_private_tab_button")
          )
        }

        Surface(
          color = colors.glassSurfaceElevated,
          shape = RoundedCornerShape(JaasTheme.radius.squircle),
          border = BorderStroke(JaasTheme.elevation.glassBorderWidth, colors.glassBorder)
        ) {
          Text(
            text = BrowserUrlUtils.PRIVATE_BROWSING_NOTICE,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(10.dp)
          )
        }

        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 210.dp)
            .testTag("tab_switcher_list"),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          items(tabs, key = { it.id }) { tab ->
            val isSelected = tab.id == activeTabId
            PremiumGlassCard(
              elevated = isSelected,
              highlighted = isSelected,
              shape = RoundedCornerShape(16.dp),
              onClick = { onSelectTab(tab.id) },
              contentPadding = PaddingValues(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
              ) {
                Box(
                  modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                      if (isSelected) MaterialTheme.colorScheme.primaryContainer
                      else colors.glassSurfaceElevated
                    ),
                  contentAlignment = Alignment.Center
                ) {
                  Icon(
                    imageVector = if (tab.isPrivate) Icons.Default.VisibilityOff else Icons.Default.Public,
                    contentDescription = if (tab.isPrivate) "Private tab" else "Normal tab",
                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                  )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                  ) {
                    Text(
                      text = tab.title,
                      style = if (isSelected) JaasTheme.typography.button else JaasTheme.typography.body,
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isSelected) {
                      PremiumStatusChip(
                        label = "Active",
                        tone = PremiumStatusTone.Active
                      )
                    }
                  }
                  Text(
                    text = tab.url,
                    style = JaasTheme.typography.metadata,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
                IconButton(
                  onClick = { onCloseTab(tab.id) },
                  modifier = Modifier.size(48.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close tab ${tab.title}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                  )
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      PremiumGlassButton(
        text = "Done",
        onClick = onDismiss,
        style = PremiumButtonStyle.Primary
      )
    }
  )
}

@Composable
internal fun BrowserHistoryDialog(
  entries: List<BrowserHistoryEntity>,
  searchQuery: String,
  onSearchQueryChange: (String) -> Unit,
  onDismiss: () -> Unit,
  onOpenEntry: (BrowserHistoryEntity) -> Unit,
  onDeleteEntry: (Long) -> Unit,
  onClearAll: () -> Unit
) {
  val colors = JaasTheme.colors
  val dateFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.dialog),
    containerColor = colors.glassSurfaceElevated,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Browser History",
          style = MaterialTheme.typography.titleLarge
        )
        if (entries.isNotEmpty()) {
          TextButton(
            onClick = onClearAll,
            modifier = Modifier.testTag("history_clear_all_button")
          ) {
            Text("Clear All", style = JaasTheme.typography.button)
          }
        }
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
          shape = RoundedCornerShape(50),
          color = colors.glassSurfaceElevated,
          border = BorderStroke(JaasTheme.elevation.glassBorderWidth, colors.glassBorder)
        ) {
          TextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            singleLine = true,
            shape = RoundedCornerShape(50),
            colors = TextFieldDefaults.colors(
              focusedContainerColor = Color.Transparent,
              unfocusedContainerColor = Color.Transparent,
              focusedIndicatorColor = Color.Transparent,
              unfocusedIndicatorColor = Color.Transparent
            ),
            placeholder = { Text("Search history") },
            leadingIcon = {
              Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
              )
            },
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { onSearchQueryChange("") },
                  modifier = Modifier.size(48.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Clear history search",
                    modifier = Modifier.size(18.dp)
                  )
                }
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("history_search_input")
          )
        }

        if (entries.isEmpty()) {
          PremiumGlassCard {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Icon(
                imageVector = Icons.Default.HistoryToggleOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
              )
              Text(
                text = if (searchQuery.isBlank()) "No history" else "No matching pages found.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        } else {
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 210.dp)
              .testTag("history_entries_list"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            items(entries, key = { it.id }) { entry ->
              PremiumGlassCard(
                shape = RoundedCornerShape(14.dp),
                onClick = { onOpenEntry(entry) },
                contentPadding = PaddingValues(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.fillMaxWidth()
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = entry.title.ifBlank { entry.url },
                      style = JaasTheme.typography.cardTitle,
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                    Text(
                      text = entry.url,
                      style = JaasTheme.typography.metadata,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                      text = dateFormatter.format(Date(entry.visitedAt)),
                      style = JaasTheme.typography.navLabel,
                      color = MaterialTheme.colorScheme.primary
                    )
                  }
                  IconButton(
                    onClick = { onDeleteEntry(entry.id) },
                    modifier = Modifier.size(48.dp)
                  ) {
                    Icon(
                      imageVector = Icons.Default.Delete,
                      contentDescription = "Delete history item",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(18.dp)
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      PremiumGlassButton(
        text = "Close",
        onClick = onDismiss,
        style = PremiumButtonStyle.Primary
      )
    }
  )
}
