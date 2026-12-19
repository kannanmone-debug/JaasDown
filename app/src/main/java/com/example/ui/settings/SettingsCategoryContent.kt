package com.example.ui.settings

import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.entity.DownloadSettingsEntity
import com.example.data.repository.DownloadRepository
import com.example.data.settings.NavigationStudioConfig
import com.example.ui.components.ExpressiveChip
import com.example.ui.components.ExpressiveThickSlider
import com.example.ui.theme.JaasTheme
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.SettingsCategoryBody(
  categoryId: SettingsCategoryId,
  isDarkMode: Boolean,
  onToggleTheme: () -> Unit,
  languageCode: String,
  onSelectLanguage: (String) -> Unit,
  settings: DownloadSettingsEntity,
  storageUri: String,
  storageDisplayName: String,
  onChangeStorageLocation: () -> Unit,
  onRestoreDefaultStorage: () -> Unit,
  defaultDirectoryDisplay: String,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit,
  onResetSettings: () -> Unit,
  onExportSettings: ((String) -> Unit) -> Unit,
  onOpenImportDialog: () -> Unit,
  onOpenResetDialog: () -> Unit,
  onOpenScheduler: () -> Unit,
  onOpenAnalytics: () -> Unit,
  onOpenAppearanceStudio: () -> Unit,
  onOpenNavigationStudio: () -> Unit,
  onDismissPopup: () -> Unit
) {
  when (categoryId) {
    SettingsCategoryId.GENERAL -> GeneralSettingsContent(settings, onUpdateSettings)
    SettingsCategoryId.APPEARANCE -> AppearanceSettingsContent(
      isDarkMode = isDarkMode,
      onToggleTheme = onToggleTheme,
      languageCode = languageCode,
      onSelectLanguage = onSelectLanguage,
      settings = settings,
      onUpdateSettings = onUpdateSettings,
      onOpenAppearanceStudio = {
        onDismissPopup()
        onOpenAppearanceStudio()
      }
    )
    SettingsCategoryId.APPEARANCE_STUDIO -> SettingsActionRow(
      icon = Icons.Default.Palette,
      title = "Appearance Customization Studio",
      subtitle = "Background image, dynamic colors & Liquid Glass",
      onClick = {
        onDismissPopup()
        onOpenAppearanceStudio()
      },
      showTrailingArrow = true,
      testTag = "action_open_appearance_studio"
    )
    SettingsCategoryId.NAVIGATION -> NavigationSettingsContent(
      settings = settings,
      onUpdateSettings = onUpdateSettings,
      onOpenNavigationStudio = {
        onDismissPopup()
        onOpenNavigationStudio()
      }
    )
    SettingsCategoryId.DOWNLOADS -> DownloadsSettingsContent(settings, onUpdateSettings)
    SettingsCategoryId.NETWORK -> NetworkSettingsContent(settings, onUpdateSettings)
    SettingsCategoryId.STORAGE -> StorageSettingsContent(
      settings = settings,
      storageUri = storageUri,
      storageDisplayName = storageDisplayName,
      defaultDirectoryDisplay = defaultDirectoryDisplay,
      onChangeStorageLocation = onChangeStorageLocation,
      onRestoreDefaultStorage = onRestoreDefaultStorage,
      onUpdateSettings = onUpdateSettings
    )
    SettingsCategoryId.BROWSER -> BrowserSecuritySettingsContent()
    SettingsCategoryId.TORRENT -> TorrentSettingsContent(settings, onUpdateSettings)
    SettingsCategoryId.SCHEDULER -> SchedulerSettingsContent(
      settings = settings,
      onUpdateSettings = onUpdateSettings,
      onOpenScheduler = {
        onDismissPopup()
        onOpenScheduler()
      },
      onOpenAnalytics = {
        onDismissPopup()
        onOpenAnalytics()
      }
    )
    SettingsCategoryId.NOTIFICATIONS -> NotificationsSettingsContent(settings, onUpdateSettings)
    SettingsCategoryId.BACKUP -> BackupSettingsContent(
      onExportClick = {
        onDismissPopup()
        onExportSettings { }
      },
      onImportClick = {
        onDismissPopup()
        onOpenImportDialog()
      },
      onResetClick = {
        onDismissPopup()
        onOpenResetDialog()
      }
    )
    SettingsCategoryId.ABOUT -> AboutSettingsContent()
  }
}

