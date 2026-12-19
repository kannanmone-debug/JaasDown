package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.GlassCard
import com.example.ui.theme.GlassContrastResolver
import com.example.ui.theme.GlassTier
import com.example.ui.theme.LocalBnjTextColors
import com.example.ui.theme.LocalLiquidGlassConfig
import com.example.ui.theme.adaptiveGlassAccent
import com.example.ui.theme.liquidGlassSurface
import com.example.ui.theme.resolveContextualAccent

/**
 * Centralized design tokens and theme-aware color resolvers for the Unified Settings Design System.
 * Ensures every Settings category, row, icon container, divider, and search bar shares one cohesive
 * visual language driven by Part 1 components and the active theme engine.
 */
internal object UnifiedSettingsTokens {
    val IconContainerSize = 32.dp
    val IconContainerCorner = 8.dp
    val IconGlyphSize = 17.dp
    val RowCornerRadius = 10.dp
    val TabCornerRadius = 8.dp
    val SearchCornerRadius = 10.dp
    val ListCornerRadius = 12.dp
    val MinRowHeight = 46.dp
    val SectionContentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)

    @Composable
    fun primaryAccent(): Color {
        val glass = LocalLiquidGlassConfig.current
        return adaptiveGlassAccent(
            resolveContextualAccent(glass.dynamicAccent, glass),
            glass.isDarkGlass
        )
    }

    @Composable
    fun secondaryAccent(): Color {
        val glass = LocalLiquidGlassConfig.current
        return adaptiveGlassAccent(
            resolveContextualAccent(glass.secondaryAccent, glass),
            glass.isDarkGlass
        )
    }
}

/**
 * Reusable subtle divider for separating settings groups cleanly on the 8dp grid.
 */
@Composable
internal fun UnifiedSettingsDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
        thickness = 0.75.dp
    )
}

/**
 * GlassCard-backed Settings category accordion row.
 * Preserves exact header semantics (title-only text, Expand/Collapse icon contentDescription)
 * with compact rounded corners, comfortable row height, and accent-tinted icon chip badge.
 */
@Composable
internal fun SettingsContinuousCategoryRow(
    title: String,
    @Suppress("UNUSED_PARAMETER") subtitle: String = "",
    icon: ImageVector,
    accentColor: Color,
    expanded: Boolean,
    collapsible: Boolean = true,
    @Suppress("UNUSED_PARAMETER") isFirstInGroup: Boolean = false,
    @Suppress("UNUSED_PARAMETER") isLastInGroup: Boolean = false,
    @Suppress("UNUSED_PARAMETER") showBottomDivider: Boolean = !isLastInGroup,
    onToggleExpand: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    val glassConfig = LocalLiquidGlassConfig.current
    val isDarkGlass = glassConfig.isDarkGlass
    val contextualAccent = resolveContextualAccent(accentColor, glassConfig)
    val resolvedAccent = adaptiveGlassAccent(contextualAccent, isDarkGlass)
    val iconShape = RoundedCornerShape(UnifiedSettingsTokens.IconContainerCorner)

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        cornerRadius = UnifiedSettingsTokens.ListCornerRadius,
        accentTint = if (expanded) contextualAccent else null,
        elevated = expanded,
        tier = if (expanded) GlassTier.ACTIVE else GlassTier.FROSTED,
        contentPadding = PaddingValues(0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = UnifiedSettingsTokens.MinRowHeight)
                .clickable(enabled = collapsible, onClick = onToggleExpand)
                .padding(horizontal = 12.dp, vertical = 7.dp)
                .testTag("${testTag}_header"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(UnifiedSettingsTokens.IconContainerSize)
                        .clip(iconShape)
                        .background(
                            resolvedAccent.copy(
                                alpha = when {
                                    expanded && isDarkGlass -> 0.24f
                                    expanded -> 0.16f
                                    isDarkGlass -> 0.16f
                                    else -> 0.11f
                                }
                            )
                        )
                        .border(
                            width = com.example.ui.theme.BnjUiStandards.BorderThickness,
                            color = resolvedAccent.copy(alpha = if (expanded) 0.52f else 0.26f),
                            shape = iconShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = resolvedAccent,
                        modifier = Modifier.size(UnifiedSettingsTokens.IconGlyphSize)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (collapsible) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (expanded) resolvedAccent.copy(alpha = if (isDarkGlass) 0.18f else 0.12f)
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDarkGlass) 0.06f else 0.05f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                        tint = if (expanded) resolvedAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                HorizontalDivider(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
                    thickness = 0.75.dp
                )
                content()
            }
        }
    }
}

