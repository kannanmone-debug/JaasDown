package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.data.entity.DownloadTaskEntity
import com.example.data.model.DownloadStatus
import com.example.ui.downloads.DownloadsScreen
import com.example.ui.main.DownloadRuntimeInfo
import com.example.ui.main.DownloadUiState
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3DownloadsUiTest {

  private fun sampleTasks(): List<DownloadTaskEntity> = listOf(
    DownloadTaskEntity(
      id = 1L,
      url = "https://example.com/alpha.iso",
      fileName = "alpha.iso",
      fileSize = 2_000_000L,
      downloadedBytes = 1_000_000L,
      status = DownloadStatus.DOWNLOADING,
      connectionCount = 4
    ),
    DownloadTaskEntity(
      id = 2L,
      url = "https://example.com/bravo.zip",
      fileName = "bravo.zip",
      fileSize = 500_000L,
      downloadedBytes = 0L,
      status = DownloadStatus.QUEUED,
      connectionCount = 2
    ),
    DownloadTaskEntity(
      id = 3L,
      url = "https://example.com/charlie.mp4",
      fileName = "charlie.mp4",
      fileSize = 1_000_000L,
      downloadedBytes = 250_000L,
      status = DownloadStatus.PAUSED,
      connectionCount = 4
    ),
    DownloadTaskEntity(
      id = 4L,
      url = "https://example.com/delta.pdf",
      fileName = "delta.pdf",
      fileSize = 120_000L,
      downloadedBytes = 120_000L,
      status = DownloadStatus.COMPLETED,
      connectionCount = 1
    ),
    DownloadTaskEntity(
      id = 5L,
      url = "https://example.com/echo.apk",
      fileName = "echo.apk",
      fileSize = 800_000L,
      downloadedBytes = 80_000L,
      status = DownloadStatus.FAILED,
      connectionCount = 2
    )
  )

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun statusFiltersSearchAndEmptyStateWorkInLightTheme() {
    val tasks = sampleTasks()
    composeRule.setContent {
      MyApplicationTheme(darkTheme = false) {
        DownloadsScreen(
          state = DownloadUiState(
            allDownloads = tasks,
            activeDownloads = tasks.take(3),
            completedDownloads = listOf(tasks[3]),
            failedDownloads = listOf(tasks[4]),
            runtimeInfo = mapOf(1L to DownloadRuntimeInfo(speedBps = 512_000L, activeConnections = 4))
          ),
          onPauseResume = { _, _ -> },
          onCancel = {}
        )
      }
    }

    composeRule.onNodeWithText("alpha.iso").assertIsDisplayed()

    // Filter Queued
    composeRule.onNodeWithTag("downloads_filter_row").performScrollToNode(hasText("Queued (1)"))
    composeRule.onNodeWithTag("filter_queued").performClick()
    composeRule.onNodeWithText("bravo.zip").assertIsDisplayed()

    // Filter Paused
    composeRule.onNodeWithTag("downloads_filter_row").performScrollToNode(hasText("Paused (1)"))
    composeRule.onNodeWithTag("filter_paused").performClick()
    composeRule.onNodeWithText("charlie.mp4").assertIsDisplayed()

    // Filter Failed
    composeRule.onNodeWithTag("downloads_filter_row").performScrollToNode(hasText("Failed (1)"))
    composeRule.onNodeWithTag("filter_failed").performClick()
    composeRule.onNodeWithText("echo.apk").assertIsDisplayed()

    // Switch back to All and test Search empty state
    composeRule.onNodeWithTag("downloads_filter_row").performScrollToNode(hasText("All"))
    composeRule.onNodeWithTag("filter_all").performClick()
    composeRule.onNodeWithTag("btn_search_downloads").performClick()
    composeRule.onNodeWithTag("downloads_search_input").performTextInput("nonexistent_query")
    composeRule.onNodeWithText("No matching downloads").assertIsDisplayed()
    composeRule.onNodeWithText("Clear search").performScrollTo().performClick()
    composeRule.onNodeWithText("alpha.iso").assertIsDisplayed()
  }

  @Test
  fun multiSelectSelectAllDeselectAndContextualBulkActionsWorkInAmoledDarkTheme() {
    val tasks = sampleTasks()
    var selectedIds by mutableStateOf(setOf(1L))
    var pausedIds: List<Long> = emptyList()
    var retriedIds: List<Long> = emptyList()

    composeRule.setContent {
      MyApplicationTheme(darkTheme = true) {
        DownloadsScreen(
          state = DownloadUiState(
            allDownloads = tasks,
            activeDownloads = tasks.take(3),
            completedDownloads = listOf(tasks[3]),
            failedDownloads = listOf(tasks[4]),
            selectedTaskIds = selectedIds
          ),
          onPauseResume = { _, _ -> },
          onCancel = {},
          onToggleSelection = { id ->
            selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
          },
          onSelectAll = { ids -> selectedIds = ids.toSet() },
          onClearSelection = { selectedIds = emptySet() },
          onBulkPause = { pausedIds = it },
          onBulkRetry = { retriedIds = it }
        )
      }
    }

    composeRule.onNodeWithTag("downloads_selection_header").assertIsDisplayed()
    composeRule.onNodeWithText("1 selected").assertIsDisplayed()
    composeRule.onNodeWithTag("downloads_bulk_action_bar").assertIsDisplayed()

    // Select all visible tasks -> button switches to "Deselect all" and Retry becomes available
    composeRule.onNodeWithTag("btn_select_toggle").performClick()
    assertEquals(5, selectedIds.size)
    composeRule.onNodeWithText("5 selected").assertIsDisplayed()
    composeRule.onNodeWithText("Deselect all").assertIsDisplayed()

    // Trigger contextual Pause & Retry
    composeRule.onNodeWithText("Pause").performClick()
    assertEquals(5, pausedIds.size)

    composeRule.onAllNodesWithText("Retry")[0].performClick()
    assertEquals(5, retriedIds.size)

    // Deselect all exits multi-select mode
    composeRule.onNodeWithTag("btn_select_toggle").performClick()
    assertEquals(0, selectedIds.size)
  }
}
