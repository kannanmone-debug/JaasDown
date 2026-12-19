package com.example.ui.browser

import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient

object SecureWebViewHelper {

  @Suppress("DEPRECATION")
  fun configureSecureWebView(webView: WebView, isPrivate: Boolean) {
    webView.settings.apply {
      javaScriptEnabled = true
      domStorageEnabled = !isPrivate
      allowFileAccess = false
      allowContentAccess = false
      allowFileAccessFromFileURLs = false
      allowUniversalAccessFromFileURLs = false
      mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
      saveFormData = false
      setGeolocationEnabled(false)
      useWideViewPort = true
      loadWithOverviewMode = true
      builtInZoomControls = true
      displayZoomControls = false
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        safeBrowsingEnabled = true
      }
    }

    // Remove legacy bridge interfaces to reduce attack surface
    webView.removeJavascriptInterface("searchBoxJavaBridge_")
    webView.removeJavascriptInterface("accessibility")
    webView.removeJavascriptInterface("accessibilityTraversal")

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      try {
        webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
      } catch (_: Throwable) {
      }
    }

    try {
      val cookieManager = CookieManager.getInstance()
      cookieManager.setAcceptCookie(!isPrivate)
      cookieManager.setAcceptThirdPartyCookies(webView, false)
    } catch (_: Throwable) {
      // Safe fallback in test environments without Chromium provider
    }
  }

  fun clearPrivateSessionData(webViews: Collection<WebView>) {
    webViews.forEach { wv ->
      try {
        wv.clearCache(true)
        wv.clearFormData()
        wv.clearHistory()
      } catch (_: Throwable) {
      }
    }
    try {
      WebStorage.getInstance().deleteAllData()
    } catch (_: Throwable) {
    }
    try {
      val cm = CookieManager.getInstance()
      cm.removeSessionCookies(null)
      cm.removeAllCookies(null)
      cm.flush()
    } catch (_: Throwable) {
    }
  }

  fun destroyWebViewSafely(
    webView: WebView,
    clearPrivateData: Boolean = false,
    rendererGone: Boolean = false
  ) {
    try {
      (webView.parent as? ViewGroup)?.removeView(webView)
      if (!rendererGone) {
        webView.stopLoading()
      }
      webView.setDownloadListener(null)
      webView.webChromeClient = WebChromeClient()
      webView.webViewClient = WebViewClient()
      if (!rendererGone) {
        if (clearPrivateData) {
          webView.clearCache(true)
          webView.clearFormData()
        }
        webView.clearHistory()
      }
      webView.removeAllViews()
      webView.destroy()
    } catch (_: Throwable) {
    }
  }

  fun getSafeCookieHeader(url: String, isPrivate: Boolean): String? {
    if (isPrivate) return null
    return try {
      CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }
    } catch (_: Throwable) {
      null
    }
  }
}

class JaasWebViewClient(
  private val tabId: String,
  private val isPrivate: Boolean,
  private val onPageStartedCallback: (tabId: String, url: String) -> Unit,
  private val onPageFinishedCallback: (tabId: String, url: String?, title: String?, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
  private val onSslErrorCallback: (tabId: String, failingUrl: String?) -> Unit,
  private val onUnsafeBlockedCallback: (tabId: String, url: String?) -> Unit,
  private val onDirectDownloadCallback: (url: String, userAgent: String?, cookie: String?, referer: String?) -> Unit,
  private val onRenderProcessGoneCallback: (tabId: String, didCrash: Boolean) -> Unit = { _, _ -> }
) : WebViewClient() {

  override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
    val url = request?.url?.toString()
    val isMainFrame = request?.isForMainFrame ?: true
    return handleUrlNavigation(view, url, isMainFrame)
  }

  @Deprecated("Deprecated in Java")
  override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
    return handleUrlNavigation(view, url, isMainFrame = true)
  }

  internal fun handleUrlNavigation(view: WebView?, url: String?, isMainFrame: Boolean): Boolean {
    if (url.isNullOrBlank()) return true
    if (BrowserUrlUtils.isUnsafeScheme(url) || !BrowserUrlUtils.isAllowedWebUrl(url)) {
      onUnsafeBlockedCallback(tabId, url)
      return true
    }

    if (isMainFrame && BrowserUrlUtils.isDirectDownloadUrl(url)) {
      val ua = try {
        view?.settings?.userAgentString
      } catch (_: Throwable) {
        null
      }
      val cookie = SecureWebViewHelper.getSafeCookieHeader(url, isPrivate)
      val referer = try {
        view?.url
      } catch (_: Throwable) {
        null
      }
      onDirectDownloadCallback(url, ua, cookie, referer)
      return true
    }
    return false
  }

  override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
    super.onPageStarted(view, url, favicon)
    if (!url.isNullOrBlank() && BrowserUrlUtils.isAllowedWebUrl(url)) {
      onPageStartedCallback(tabId, url)
    }
  }

  override fun onPageFinished(view: WebView?, url: String?) {
    super.onPageFinished(view, url)
    val safeUrl = url?.takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }
    onPageFinishedCallback(
      tabId,
      safeUrl,
      view?.title,
      view?.canGoBack() ?: false,
      view?.canGoForward() ?: false
    )
  }

  override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
    // NEVER ignore SSL certificate errors.
    handler?.cancel()
    onSslErrorCallback(tabId, error?.url ?: view?.url)
  }

  override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
    val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      detail?.didCrash() ?: false
    } else {
      false
    }
    onRenderProcessGoneCallback(tabId, didCrash)
    return true
  }
}
