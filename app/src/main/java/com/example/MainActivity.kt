package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.main.DownloadViewModel
import com.example.ui.navigation.MainAppNavGraph
import com.example.ui.settings.LocaleHelper
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  private val viewModel: DownloadViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    handleIntent(intent)
    enableEdgeToEdge()
    setContent {
      val state by viewModel.uiState.collectAsStateWithLifecycle()
      val baseContext = LocalContext.current
      val localizedContext = remember(baseContext, state.languageCode) {
        LocaleHelper.createLocalizedContext(baseContext, state.languageCode)
      }

      val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
      ) { uri ->
        if (uri != null) {
          try {
            contentResolver.takePersistableUriPermission(
              uri,
              Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
          } catch (_: Throwable) {}
          val displayName = com.example.files.SafStorageHelper.getStorageDisplayName(baseContext, uri.toString())
          viewModel.setStorageLocation(uri, displayName)
        }
      }

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val notificationPermissionLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.RequestPermission(),
          onResult = { _ -> }
        )
        LaunchedEffect(Unit) {
          val granted = ContextCompat.checkSelfPermission(
            baseContext,
            Manifest.permission.POST_NOTIFICATIONS
          ) == PackageManager.PERMISSION_GRANTED
          if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
          }
        }
      }

      CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedContext.resources.configuration,
        LocalActivityResultRegistryOwner provides this
      ) {
        val effectiveDark = com.example.ui.theme.ThemePriorityResolver.resolveEffectiveDarkTheme(
          themeMode = state.settings.themeMode,
          isDarkModeSetting = state.isDarkMode
        )
        val appearanceConfig = remember(state.settings.glassComponentOverridesJson) {
          com.example.data.settings.AppearanceStudioConfig.fromOverridesJson(state.settings.glassComponentOverridesJson)
        }
        MyApplicationTheme(
          darkTheme = effectiveDark,
          themeMode = state.settings.themeMode,
          primaryColorHex = state.settings.primaryColorHex,
          secondaryColorHex = state.settings.secondaryColorHex,
          glassTransparency = state.settings.glassTransparency,
          backgroundBlur = state.settings.backgroundBlur,
          glassBorderIntensity = state.settings.glassBorderIntensity,
          backgroundTintIntensity = state.settings.backgroundTintIntensity,
          accentSaturation = state.settings.accentSaturation,
          accentVibrance = state.settings.accentVibrance,
          adaptiveGlassAccent = state.settings.adaptiveGlassAccent,
          glassReducedEffects = state.settings.glassReducedEffects,
          glassGlowEnabled = state.settings.glassGlowEnabled,
          glassGlowStrength = state.settings.glassGlowStrength,
          glassReflectionEnabled = state.settings.glassReflectionEnabled,
          glassReflectionIntensity = state.settings.glassReflectionIntensity,
          appearanceConfig = appearanceConfig
        ) {
          MainAppNavGraph(
            viewModel = viewModel,
            onToggleTheme = {
              val targetDark = !effectiveDark
              viewModel.updateSettings(
                state.settings.copy(
                  themeMode = if (targetDark) "AMOLED_DARK" else "PEARL_LIGHT",
                  isDarkMode = targetDark
                )
              )
            },
            onChangeStorageLocation = { folderPickerLauncher.launch(null) },
            onRestoreDefaultStorage = { viewModel.restoreDefaultStorageLocation() }
          )
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIntent(intent)
  }

  private fun handleIntent(intent: Intent?) {
    if (intent == null) return
    val action = intent.action
    val data = intent.data
    if (action == Intent.ACTION_VIEW && data != null) {
      val uriString = data.toString()
      if (uriString.startsWith("magnet:") || com.example.torrent.TorrentSecurityUtils.isMagnetUri(uriString)) {
        viewModel.previewMagnet(uriString)
      } else {
        viewModel.importTorrentFileUri(data)
      }
      intent.action = null
    }
  }
}
