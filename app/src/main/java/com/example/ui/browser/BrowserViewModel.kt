package com.example.ui.browser

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.JaasApplication
import com.example.data.entity.BrowserHistoryEntity
import com.example.data.repository.BrowserHistoryRepository
import com.example.data.repository.DownloadRepository
import com.example.engine.FileMerger
import com.example.engine.TransientRequestHeaders
import com.example.service.DownloadCoordinator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class BrowserTabState(
  val id: String = UUID.randomUUID().toString(),
  val url: String = BrowserUrlUtils.HOME_URL,
  val title: String = "New Tab",
  val isPrivate: Boolean = false,
  val progress: Int = 0,
  val isLoading: Boolean = false,
  val canGoBack: Boolean = false,
  val canGoForward: Boolean = false,
  val isSecureHttps: Boolean = true,
  val sslWarningMessage: String? = null,
  val blockedMessage: String? = null,
  val showNewTabPage: Boolean = true
)

data class BrowserUiState(
  val tabs: List<BrowserTabState> = listOf(BrowserTabState()),
  val activeTabId: String = tabs.first().id,
  val addressInput: String = BrowserUrlUtils.HOME_URL,
  val pendingDownload: DownloadCandidate? = null,
  val duplicateWarningUrl: String? = null,
  val statusMessage: String? = null,
  val isHistorySheetOpen: Boolean = false,
  val isTabSwitcherOpen: Boolean = false,
  val historySearchQuery: String = "",
  val destinationPath: String = "",
  val privateCleanupSequence: Long = 0L
) {
  val activeTab: BrowserTabState
    get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
}

