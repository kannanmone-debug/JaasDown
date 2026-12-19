package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.repository.BrowserHistoryRepository
import com.example.data.repository.DownloadRepository
import com.example.engine.HttpDownloadEngine
import com.example.service.DownloadCoordinator
import com.example.service.DownloadNotificationHelper
import com.example.service.NetworkConnectivityMonitor
import com.example.service.NetworkState
import com.example.ui.browser.BrowserScreen
import com.example.ui.browser.BrowserViewModel
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase4BrowserUiTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var context: JaasApplication
  private lateinit var db: AppDatabase
  private lateinit var downloadRepository: DownloadRepository
  private lateinit var historyRepository: BrowserHistoryRepository
  private lateinit var notificationHelper: DownloadNotificationHelper
  private lateinit var networkMonitor: NetworkConnectivityMonitor
  private lateinit var coordinator: DownloadCoordinator
  private lateinit var downloadDir: File

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    downloadRepository = DownloadRepository(db.downloadDao())
    historyRepository = BrowserHistoryRepository(db.browserHistoryDao())
    notificationHelper = DownloadNotificationHelper(context)
    notificationHelper.createNotificationChannels()
    networkMonitor = NetworkConnectivityMonitor(context)
    networkMonitor.setTestNetworkState(
      NetworkState(hasNetwork = true, isInternetAvailable = true, isWifiConnected = true)
    )
    downloadDir = File(context.cacheDir, "phase4_browser_ui_${System.nanoTime()}").apply { mkdirs() }
    coordinator = DownloadCoordinator(
      repository = downloadRepository,
      downloadEngine = HttpDownloadEngine(minSegmentBytes = 256L, maxSegmentRetries = 2),
      notificationHelper = notificationHelper,
      networkMonitor = networkMonitor,
      destinationDirProvider = { downloadDir },
      serviceStarter = { true },
      recoveryScheduler = {}
    )
  }

  @After
  fun tearDown() {
    coordinator.shutdown()
    networkMonitor.unregister()
    db.close()
    downloadDir.deleteRecursively()
  }

  private fun createViewModel(): BrowserViewModel {
    return BrowserViewModel(
      application = context,
      browserHistoryRepository = historyRepository,
      downloadRepository = downloadRepository,
      coordinator = coordinator,
      destinationDirProvider = { downloadDir }
    )
  }

  @Test
  fun lightThemeBrowserUrlControlsToolbarAndNewTabPageRenderWithoutClipping() {
    val vm = createViewModel()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("url", "https://example.org/files/archive.zip"))

    composeRule.setContent {
      MyApplicationTheme(darkTheme = false) {
        BrowserScreen(
          viewModel = vm,
          onNavigateToDownloads = {}
        )
      }
    }
    composeRule.waitForIdle()

    // Core URL bar & navigation controls visible
    composeRule.onNodeWithTag("browser_tabs_button").assertIsDisplayed()
    composeRule.onNodeWithTag("browser_address_input").assertIsDisplayed()
    composeRule.onNodeWithTag("browser_clear_address_button").assertIsDisplayed()
    composeRule.onNodeWithTag("browser_paste_address_button").assertIsDisplayed()
    composeRule.onNodeWithTag("browser_go_button").assertIsDisplayed()

    // All bottom toolbar actions visible without clipping
    composeRule.onNodeWithTag("browser_back_button").assertIsDisplayed()
    composeRule.onNodeWithTag("browser_forward_button").assertIsDisplayed()
    composeRule.onNodeWithTag("browser_refresh_stop_button").assertIsDisplayed()
    composeRule.onNodeWithTag("browser_home_button").assertIsDisplayed()
    composeRule.onNodeWithTag("browser_clipboard_button").assertIsDisplayed()
    composeRule.onNodeWithTag("browser_history_button").assertIsDisplayed()

    // Clear & Paste address bar interactions
    composeRule.onNodeWithTag("browser_clear_address_button").performClick()
    composeRule.waitForIdle()
    assertEquals("", vm.uiState.value.addressInput)

    composeRule.onNodeWithTag("browser_paste_address_button").performClick()
    composeRule.waitForIdle()
    assertEquals("https://example.org/files/archive.zip", vm.uiState.value.addressInput)
    composeRule.onNodeWithTag("browser_address_input")
      .assertTextContains("https://example.org/files/archive.zip")

    // New Tab Quick Access & Recent empty state scroll cleanly
    composeRule.onNodeWithTag("browser_new_tab_list")
      .performScrollToNode(hasText("Google"))
    composeRule.onNodeWithText("Google").assertIsDisplayed()
    composeRule.onNodeWithTag("browser_new_tab_list")
      .performScrollToNode(hasText("Recent"))
    composeRule.onNodeWithText("Recent").assertIsDisplayed()
  }

  @Test
  fun amoledDarkThemeTabSwitcherPrivateTabHistoryAndLoadingStatesWork() = runBlocking {
    historyRepository.recordVisit("https://kotlinlang.org", "Kotlin Docs")
    val vm = createViewModel()

    composeRule.setContent {
      MyApplicationTheme(darkTheme = true) {
        BrowserScreen(
          viewModel = vm,
          onNavigateToDownloads = {}
        )
      }
    }
    composeRule.waitForIdle()

    // Open Tab Switcher & create Private Tab
    composeRule.onNodeWithTag("browser_tabs_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("new_normal_tab_button").assertIsDisplayed()
    composeRule.onNodeWithTag("new_private_tab_button").assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    assertEquals(2, vm.uiState.value.tabs.size)
    assertTrue(vm.uiState.value.activeTab.isPrivate)
    composeRule.onNodeWithText("Private Tab: History won't be saved; cookies & cache clear on close.")
      .assertIsDisplayed()

    // Trigger loading + SSL warning state updates cleanly
    val privateTabId = vm.uiState.value.activeTabId
    vm.onPageStarted(privateTabId, "https://example.org/download")
    vm.onProgressChanged(privateTabId, 45, canGoBack = true, canGoForward = false)
    composeRule.waitForIdle()
    composeRule.onNodeWithText("45%").assertIsDisplayed()

    vm.onSslErrorBlocked(privateTabId, "https://bad.example.org")
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Certificate blocked").assertIsDisplayed()

    // Open History Dialog & filter history
    composeRule.onNodeWithTag("browser_history_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("history_search_input").assertIsDisplayed()
    composeRule.onNodeWithText("Kotlin Docs").assertIsDisplayed()
    composeRule.onNodeWithTag("history_search_input").performTextInput("missing_query")
    composeRule.waitForIdle()
    composeRule.onNodeWithText("No matching pages found.").assertIsDisplayed()
    composeRule.onNodeWithText("Close").performClick()
    composeRule.waitForIdle()
  }
}
