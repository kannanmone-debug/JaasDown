package com.example.ui.browser

import android.content.ClipboardManager
import android.content.Context
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.JaasTheme

@Composable
fun BrowserScreen(
  viewModel: BrowserViewModel,
  onNavigateToDownloads: () -> Unit
) {
  val context = LocalContext.current
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val historyEntries by viewModel.historyEntries.collectAsStateWithLifecycle()
  val activeTab = state.activeTab

  val webViews = remember { mutableStateMapOf<String, WebView>() }
  val tabPrivacySnapshot = remember { mutableStateMapOf<String, Boolean>() }
  var hostContainer by remember { mutableStateOf<FrameLayout?>(null) }
  val snackbarHostState = remember { SnackbarHostState() }

  // Destroy WebViews for tabs that were closed
  LaunchedEffect(state.tabs) {
    val openIds = state.tabs.map { it.id }.toSet()
    val closedIds = webViews.keys.filter { it !in openIds }
    closedIds.forEach { closedId ->
      val wv = webViews.remove(closedId)
      val wasPrivate = tabPrivacySnapshot.remove(closedId) == true
      if (wv != null) {
        if (wv.parent is ViewGroup) {
          (wv.parent as ViewGroup).removeView(wv)
        }
        SecureWebViewHelper.destroyWebViewSafely(wv, clearPrivateData = wasPrivate)
      }
    }
  }

  // Clear cookies/cache/storage when private tabs close
  LaunchedEffect(state.privateCleanupSequence) {
    if (state.privateCleanupSequence > 0L) {
      SecureWebViewHelper.clearPrivateSessionData(webViews.values)
    }
  }

  // Clean up all WebViews when BrowserScreen leaves composition
  DisposableEffect(Unit) {
    onDispose {
      val hasAnyPrivate = tabPrivacySnapshot.values.any { it }
      if (hasAnyPrivate) {
        SecureWebViewHelper.clearPrivateSessionData(webViews.values)
      }
      webViews.values.forEach { wv ->
        if (wv.parent is ViewGroup) {
          (wv.parent as ViewGroup).removeView(wv)
        }
        SecureWebViewHelper.destroyWebViewSafely(wv, clearPrivateData = hasAnyPrivate)
      }
      webViews.clear()
      tabPrivacySnapshot.clear()
    }
  }

  // Surface transient status messages via Snackbar
  LaunchedEffect(state.statusMessage) {
    val msg = state.statusMessage ?: return@LaunchedEffect
    val result = snackbarHostState.showSnackbar(
      message = msg,
      actionLabel = if (msg.startsWith("Download started:") || msg.startsWith("Already downloading:")) "Downloads" else null,
      duration = SnackbarDuration.Short
    )
    if (result == SnackbarResult.ActionPerformed) {
      onNavigateToDownloads()
    }
    viewModel.clearStatusMessage()
  }

  fun getOrCreateWebView(tab: BrowserTabState): WebView {
    return webViews[tab.id] ?: WebView(context).apply {
      layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
      )
      SecureWebViewHelper.configureSecureWebView(this, tab.isPrivate)
      webViewClient = JaasWebViewClient(
        tabId = tab.id,
        isPrivate = tab.isPrivate,
        onPageStartedCallback = { id, url -> viewModel.onPageStarted(id, url) },
        onPageFinishedCallback = { id, url, title, canBack, canFwd ->
          viewModel.onPageFinished(id, url, title, canBack, canFwd)
        },
        onSslErrorCallback = { id, failingUrl ->
          viewModel.onSslErrorBlocked(id, failingUrl)
        },
        onUnsafeBlockedCallback = { id, blockedUrl ->
          viewModel.onUnsafeNavigationBlocked(id, blockedUrl)
        },
        onDirectDownloadCallback = { url, ua, cookie, referer ->
          viewModel.onDownloadDetected(
            url = url,
            userAgent = ua,
            cookie = cookie,
            referer = referer,
            isPrivate = tab.isPrivate
          )
        },
        onRenderProcessGoneCallback = { id, didCrash ->
          val deadWebView = webViews.remove(id)
          val wasPrivate = tabPrivacySnapshot.remove(id) == true
          if (deadWebView != null) {
            SecureWebViewHelper.destroyWebViewSafely(
              deadWebView,
              clearPrivateData = wasPrivate,
              rendererGone = true
            )
          }
          viewModel.onRendererProcessGone(id, didCrash)
        }
      )
      webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
          viewModel.onProgressChanged(
            tabId = tab.id,
            progress = newProgress,
            canGoBack = view?.canGoBack() ?: false,
            canGoForward = view?.canGoForward() ?: false
          )
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
          viewModel.onTitleReceived(tab.id, title)
        }
      }
      setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
        val cookie = SecureWebViewHelper.getSafeCookieHeader(url, tab.isPrivate)
        viewModel.onDownloadDetected(
          url = url,
          userAgent = userAgent,
          contentDisposition = contentDisposition,
          mimeType = mimeType,
          contentLength = contentLength,
          cookie = cookie,
          referer = this.url,
          isPrivate = tab.isPrivate
        )
      }
      tabPrivacySnapshot[tab.id] = tab.isPrivate
      webViews[tab.id] = this
      if (!tab.showNewTabPage) {
        loadUrl(tab.url)
      }
    }
  }

  fun attachWebView(container: FrameLayout, targetWebView: WebView) {
    if (container.childCount != 1 || container.getChildAt(0) !== targetWebView) {
      container.removeAllViews()
      (targetWebView.parent as? ViewGroup)?.removeView(targetWebView)
      container.addView(targetWebView)
    }
  }

  fun openUrlInActiveTab(url: String) {
    val existing = webViews[activeTab.id]
    val targetWebView = if (existing != null) {
      existing.loadUrl(url)
      existing
    } else {
      getOrCreateWebView(
        activeTab.copy(
          url = url,
          showNewTabPage = false
        )
      )
    }
    hostContainer?.let { container -> attachWebView(container, targetWebView) }
  }

  // Attach active tab's WebView lazily when displaying a web page (avoid idle renderer on New Tab)
  LaunchedEffect(activeTab.id, activeTab.showNewTabPage, hostContainer) {
    val container = hostContainer ?: return@LaunchedEffect
    if (activeTab.showNewTabPage) {
      container.removeAllViews()
      return@LaunchedEffect
    }
    val targetWebView = getOrCreateWebView(activeTab)
    attachWebView(container, targetWebView)
  }

  val activeWebView = webViews[activeTab.id]

  BackHandler(enabled = activeTab.canGoBack && !activeTab.showNewTabPage) {
    activeWebView?.goBack()
  }

  val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

  Scaffold(
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = {
      SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
          .navigationBarsPadding()
          .padding(bottom = JaasTheme.bottomNavClearance + if (isImeVisible) 8.dp else 60.dp)
      )
    },
    topBar = {
      BrowserTopBar(
        activeTab = activeTab,
        tabCount = state.tabs.size,
        addressInput = state.addressInput,
        onAddressInputChange = { viewModel.updateAddressInput(it) },
        onClearAddress = { viewModel.updateAddressInput("") },
        onPasteAddress = {
          val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
          val pasted = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
          if (!pasted.isNullOrBlank()) {
            viewModel.updateAddressInput(pasted)
          }
        },
        onSubmitAddress = {
          viewModel.submitAddress(state.addressInput)?.let { url ->
            openUrlInActiveTab(url)
          }
        },
        onOpenTabSwitcher = { viewModel.setTabSwitcherOpen(true) }
      )
    },
    bottomBar = {
      if (!isImeVisible) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = JaasTheme.bottomNavClearance)
        ) {
          BrowserBottomToolbar(
            activeTab = activeTab,
            onBack = { activeWebView?.goBack() },
            onForward = { activeWebView?.goForward() },
            onRefreshOrStop = {
              if (activeTab.isLoading) {
                activeWebView?.stopLoading()
              } else if (!activeTab.showNewTabPage) {
                activeWebView?.reload()
              }
            },
            onHome = { viewModel.navigateHome() },
            onFindDownloads = {
              val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
              val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
              viewModel.checkClipboardText(clipText)
            },
            onOpenHistory = { viewModel.setHistorySheetOpen(true) }
          )
        }
      }
    }
  ) { padding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding)
        .imePadding()
    ) {
      AndroidView(
        factory = { ctx ->
          FrameLayout(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT
            )
            hostContainer = this
            if (!activeTab.showNewTabPage) {
              val initialWv = getOrCreateWebView(activeTab)
              addView(initialWv)
            }
          }
        },
        modifier = Modifier.fillMaxSize()
      )

      if (activeTab.showNewTabPage) {
        NewTabQuickAccessPage(
          isPrivate = activeTab.isPrivate,
          recentHistory = historyEntries.take(3),
          onOpenUrl = { url ->
            viewModel.submitAddress(url)?.let { resolved ->
              openUrlInActiveTab(resolved)
            }
          }
        )
      }
    }
  }

  // Download Confirmation Dialog
  state.pendingDownload?.let { candidate ->
    DownloadConfirmationDialog(
      candidate = candidate,
      destinationPath = state.destinationPath,
      duplicateWarningUrl = state.duplicateWarningUrl,
      onDismiss = { viewModel.dismissDownloadConfirmation() },
      onConfirm = { editedName ->
        viewModel.confirmPendingDownload(editedName)
      }
    )
  }

  // Tab Switcher Dialog
  if (state.isTabSwitcherOpen) {
    TabSwitcherDialog(
      tabs = state.tabs,
      activeTabId = state.activeTabId,
      onDismiss = { viewModel.setTabSwitcherOpen(false) },
      onSelectTab = { tabId -> viewModel.switchTab(tabId) },
      onCloseTab = { tabId -> viewModel.closeTab(tabId) },
      onNewTab = { viewModel.createNewTab(isPrivate = false) },
      onNewPrivateTab = { viewModel.createNewTab(isPrivate = true) }
    )
  }

  // Browser History Dialog
  if (state.isHistorySheetOpen) {
    BrowserHistoryDialog(
      entries = historyEntries,
      searchQuery = state.historySearchQuery,
      onSearchQueryChange = { viewModel.updateHistorySearchQuery(it) },
      onDismiss = { viewModel.setHistorySheetOpen(false) },
      onOpenEntry = { entry ->
        viewModel.openHistoryEntry(entry)?.let { url ->
          openUrlInActiveTab(url)
        }
      },
      onDeleteEntry = { id -> viewModel.deleteHistoryEntry(id) },
      onClearAll = { viewModel.clearAllHistory() }
    )
  }
}