@OptIn(ExperimentalCoroutinesApi::class)
class BrowserViewModel(
  application: Application,
  private val browserHistoryRepository: BrowserHistoryRepository,
  private val downloadRepository: DownloadRepository,
  private val coordinator: DownloadCoordinator,
  private val destinationDirProvider: () -> File
) : AndroidViewModel(application) {

  private val initialTab = BrowserTabState()
  private val _uiState = MutableStateFlow(
    BrowserUiState(
      tabs = listOf(initialTab),
      activeTabId = initialTab.id,
      addressInput = initialTab.url,
      destinationPath = destinationDirProvider().absolutePath
    )
  )
  val uiState: StateFlow<BrowserUiState> = _uiState

  private val historyQuery = MutableStateFlow("")

  @Volatile
  private var duplicateUrlWarningEnabled: Boolean = true

  init {
    viewModelScope.launch {
      downloadRepository.settings.collect { settings ->
        if (settings != null) {
          duplicateUrlWarningEnabled = settings.duplicateUrlWarning
        }
      }
    }
  }

  val historyEntries: StateFlow<List<BrowserHistoryEntity>> = historyQuery
    .flatMapLatest { q ->
      if (q.isBlank()) browserHistoryRepository.observeHistory() else browserHistoryRepository.searchHistory(q)
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  fun updateAddressInput(input: String) {
    _uiState.update { it.copy(addressInput = input) }
  }

  fun submitAddress(rawInput: String): String? {
    return when (val resolution = BrowserUrlUtils.resolveAddressInput(rawInput)) {
      is AddressResolution.Navigate -> {
        val targetUrl = resolution.url
        _uiState.update { state ->
          val updatedTabs = state.tabs.map { tab ->
            if (tab.id == state.activeTabId) {
              tab.copy(
                url = targetUrl,
                isSecureHttps = BrowserUrlUtils.isSecureHttps(targetUrl),
                sslWarningMessage = null,
                blockedMessage = null,
                showNewTabPage = false
              )
            } else tab
          }
          state.copy(
            tabs = updatedTabs,
            addressInput = targetUrl,
            statusMessage = null
          )
        }
        targetUrl
      }
      is AddressResolution.Blocked -> {
        _uiState.update { state ->
          val updatedTabs = state.tabs.map { tab ->
            if (tab.id == state.activeTabId) tab.copy(blockedMessage = resolution.reason) else tab
          }
          state.copy(tabs = updatedTabs, statusMessage = resolution.reason)
        }
        null
      }
    }
  }

  fun navigateHome(): String {
    val home = BrowserUrlUtils.HOME_URL
    _uiState.update { state ->
      val updatedTabs = state.tabs.map { tab ->
        if (tab.id == state.activeTabId) {
          tab.copy(
            url = home,
            title = if (tab.isPrivate) "Private Tab" else "New Tab",
            isSecureHttps = true,
            sslWarningMessage = null,
            blockedMessage = null,
            showNewTabPage = true
          )
        } else tab
      }
      state.copy(tabs = updatedTabs, addressInput = home, statusMessage = null)
    }
    return home
  }

  fun onPageStarted(tabId: String, url: String) {
    if (!BrowserUrlUtils.isAllowedWebUrl(url) && url != "about:blank") return
    _uiState.update { state ->
      val updatedTabs = state.tabs.map { tab ->
        if (tab.id == tabId) {
          tab.copy(
            url = url,
            isLoading = true,
            progress = 10,
            isSecureHttps = BrowserUrlUtils.isSecureHttps(url),
            sslWarningMessage = null,
            blockedMessage = null,
            showNewTabPage = if (url == BrowserUrlUtils.HOME_URL && tab.showNewTabPage) true else false
          )
        } else tab
      }
      val newAddress = if (state.activeTabId == tabId) url else state.addressInput
      state.copy(tabs = updatedTabs, addressInput = newAddress)
    }
  }

  fun onPageFinished(
    tabId: String,
    url: String?,
    title: String?,
    canGoBack: Boolean,
    canGoForward: Boolean
  ) {
    val validUrl = url?.takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }
    var shouldRecordHistory = false
    var recordedUrl = ""
    var recordedTitle = ""

    _uiState.update { state ->
      val updatedTabs = state.tabs.map { tab ->
        if (tab.id == tabId) {
          val resolvedUrl = validUrl ?: tab.url
          val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: resolvedUrl
          if (!tab.isPrivate && validUrl != null) {
            shouldRecordHistory = true
            recordedUrl = resolvedUrl
            recordedTitle = resolvedTitle
          }
          tab.copy(
            url = resolvedUrl,
            title = resolvedTitle,
            isLoading = false,
            progress = 100,
            canGoBack = canGoBack,
            canGoForward = canGoForward,
            isSecureHttps = BrowserUrlUtils.isSecureHttps(resolvedUrl)
          )
        } else tab
      }
      val newAddress = if (state.activeTabId == tabId && validUrl != null) validUrl else state.addressInput
      state.copy(tabs = updatedTabs, addressInput = newAddress)
    }

    if (shouldRecordHistory) {
      viewModelScope.launch {
        browserHistoryRepository.recordVisit(recordedUrl, recordedTitle)
      }
    }
  }

  fun onProgressChanged(tabId: String, progress: Int, canGoBack: Boolean, canGoForward: Boolean) {
    _uiState.update { state ->
      val updatedTabs = state.tabs.map { tab ->
        if (tab.id == tabId) {
          tab.copy(
            progress = progress.coerceIn(0, 100),
            isLoading = progress in 1..99,
            canGoBack = canGoBack,
            canGoForward = canGoForward
          )
        } else tab
      }
      state.copy(tabs = updatedTabs)
    }
  }

  fun onTitleReceived(tabId: String, title: String?) {
    if (title.isNullOrBlank()) return
    _uiState.update { state ->
      val updatedTabs = state.tabs.map { tab ->
        if (tab.id == tabId) tab.copy(title = title) else tab
      }
      state.copy(tabs = updatedTabs)
    }
  }

  fun onSslErrorBlocked(tabId: String, failingUrl: String?) {
    val msg = "Connection blocked: Invalid SSL certificate${failingUrl?.let { " for $it" }.orEmpty()}"
    _uiState.update { state ->
      val updatedTabs = state.tabs.map { tab ->
        if (tab.id == tabId) {
          tab.copy(
            isLoading = false,
            isSecureHttps = false,
            sslWarningMessage = msg
          )
        } else tab
      }
      state.copy(tabs = updatedTabs, statusMessage = msg)
    }
  }

  fun onUnsafeNavigationBlocked(tabId: String, url: String?) {
    val msg = "Blocked unsafe link scheme: ${url?.substringBefore(':').orEmpty()}"
    _uiState.update { state ->
      val updatedTabs = state.tabs.map { tab ->
        if (tab.id == tabId) tab.copy(blockedMessage = msg) else tab
      }
      state.copy(tabs = updatedTabs, statusMessage = msg)
    }
  }

  fun onRendererProcessGone(tabId: String, didCrash: Boolean) {
    val msg = if (didCrash) {
      "Web page crashed and was reset. Tap Go to reload."
    } else {
      "Web page closed to free memory. Tap Go to reload."
    }
    _uiState.update { state ->
      val crashedTab = state.tabs.firstOrNull { it.id == tabId }
      val updatedTabs = state.tabs.map { tab ->
        if (tab.id == tabId) {
          tab.copy(
            isLoading = false,
            progress = 0,
            canGoBack = false,
            canGoForward = false,
            showNewTabPage = true
          )
        } else tab
      }
      val updatedAddress = if (state.activeTabId == tabId && crashedTab != null) {
        crashedTab.url
      } else {
        state.addressInput
      }
      state.copy(
        tabs = updatedTabs,
        addressInput = updatedAddress,
        statusMessage = msg
      )
    }
  }

  fun createNewTab(isPrivate: Boolean = false, initialUrl: String = BrowserUrlUtils.HOME_URL): BrowserTabState {
    val safeUrl = if (BrowserUrlUtils.isAllowedWebUrl(initialUrl)) initialUrl else BrowserUrlUtils.HOME_URL
    val newTab = BrowserTabState(
      url = safeUrl,
      title = if (isPrivate) "Private Tab" else "New Tab",
      isPrivate = isPrivate,
      isSecureHttps = BrowserUrlUtils.isSecureHttps(safeUrl),
      showNewTabPage = initialUrl == BrowserUrlUtils.HOME_URL
    )
    _uiState.update { state ->
      state.copy(
        tabs = state.tabs + newTab,
        activeTabId = newTab.id,
        addressInput = newTab.url,
        isTabSwitcherOpen = false
      )
    }
    return newTab
  }

  fun switchTab(tabId: String) {
    _uiState.update { state ->
      val target = state.tabs.firstOrNull { it.id == tabId } ?: return@update state
      state.copy(
        activeTabId = target.id,
        addressInput = target.url,
        isTabSwitcherOpen = false
      )
    }
  }

  fun closeTab(tabId: String) {
    _uiState.update { state ->
      val closingTab = state.tabs.firstOrNull { it.id == tabId } ?: return@update state
      val remaining = state.tabs.filterNot { it.id == tabId }
      val nextCleanupSeq = if (closingTab.isPrivate) state.privateCleanupSequence + 1L else state.privateCleanupSequence

      if (remaining.isEmpty()) {
        val replacement = BrowserTabState(isPrivate = false)
        state.copy(
          tabs = listOf(replacement),
          activeTabId = replacement.id,
          addressInput = replacement.url,
          privateCleanupSequence = nextCleanupSeq
        )
      } else {
        val nextActive = if (state.activeTabId == tabId) remaining.last() else state.tabs.first { it.id == state.activeTabId }
        state.copy(
          tabs = remaining,
          activeTabId = nextActive.id,
          addressInput = nextActive.url,
          privateCleanupSequence = nextCleanupSeq
        )
      }
    }
  }

  fun onDownloadDetected(
    url: String,
    userAgent: String? = null,
    contentDisposition: String? = null,
    mimeType: String? = null,
    contentLength: Long = -1L,
    cookie: String? = null,
    referer: String? = null,
    isPrivate: Boolean = _uiState.value.activeTab.isPrivate,
    isFromClipboard: Boolean = false
  ) {
    if (!BrowserUrlUtils.isAllowedWebUrl(url)) {
      _uiState.update { it.copy(statusMessage = "Blocked unsupported download URL") }
      return
    }
    if (BrowserUrlUtils.isStreamingPlaylistUrl(url)) {
      _uiState.update { it.copy(statusMessage = "Streaming playlists (HLS/DASH) cannot be downloaded directly") }
      return
    }

    val resolvedMime = BrowserUrlUtils.inferMimeType(url, mimeType)
    val resolvedName = BrowserUrlUtils.resolveSuggestedFileName(url, contentDisposition, resolvedMime)

    val candidate = DownloadCandidate(
      url = url.trim(),
      fileName = resolvedName,
      mimeType = resolvedMime,
      contentLength = contentLength,
      cookie = if (isPrivate) null else cookie,
      userAgent = userAgent,
      referer = if (isPrivate) null else referer,
      isPrivate = isPrivate,
      isFromClipboard = isFromClipboard
    )

    viewModelScope.launch {
      val existing = if (duplicateUrlWarningEnabled) {
        downloadRepository.getActiveDownloadByUrl(candidate.url)
      } else null
      _uiState.update {
        it.copy(
          pendingDownload = candidate,
          duplicateWarningUrl = existing?.url
        )
      }
    }
  }

  fun checkClipboardText(clipText: String?) {
    val validUrl = BrowserUrlUtils.extractClipboardDownloadUrl(clipText)
    if (validUrl == null) {
      _uiState.update { it.copy(statusMessage = "No valid HTTP/HTTPS link found in clipboard") }
      return
    }
    onDownloadDetected(
      url = validUrl,
      isPrivate = _uiState.value.activeTab.isPrivate,
      isFromClipboard = true
    )
  }

  fun dismissDownloadConfirmation() {
    _uiState.update { it.copy(pendingDownload = null, duplicateWarningUrl = null) }
  }

  fun confirmPendingDownload(
    editedFileName: String,
    onEnqueued: (isDuplicate: Boolean) -> Unit = {}
  ) {
    val candidate = _uiState.value.pendingDownload ?: return
    val sanitizedName = FileMerger.sanitizeFileName(editedFileName.ifBlank { candidate.fileName })

    viewModelScope.launch {
      val existing = if (duplicateUrlWarningEnabled) {
        downloadRepository.getActiveDownloadByUrl(candidate.url)
      } else null
      if (existing != null) {
        _uiState.update {
          it.copy(
            pendingDownload = null,
            duplicateWarningUrl = null,
            statusMessage = "Already downloading: ${existing.fileName}"
          )
        }
        onEnqueued(true)
        return@launch
      }

      val transientHeaders = if (
        !candidate.cookie.isNullOrBlank() ||
        !candidate.userAgent.isNullOrBlank() ||
        !candidate.referer.isNullOrBlank()
      ) {
        TransientRequestHeaders(
          cookie = candidate.cookie,
          userAgent = candidate.userAgent,
          referer = candidate.referer
        )
      } else null

      coordinator.enqueueDownload(
        url = candidate.url,
        fileName = sanitizedName,
        mimeType = candidate.mimeType,
        transientHeaders = transientHeaders
      )

      _uiState.update {
        it.copy(
          pendingDownload = null,
          duplicateWarningUrl = null,
          statusMessage = "Download started: $sanitizedName"
        )
      }
      onEnqueued(false)
    }
  }

  fun setHistorySheetOpen(open: Boolean) {
    _uiState.update { it.copy(isHistorySheetOpen = open) }
  }

  fun setTabSwitcherOpen(open: Boolean) {
    _uiState.update { it.copy(isTabSwitcherOpen = open) }
  }

  fun updateHistorySearchQuery(query: String) {
    historyQuery.value = query
    _uiState.update { it.copy(historySearchQuery = query) }
  }

  fun openHistoryEntry(entry: BrowserHistoryEntity): String? {
    _uiState.update { it.copy(isHistorySheetOpen = false) }
    return submitAddress(entry.url)
  }

  fun deleteHistoryEntry(id: Long) {
    viewModelScope.launch {
      browserHistoryRepository.deleteEntry(id)
    }
  }

  fun clearAllHistory() {
    viewModelScope.launch {
      browserHistoryRepository.clearAll()
    }
  }

  fun clearStatusMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }

  class Factory(private val app: JaasApplication) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return BrowserViewModel(
        application = app,
        browserHistoryRepository = app.browserHistoryRepository,
        downloadRepository = app.repository,
        coordinator = app.coordinator,
        destinationDirProvider = { app.downloadDirectoryFile }
      ) as T
    }
  }
}