@Composable
private fun PopupDivider() {
  HorizontalDivider(
    thickness = 0.75.dp,
    color = JaasTheme.colors.track.copy(alpha = 0.55f),
    modifier = Modifier.padding(horizontal = 14.dp)
  )
}

@Composable
private fun NavigationSettingsContent(
  settings: DownloadSettingsEntity,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit,
  onOpenNavigationStudio: () -> Unit
) {
  val navConfig = remember(settings.glassComponentOverridesJson) {
    NavigationStudioConfig.fromOverridesJson(settings.glassComponentOverridesJson)
  }
  val visibleCount = navConfig.visibleRoutes().size
  val hiddenCount = navConfig.hiddenRoutes.size

  SettingsActionRow(
    icon = Icons.Default.Tune,
    title = "Customize Navigation Bar",
    subtitle = "$visibleCount visible · $hiddenCount hidden · ${(navConfig.widthFraction * 100).roundToInt()}% × ${navConfig.heightDp.roundToInt()}dp",
    onClick = onOpenNavigationStudio,
    showTrailingArrow = true,
    testTag = "action_open_navigation_studio"
  )
  PopupDivider()
  SettingsActionRow(
    icon = Icons.Default.Restore,
    title = "Restore Default Layout",
    subtitle = "Home, Downloads, Browser, Files, Settings",
    onClick = {
      val defaults = NavigationStudioConfig()
      onUpdateSettings(
        settings.copy(
          glassComponentOverridesJson = defaults.mergeIntoOverridesJson(settings.glassComponentOverridesJson)
        )
      )
    },
    testTag = "action_reset_navigation_layout"
  )
}