/**
 * Compact global Settings Search bar with restrained Material 3 corners,
 * solid translucent fill, and high-contrast light/dark typography.
 */
@Composable
internal fun UnifiedSettingsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "Search settings (EQ, Gestures, HDR, Formats...)",
    testTag: String = "settings_search_input",
    modifier: Modifier = Modifier
) {
    val resolvedAccent = UnifiedSettingsTokens.primaryAccent()
    val textColors = LocalBnjTextColors.current
    val searchShape = RoundedCornerShape(UnifiedSettingsTokens.SearchCornerRadius)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = com.example.ui.theme.BnjUiStandards.SearchBarHeight)
            .liquidGlassSurface(
                shape = searchShape,
                accentTint = if (query.isNotEmpty()) resolvedAccent else null,
                elevated = false,
                tier = GlassTier.FROSTED
            )
            .padding(start = 12.dp, end = if (query.isNotEmpty()) 4.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = "Search Settings",
            tint = if (query.isNotEmpty()) resolvedAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            cursorBrush = SolidColor(resolvedAccent),
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp)
                .testTag(testTag),
            textStyle = MaterialTheme.typography.bodySmall.copy(
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurface
            ),
            singleLine = true,
            decorationBox = { innerTextField ->
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
                        color = textColors.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                innerTextField()
            }
        )
        if (query.isNotEmpty()) {
            val clearTag = if (testTag == "settings_search_input") "settings_search_clear" else "${testTag}_clear"
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier
                    .size(36.dp)
                    .testTag(clearTag)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Clear Search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Compact single-line horizontally scrollable tab strip for Settings categories.
 *
 * Uses [LazyRow] with stable keys and [rememberLazyListState] so tabs always stay on one
 * horizontal row without wrapping or clipping, auto-scroll the selected tab into view,
 * and maintain >= 4.5:1 contrast in both light and dark themes.
 */
@Composable
internal fun SettingsSubTabRow(
    tabs: List<String>,
    selectedTab: String,
    onSelectTab: (String) -> Unit,
    accentColor: Color = LocalLiquidGlassConfig.current.dynamicAccent,
    categoryKey: String = "",
    modifier: Modifier = Modifier
) {
    val glassStyle = LocalLiquidGlassConfig.current
    val isDarkGlass = glassStyle.isDarkGlass
    val resolvedAccent = adaptiveGlassAccent(
        resolveContextualAccent(accentColor, glassStyle),
        isDarkGlass
    )

    val listState = rememberLazyListState()
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)

    LaunchedEffect(selectedIndex, tabs) {
        if (tabs.isNotEmpty() && selectedIndex in tabs.indices) {
            listState.animateScrollToItem(index = selectedIndex, scrollOffset = -24)
        }
    }

    val rowTag = if (categoryKey.isNotBlank()) "settings_subtab_row_$categoryKey" else "settings_subtab_row"
    val tabShape = RoundedCornerShape(UnifiedSettingsTokens.TabCornerRadius)

    LazyRow(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .testTag(rowTag),
        horizontalArrangement = Arrangement.spacedBy(com.example.ui.theme.BnjUiStandards.ChipSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        itemsIndexed(
            items = tabs,
            key = { _, tabName -> "$categoryKey:$tabName" }
        ) { _, tabName ->
            val isSelected = tabName == selectedTab
            val bg = if (isSelected) {
                resolvedAccent
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDarkGlass) 0.08f else 0.06f)
            }
            val border = if (isSelected) {
                resolvedAccent
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
            }
            val labelColor = if (isSelected) {
                GlassContrastResolver.resolveReadableForeground(
                    surfaceEstimate = resolvedAccent,
                    isDarkGlass = false,
                    highContrast = true
                )
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            val normalizedTab = tabName.lowercase().replace(" & ", "_").replace(" ", "_")
            val tagSuffix = if (categoryKey.isNotBlank()) "${categoryKey}_$normalizedTab" else normalizedTab
            Box(
                modifier = Modifier
                    .heightIn(min = com.example.ui.theme.BnjUiStandards.ChipHeight)
                    .clip(tabShape)
                    .background(bg)
                    .border(com.example.ui.theme.BnjUiStandards.BorderThickness, border, tabShape)
                    .clickable { onSelectTab(tabName) }
                    .padding(com.example.ui.theme.BnjUiStandards.ChipPadding)
                    .testTag("settings_subtab_$tagSuffix"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tabName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = labelColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}


/**
 * Intelligent keyword matcher that maps global search queries to the exact canonical category subtab.
 * Supports all 7 canonical functional categories + About, plus nested filter tabs inside
 * Video → Decoder & HDR and Library & Storage → Formats.
 */
internal fun resolveActiveTab(category: String, query: String, defaultTab: String): String {
    if (query.isEmpty()) return defaultTab
    val q = query.lowercase()
    return when (category) {
        "appearance" -> when {
            q.contains("glass") || q.contains("blur") || q.contains("opacity") || q.contains("border") || q.contains("rim") || q.contains("frosted") || q.contains("obsidian") || q.contains("satin") || q.contains("crystal") -> "Liquid Glass"
            q.contains("wall") || q.contains("background") || q.contains("photo") || q.contains("gradient") || q.contains("text") -> "Wallpaper"
            q.contains("dynamic") || q.contains("extraction") -> "Dynamic Colors"
            q.contains("color") || q.contains("accent") || q.contains("single") || q.contains("two") || q.contains("hex") || q.contains("palette") || q.contains("hue") || q.contains("vibrance") -> "Colors"
            q.contains("art") || q.contains("album") || q.contains("clarity") || q.contains("vinyl") || q.contains("crop") || q.contains("smart fit") -> "Artwork"
            q.contains("theme") || q.contains("dark") || q.contains("light") || q.contains("pearl") || q.contains("amoled") -> "Theme"
            else -> defaultTab
        }

        "audio", "playback_audio" -> when {
            q.contains("headset") || q.contains("disconnect") || q.contains("fade") || q.contains("audio delay") || q.contains("audio sync") -> "Headset"
            q.contains("shortcut") || q.contains("queue") || q.contains("lyrics") || q.contains("sleep timer") || q.contains("shuffle") || q.contains("repeat") -> "Playback"
            q.contains("equalizer") || q.contains("eq") || q.contains("preset") || q.contains("band") || q.contains("acoustic") -> "Equalizer"
            q.contains("dsp") || q.contains("bass") || q.contains("virtualizer") || q.contains("loudness") || q.contains("reverb") || q.contains("balance") || q.contains("stereo") -> "DSP"
            q.contains("output") || q.contains("cast") || q.contains("speaker") || q.contains("bluetooth") || q.contains("handoff") -> "Output"
            q.contains("music gesture") || q.contains("gesture") || q.contains("swipe") || q.contains("sensitivity") || q.contains("advanced") -> "Advanced"
            q.contains("resume") || q.contains("gapless") || q.contains("speed") || q.contains("history") || q.contains("last played") || q.contains("playback") -> "Playback"
            else -> defaultTab
        }

        "video", "video_player" -> when {
            q.contains("playback screen") || q.contains("customiz") || q.contains("drag") || q.contains("position") || q.contains("add button") || q.contains("reset layout") || q.contains("display mode") || q.contains("stretch") || q.contains("crop") -> "Playback Screen"
            q.contains("shortcut") || q.contains("pip") || q.contains("floating") || q.contains("capture") || q.contains("ab repeat") || q.contains("aspect") || q.contains("fit") -> "Controls"
            q.contains("decoder") || q.contains("hdr") || q.contains("codec") || q.contains("inspector") || q.contains("probe") || q.contains("dolby") || q.contains("hlg") || q.contains("hevc") || q.contains("av1") || q.contains("vp9") || q.contains("avc") || q.contains("hardware") || q.contains("software") -> "Decoder & HDR"
            q.contains("gesture") || q.contains("swipe") || q.contains("sensitivity") || q.contains("brightness") || q.contains("volume") || q.contains("pinch") || q.contains("zoom") || q.contains("scrub") -> "Gestures"
            q.contains("hud") || q.contains("timeout") || q.contains("keep screen") || q.contains("awake") || q.contains("remaining") || q.contains("battery") || q.contains("clock") || q.contains("position while seeking") -> "Controls"
            q.contains("seek") || q.contains("interval") || q.contains("skip") || q.contains("orientation") || q.contains("rotation") || q.contains("lock") || q.contains("speed") || q.contains("playback") -> "Playback"
            else -> defaultTab
        }

        "navigation" -> when {
            q.contains("bar") || q.contains("pill") -> "Bottom Bar"
            q.contains("shortcut") || q.contains("drawer") || q.contains("playlist") || q.contains("album") || q.contains("artist") -> "Shortcuts"
            q.contains("rail") || q.contains("layout") || q.contains("tablet") || q.contains("foldable") -> "Layout"
            else -> "Destinations"
        }

        "home_screen" -> when {
            q.contains("card") || q.contains("rounded") || q.contains("square") || q.contains("artwork") || q.contains("size") -> "Cards & Artwork"
            q.contains("title") || q.contains("count") || q.contains("play all") || q.contains("display") -> "Display Options"
            else -> "Layout & Sections"
        }

        "library", "storage" -> when {
            q.contains("format") || q.contains("extension") || q.contains("mkv") || q.contains("mp4") || q.contains("mp3") || q.contains("flac") || q.contains("wav") || q.contains("aac") || q.contains("opus") || q.contains("avi") || q.contains("webm") || q.contains("ogg") || q.contains("m4a") || q.contains("mov") -> "Formats"
            q.contains("folder") || q.contains("exclude") || q.contains("pin") || q.contains("shortcut") || q.contains("saf") -> "Folders"
            q.contains("duplicate") || q.contains("dup") -> "Duplicate Groups"
            q.contains("cache") || q.contains("temp") || q.contains("clear") || q.contains("storage") -> "Storage"
            q.contains("scan") || q.contains("rescan") -> "Scanning"
            q.contains("library") || q.contains("hidden") || q.contains("recently") -> "Library"
            else -> defaultTab
        }

        "security", "privacy" -> when {
            q.contains("biometric") || q.contains("fingerprint") || q.contains("face") -> "Biometrics"
            q.contains("app lock") || q.contains("auto lock") || q.contains("timer") || q.contains("timeout") -> "App Lock"
            q.contains("security") || q.contains("aes") || q.contains("keystore") || q.contains("encrypt") -> "Security Settings"
            else -> "Private Vault"
        }

        "backup" -> when {
            q.contains("restore") || q.contains("import") -> "Restore"
            q.contains("history") || q.contains("summary") || q.contains("session") || q.contains("timestamp") -> "History"
            q.contains("database") || q.contains("db") || q.contains("sqlite") || q.contains("room") || q.contains("datastore") || q.contains("schema") -> "Database"
            else -> "Backup"
        }

        "about" -> when {
            q.contains("engine") || q.contains("codec") || q.contains("media3") || q.contains("exoplayer") -> "Engine & Codecs"
            else -> "App Info"
        }

        // Nested sub-tabs inside consolidated Video -> Decoder & HDR and Library -> Formats
        "codec_inspector", "codec_inspector_inner" -> when {
            q.contains("probe") || q.contains("file") -> "File Probe"
            q.contains("hdr") || q.contains("dolby") || q.contains("hlg") || q.contains("display") -> "HDR & Display"
            q.contains("video") || q.contains("hevc") || q.contains("av1") || q.contains("vp9") || q.contains("avc") -> "Video Decoders"
            q.contains("audio") || q.contains("flac") || q.contains("opus") || q.contains("alac") || q.contains("aac") -> "Audio Decoders"
            else -> "All"
        }

        "formats", "formats_inner" -> when {
            q.contains("audio") || q.contains("mp3") || q.contains("flac") || q.contains("wav") || q.contains("aac") || q.contains("opus") || q.contains("ogg") || q.contains("m4a") -> "Audio Formats"
            q.contains("video") || q.contains("mp4") || q.contains("mkv") || q.contains("webm") || q.contains("avi") || q.contains("mov") -> "Video Formats"
            q.contains("scan") -> "Scanning"
            else -> "All Formats"
        }

        else -> defaultTab
    }
}
