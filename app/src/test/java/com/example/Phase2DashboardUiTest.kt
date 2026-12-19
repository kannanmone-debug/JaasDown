package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.main.DownloadRuntimeInfo
import com.example.ui.main.DownloadUiState
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2DashboardUiTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun emptyDashboardRendersAndTriggersAddInLightTheme() {
    var addClicks = 0
    composeRule.setContent {
      MyApplicationTheme(darkTheme = false) {
        DashboardScreen(
          state = DownloadUiState(
            totalDownloadedBytes = 1024L * 1024L * 512L,
            totalSpeedBps = 0L
          ),
          onAddClick = { addClicks++ },
          onPauseResume = { _, _ -> },
          onCancel = {},
          onDismissDialog = {},
          onConfirmAdd = { _, _ -> }
        )
      }
    }

    composeRule.onNodeWithText("Idle").assertIsDisplayed()
    composeRule.onNodeWithText("512.0 MB").assertIsDisplayed()
    composeRule.onNodeWithTag("quick_add_button").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("fab_add_download").assertDoesNotExist()
    assertEquals(1, addClicks)

    composeRule.onNodeWithTag("dashboard_list").performScrollToNode(hasText("Active queue (0)"))
    composeRule.onNodeWithText("Active queue (0)").assertIsDisplayed()
    composeRule.onNodeWithTag("dashboard_list").performScrollToNode(hasText("No active downloads"))
    composeRule.onNodeWithText("No active downloads").assertIsDisplayed()
  }

  @Test
  fun activeDashboardDisplaysTasksStatsAndActionsInAmoledDarkTheme() {
    val activeTask = DownloadTaskEntity(
      id = 42L,
      url = "https://example.com/archive.zip",
      fileName = "archive.zip",
      downloadDirectory = "/downloads",
      fileSize = 100_000L,
      downloadedBytes = 40_000L,
      status = DownloadStatus.DOWNLOADING,
      connectionCount = 4
    )
    var pausedId: Long? = null

    composeRule.setContent {
      MyApplicationTheme(darkTheme = true) {
        DashboardScreen(
          state = DownloadUiState(
            allDownloads = listOf(activeTask),
            activeDownloads = listOf(activeTask),
            totalDownloadedBytes = 40_000L,
            totalSpeedBps = 2_097_152L,
            overallActiveProgress = 0.4f,
            runtimeInfo = mapOf(
              42L to DownloadRuntimeInfo(speedBps = 2_097_152L, activeConnections = 4, etaSeconds = 12L)
            )
          ),
          onAddClick = {},
          onPauseResume = { id, _ -> pausedId = id },
          onCancel = {},
          onDismissDialog = {},
          onConfirmAdd = { _, _ -> }
        )
      }
    }

    composeRule.onAllNodesWithText("Downloading")[0].assertIsDisplayed()
    composeRule.onNodeWithTag("dashboard_list").performScrollToNode(hasText("archive.zip"))
    composeRule.onNodeWithText("Active queue (1)").assertIsDisplayed()
    composeRule.onNodeWithText("archive.zip").assertIsDisplayed()
    composeRule.onNodeWithText("Pause all").assertIsDisplayed().performClick()
    assertTrue(pausedId == 42L)
  }
}