@Composable
private fun GeneralSettingsContent(
  settings: DownloadSettingsEntity,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit
) {
  SettingsSwitchRow(
    icon = Icons.Default.PlayCircle,
    title = "Auto-Queue New Downloads",
    checked = settings.autoQueueDownloads,
    onCheckedChange = { onUpdateSettings(settings.copy(autoQueueDownloads = it)) },
    testTag = "switch_auto_queue"
  )
  PopupDivider()
  SettingsSwitchRow(
    icon = Icons.Default.Warning,
    title = "Duplicate URL Warning",
    checked = settings.duplicateUrlWarning,
    onCheckedChange = { onUpdateSettings(settings.copy(duplicateUrlWarning = it)) },
    testTag = "switch_duplicate_warning"
  )
  PopupDivider()
  SettingsSwitchRow(
    icon = Icons.Default.DeleteForever,
    title = "Confirm Before Deleting / Cancelling",
    checked = settings.confirmBeforeDelete,
    onCheckedChange = { onUpdateSettings(settings.copy(confirmBeforeDelete = it)) },
    testTag = "switch_confirm_delete"
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceSettingsContent(
  isDarkMode: Boolean,
  onToggleTheme: () -> Unit,
  languageCode: String,
  onSelectLanguage: (String) -> Unit,
  settings: DownloadSettingsEntity,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit,
  onOpenAppearanceStudio: () -> Unit
) {
  SettingsSwitchRow(
    icon = Icons.Default.DarkMode,
    title = stringResource(R.string.amoled_dark_mode),
    checked = isDarkMode,
    onCheckedChange = { onToggleTheme() },
    testTag = "switch_dark_mode"
  )
  FlowRow(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    val activeUpper = settings.themeMode.uppercase()
    val isAmoledSelected = activeUpper == "AMOLED_DARK" ||
      (activeUpper in setOf("SINGLE", "DUAL", "TRANSPARENT_GLASS") && isDarkMode)
    ExpressiveChip(
      selected = isAmoledSelected,
      onClick = { onUpdateSettings(settings.copy(themeMode = "AMOLED_DARK", isDarkMode = true)) },
      label = "AMOLED Glass",
      modifier = Modifier.testTag("theme_mode_amoled_dark")
    )
    ExpressiveChip(
      selected = activeUpper == "PEARL_LIGHT" ||
        (activeUpper in setOf("SINGLE", "DUAL", "TRANSPARENT_GLASS") && !isDarkMode),
      onClick = { onUpdateSettings(settings.copy(themeMode = "PEARL_LIGHT", isDarkMode = false)) },
      label = "Pearl Light",
      modifier = Modifier.testTag("theme_mode_pearl_light")
    )
    ExpressiveChip(
      selected = activeUpper == "SYSTEM_DEFAULT",
      onClick = { onUpdateSettings(settings.copy(themeMode = "SYSTEM_DEFAULT")) },
      label = "System",
      modifier = Modifier.testTag("theme_mode_system")
    )
  }
  PopupDivider()
  SettingsActionRow(
    icon = Icons.Default.Palette,
    title = "Appearance Customization Studio",
    subtitle = "Background image, dynamic colors & Liquid Glass",
    onClick = onOpenAppearanceStudio,
    showTrailingArrow = true,
    testTag = "action_open_appearance_studio"
  )
  PopupDivider()
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      SettingsTonalIconSquare(icon = Icons.Default.Translate)
      Text(
        text = stringResource(R.string.section_language),
        style = JaasTheme.typography.cardTitle
      )
    }
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      ExpressiveChip(
        selected = languageCode == "en",
        onClick = { onSelectLanguage("en") },
        label = stringResource(R.string.language_english),
        modifier = Modifier.testTag("lang_chip_en")
      )
      ExpressiveChip(
        selected = languageCode == "ml",
        onClick = { onSelectLanguage("ml") },
        label = stringResource(R.string.language_malayalam),
        modifier = Modifier.testTag("lang_chip_ml")
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadsSettingsContent(
  settings: DownloadSettingsEntity,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(text = "Max Simultaneous Downloads", style = JaasTheme.typography.cardTitle)
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer
      ) {
        Text(
          text = "${settings.maxSimultaneousDownloads}",
          style = JaasTheme.typography.button,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
      }
    }
    ExpressiveThickSlider(
      value = settings.maxSimultaneousDownloads.toFloat(),
      onValueChange = { onUpdateSettings(settings.copy(maxSimultaneousDownloads = it.toInt())) },
      valueRange = 1f..10f,
      steps = 8,
      modifier = Modifier.testTag("slider_max_simultaneous")
    )

    HorizontalDivider(color = JaasTheme.colors.track.copy(alpha = 0.55f))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(text = "Connections per Download", style = JaasTheme.typography.cardTitle)
      Text(
        text = "${settings.defaultConnectionCount}x",
        style = JaasTheme.typography.button,
        color = MaterialTheme.colorScheme.primary
      )
    }
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      DownloadRepository.ALLOWED_CONNECTION_COUNTS.forEach { count ->
        ExpressiveChip(
          selected = settings.defaultConnectionCount == count,
          onClick = { onUpdateSettings(settings.copy(defaultConnectionCount = count)) },
          label = "${count}x"
        )
      }
    }

    HorizontalDivider(color = JaasTheme.colors.track.copy(alpha = 0.55f))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(text = "Auto-Retry Interval", style = JaasTheme.typography.cardTitle)
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer
      ) {
        Text(
          text = "${settings.retryInterval}s",
          style = JaasTheme.typography.button,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
      }
    }
    ExpressiveThickSlider(
      value = settings.retryInterval.coerceIn(2, 120).toFloat(),
      onValueChange = { onUpdateSettings(settings.copy(retryInterval = it.toInt())) },
      valueRange = 2f..120f
    )
  }
  PopupDivider()
  SettingsSwitchRow(
    icon = Icons.Default.Refresh,
    title = "Automatic Retry on Failure",
    checked = settings.autoRetry,
    onCheckedChange = { onUpdateSettings(settings.copy(autoRetry = it)) }
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NetworkSettingsContent(
  settings: DownloadSettingsEntity,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit
) {
  SettingsSwitchRow(
    icon = Icons.Default.Wifi,
    title = "Wi-Fi Only Mode",
    checked = settings.wifiOnly,
    onCheckedChange = { onUpdateSettings(settings.copy(wifiOnly = it)) },
    testTag = "switch_wifi_only"
  )
  PopupDivider()
  SettingsSwitchRow(
    icon = Icons.Default.SignalCellularAlt,
    title = "Allow Mobile Data",
    checked = settings.mobileDataAllowed,
    onCheckedChange = { onUpdateSettings(settings.copy(mobileDataAllowed = it)) },
    testTag = "switch_mobile_data"
  )
  PopupDivider()
  SettingsSwitchRow(
    icon = Icons.Default.DataSaverOn,
    title = "Pause on Metered Network",
    checked = settings.pauseOnMeteredNetwork,
    onCheckedChange = { onUpdateSettings(settings.copy(pauseOnMeteredNetwork = it)) },
    testTag = "switch_pause_metered"
  )
  PopupDivider()
  SettingsSwitchRow(
    icon = Icons.Default.CloudSync,
    title = "Auto-Resume on Network Recovery",
    checked = settings.autoResumeOnNetworkRecovery,
    onCheckedChange = { onUpdateSettings(settings.copy(autoResumeOnNetworkRecovery = it)) }
  )
  PopupDivider()

  val globalUnlimited = settings.speedLimit <= 0L
  val globalKb = (settings.speedLimit / 1024L).coerceIn(64L, 10240L)
  SettingsSwitchRow(
    icon = Icons.Default.Speed,
    title = "Unlimited Global Speed",
    checked = globalUnlimited,
    onCheckedChange = { unlimited ->
      onUpdateSettings(settings.copy(speedLimit = if (unlimited) 0L else 1024L * 1024L))
    },
    testTag = "switch_unlimited_speed"
  )
  if (!globalUnlimited) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        listOf(
          "256 KB/s" to 256L * 1024L,
          "512 KB/s" to 512L * 1024L,
          "1 MB/s" to 1024L * 1024L,
          "2 MB/s" to 2L * 1024L * 1024L,
          "5 MB/s" to 5L * 1024L * 1024L
        ).forEach { (label, bps) ->
          ExpressiveChip(
            selected = settings.speedLimit == bps,
            onClick = { onUpdateSettings(settings.copy(speedLimit = bps)) },
            label = label
          )
        }
      }
      ExpressiveThickSlider(
        value = globalKb.toFloat(),
        onValueChange = { onUpdateSettings(settings.copy(speedLimit = it.toLong() * 1024L)) },
        valueRange = 64f..10240f
      )
    }
  }
  PopupDivider()
  SettingsSwitchRow(
    icon = Icons.Default.Tune,
    title = "Per-Download Speed Cap",
    checked = settings.perDownloadSpeedLimit > 0L,
    onCheckedChange = { enabled ->
      onUpdateSettings(settings.copy(perDownloadSpeedLimit = if (enabled) 512L * 1024L else 0L))
    }
  )
  PopupDivider()
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Text("Speed Display Unit", style = JaasTheme.typography.cardTitle)
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      listOf("AUTO" to "Auto", "KB_S" to "KB/s", "MB_S" to "MB/s").forEach { (key, label) ->
        ExpressiveChip(
          selected = settings.speedDisplayUnit == key,
          onClick = { onUpdateSettings(settings.copy(speedDisplayUnit = key)) },
          label = label
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageSettingsContent(
  settings: DownloadSettingsEntity,
  storageUri: String,
  storageDisplayName: String,
  defaultDirectoryDisplay: String,
  onChangeStorageLocation: () -> Unit,
  onRestoreDefaultStorage: () -> Unit,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit
) {
  val context = LocalContext.current
  val availableSpaceText = remember(storageUri, defaultDirectoryDisplay) {
    try {
      val dir = File(defaultDirectoryDisplay.ifBlank { context.filesDir.absolutePath })
      val stat = StatFs(dir.absolutePath)
      val availableBytes = stat.availableBlocksLong * stat.blockSizeLong
      Formatter.formatFileSize(context, availableBytes)
    } catch (_: Throwable) {
      "Unknown"
    }
  }
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    Text(text = "Download Storage Location", style = JaasTheme.typography.cardTitle)
    Text(
      text = storageDisplayName.ifBlank { "Internal App Downloads (Default)" },
      style = JaasTheme.typography.button,
      color = MaterialTheme.colorScheme.primary
    )
    if (storageUri.isNotBlank()) {
      Text(
        text = "URI: $storageUri",
        style = JaasTheme.typography.secondary,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    Text(
      text = "Available Space: $availableSpaceText",
      style = JaasTheme.typography.secondary,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.fillMaxWidth()
    ) {
      Button(
        onClick = onChangeStorageLocation,
        shape = RoundedCornerShape(JaasTheme.radius.button),
        modifier = Modifier
          .weight(1f)
          .testTag("button_change_storage")
      ) {
        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Change Location")
      }
      if (storageUri.isNotBlank()) {
        OutlinedButton(
          onClick = onRestoreDefaultStorage,
          shape = RoundedCornerShape(JaasTheme.radius.button),
          modifier = Modifier.testTag("button_restore_default_storage")
        ) {
          Text("Restore Default")
        }
      }
    }
    HorizontalDivider(color = JaasTheme.colors.track.copy(alpha = 0.55f))
    Text(text = "File Name Conflict Policy", style = JaasTheme.typography.cardTitle)
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      listOf("RENAME" to "Auto-Rename", "OVERWRITE" to "Overwrite", "SKIP" to "Skip").forEach { (policy, label) ->
        ExpressiveChip(
          selected = settings.fileNameConflictPolicy == policy,
          onClick = { onUpdateSettings(settings.copy(fileNameConflictPolicy = policy)) },
          label = label
        )
      }
    }
  }
  PopupDivider()
  SettingsSwitchRow(
    icon = Icons.Default.Category,
    title = "Auto-Categorize Downloaded Files",
    checked = settings.autoCategorizeFiles,
    onCheckedChange = { onUpdateSettings(settings.copy(autoCategorizeFiles = it)) }
  )
}

@Composable
private fun BrowserSecuritySettingsContent() {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    Text(
      text = "Strict SSL validation, unsafe URL blocking, and cookie/cache cleanup.",
      style = JaasTheme.typography.secondary,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TorrentSettingsContent(
  settings: DownloadSettingsEntity,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit
) {
  SettingsSwitchRow(
    icon = Icons.Default.Share,
    title = "BitTorrent Auto-Seed",
    checked = settings.torrentAutoSeed,
    onCheckedChange = { onUpdateSettings(settings.copy(torrentAutoSeed = it)) }
  )
  PopupDivider()
  SettingsSwitchRow(
    icon = Icons.Default.Public,
    title = "DHT Node Discovery",
    checked = settings.torrentDhtEnabled,
    onCheckedChange = { onUpdateSettings(settings.copy(torrentDhtEnabled = it)) }
  )
  PopupDivider()
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    Text(text = "Global Torrent Download Speed Limit", style = JaasTheme.typography.cardTitle)
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      listOf(
        "Unlimited" to 0,
        "512 KB/s" to 512 * 1024,
        "1 MB/s" to 1024 * 1024,
        "2 MB/s" to 2 * 1024 * 1024,
        "5 MB/s" to 5 * 1024 * 1024
      ).forEach { (label, bps) ->
        ExpressiveChip(
          selected = settings.torrentDownloadLimitBps == bps,
          onClick = { onUpdateSettings(settings.copy(torrentDownloadLimitBps = bps)) },
          label = label
        )
      }
    }

    HorizontalDivider(color = JaasTheme.colors.track.copy(alpha = 0.55f))

    Text(text = "Global Torrent Upload Speed Limit", style = JaasTheme.typography.cardTitle)
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      listOf(
        "Unlimited" to 0,
        "128 KB/s" to 128 * 1024,
        "256 KB/s" to 256 * 1024,
        "512 KB/s" to 512 * 1024,
        "1 MB/s" to 1024 * 1024
      ).forEach { (label, bps) ->
        ExpressiveChip(
          selected = settings.torrentUploadLimitBps == bps,
          onClick = { onUpdateSettings(settings.copy(torrentUploadLimitBps = bps)) },
          label = label
        )
      }
    }

    HorizontalDivider(color = JaasTheme.colors.track.copy(alpha = 0.55f))

    Text(text = "Default Auto-Seed Stop Ratio", style = JaasTheme.typography.cardTitle)
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      listOf(
        "Continuous (0)" to 0f,
        "1.0x Ratio" to 1.0f,
        "1.5x Ratio" to 1.5f,
        "2.0x Ratio" to 2.0f
      ).forEach { (label, ratio) ->
        ExpressiveChip(
          selected = settings.torrentDefaultStopRatio == ratio,
          onClick = { onUpdateSettings(settings.copy(torrentDefaultStopRatio = ratio)) },
          label = label
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SchedulerSettingsContent(
  settings: DownloadSettingsEntity,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit,
  onOpenScheduler: () -> Unit,
  onOpenAnalytics: () -> Unit
) {
  SettingsSwitchRow(
    icon = Icons.Default.Schedule,
    title = "Delayed Start Scheduler",
    checked = settings.schedulerEnabled,
    onCheckedChange = { enabled ->
      val delayMins = if (enabled && settings.scheduledStartDelayMinutes <= 0) 15 else settings.scheduledStartDelayMinutes
      onUpdateSettings(settings.copy(schedulerEnabled = enabled, scheduledStartDelayMinutes = delayMins))
    },
    testTag = "switch_scheduler_enabled"
  )
  if (settings.schedulerEnabled) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 18.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Text(text = "Start Delay: ${settings.scheduledStartDelayMinutes} min", style = JaasTheme.typography.button)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        listOf(5, 15, 30, 60, 120).forEach { mins ->
          ExpressiveChip(
            selected = settings.scheduledStartDelayMinutes == mins,
            onClick = { onUpdateSettings(settings.copy(scheduledStartDelayMinutes = mins)) },
            label = "${mins}m"
          )
        }
      }
    }
  }
  PopupDivider()
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Text("Default Queue Priority", style = JaasTheme.typography.cardTitle)
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      listOf(-1 to "Low", 0 to "Normal", 1 to "High").forEach { (prio, label) ->
        ExpressiveChip(
          selected = settings.defaultPriority == prio,
          onClick = { onUpdateSettings(settings.copy(defaultPriority = prio)) },
          label = label
        )
      }
    }
  }
  PopupDivider()
  SettingsActionRow(
    icon = Icons.Default.DateRange,
    title = "Scheduled Downloads",
    onClick = onOpenScheduler,
    showTrailingArrow = true
  )
  PopupDivider()
  SettingsActionRow(
    icon = Icons.Default.BarChart,
    title = "Download Analytics & Statistics",
    onClick = onOpenAnalytics,
    showTrailingArrow = true,
    testTag = "action_open_analytics"
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotificationsSettingsContent(
  settings: DownloadSettingsEntity,
  onUpdateSettings: (DownloadSettingsEntity) -> Unit
) {
  SettingsSwitchRow(
    icon = Icons.Default.Notifications,
    title = "Download Notifications",
    checked = settings.notificationsEnabled,
    onCheckedChange = { onUpdateSettings(settings.copy(notificationsEnabled = it)) },
    testTag = "switch_notifications_enabled"
  )
  PopupDivider()
  SettingsSwitchRow(
    icon = Icons.AutoMirrored.Filled.VolumeUp,
    title = "Completion Sound",
    checked = settings.completionSoundEnabled,
    onCheckedChange = { onUpdateSettings(settings.copy(completionSoundEnabled = it)) }
  )
  PopupDivider()
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Text("On Download Complete", style = JaasTheme.typography.cardTitle)
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      listOf("NOTIFY" to "Notify User", "NONE" to "Silent Finish").forEach { (action, label) ->
        ExpressiveChip(
          selected = settings.completionAction == action,
          onClick = { onUpdateSettings(settings.copy(completionAction = action)) },
          label = label
        )
      }
    }
  }
}

@Composable
private fun BackupSettingsContent(
  onExportClick: () -> Unit,
  onImportClick: () -> Unit,
  onResetClick: () -> Unit
) {
  SettingsActionRow(
    icon = Icons.Default.UploadFile,
    title = stringResource(R.string.export_settings),
    onClick = onExportClick,
    testTag = "action_export_settings"
  )
  PopupDivider()
  SettingsActionRow(
    icon = Icons.Default.DownloadForOffline,
    title = stringResource(R.string.import_settings),
    onClick = onImportClick,
    testTag = "action_import_settings"
  )
  PopupDivider()
  SettingsActionRow(
    icon = Icons.Default.Restore,
    title = stringResource(R.string.reset_settings),
    isDestructive = true,
    onClick = onResetClick,
    testTag = "action_reset_settings"
  )
}

@Composable
private fun AboutSettingsContent() {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    Text(text = "JAAS Download Pro", style = JaasTheme.typography.cardTitle)
    Text(
      text = "Version 1.0",
      style = JaasTheme.typography.secondary,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
  }
}
