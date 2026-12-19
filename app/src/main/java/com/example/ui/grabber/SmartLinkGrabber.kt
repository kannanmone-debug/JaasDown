package com.example.ui.grabber

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import com.example.torrent.TorrentSecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class LinkAnalysisResult(
  val url: String,
  val filename: String,
  val contentLength: Long,
  val contentType: String,
  val acceptsRanges: Boolean,
  val isValid: Boolean,
  val error: String? = null
)

data class BatchLinkItem(
  val url: String,
  val isValid: Boolean,
  val isDuplicate: Boolean,
  val selected: Boolean = true
)

object LinkValidationManager {
  fun isValidDownloadUrl(rawUrl: String): Boolean {
    val trimmed = rawUrl.trim()
    if (trimmed.isBlank()) return false
    if (TorrentSecurityUtils.isMagnetUri(trimmed)) return true
    val lower = trimmed.lowercase()
    if (lower.startsWith("javascript:") ||
        lower.startsWith("file:") ||
        lower.startsWith("content:") ||
        lower.startsWith("intent:") ||
        lower.startsWith("data:") ||
        lower.startsWith("vbscript:") ||
        lower.startsWith("ftp:") ||
        lower.startsWith("mailto:") ||
        lower.startsWith("about:")) {
      return false
    }
    return lower.startsWith("http://") || lower.startsWith("https://")
  }

  fun extractFilenameFromUrl(urlStr: String): String {
    return try {
      val uri = Uri.parse(urlStr)
      val path = uri.lastPathSegment ?: ""
      val decoded = Uri.decode(path)
      if (decoded.isNotBlank() && decoded.contains('.')) {
        decoded.substringAfterLast('/').substringAfterLast('\\')
      } else {
        "download_file"
      }
    } catch (_: Exception) {
      "download_file"
    }
  }
}

object ClipboardLinkDetector {
  fun getClipboardLink(context: Context): String? {
    return try {
      val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
      val clip = clipboard?.primaryClip
      if (clip != null && clip.itemCount > 0) {
        val text = clip.getItemAt(0)?.text?.toString()?.trim()
        if (text != null && LinkValidationManager.isValidDownloadUrl(text)) {
          return text
        }
      }
      null
    } catch (_: Exception) {
      null
    }
  }
}

object LinkAnalyzer {
  private val client = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()

  suspend fun analyze(url: String): LinkAnalysisResult = withContext(Dispatchers.IO) {
    if (TorrentSecurityUtils.isMagnetUri(url)) {
      val parsed = TorrentSecurityUtils.parseMagnetUri(url)
      return@withContext LinkAnalysisResult(
        url = url,
        filename = parsed?.displayName?.takeIf { it.isNotBlank() } ?: "magnet_download.torrent",
        contentLength = -1L,
        contentType = "application/x-bittorrent",
        acceptsRanges = false,
        isValid = true
      )
    }

    if (!LinkValidationManager.isValidDownloadUrl(url)) {
      return@withContext LinkAnalysisResult(
        url = url,
        filename = "unknown",
        contentLength = -1L,
        contentType = "",
        acceptsRanges = false,
        isValid = false,
        error = "Invalid or unsafe URL scheme"
      )
    }

    val defaultFilename = LinkValidationManager.extractFilenameFromUrl(url)

    try {
      val request = Request.Builder()
        .url(url)
        .head()
        .build()

      client.newCall(request).execute().use { response ->
        val code = response.code
        val contentType = response.header("Content-Type", "") ?: ""
        val contentLengthHeader = response.header("Content-Length", "-1")
        val contentLength = contentLengthHeader?.toLongOrNull() ?: -1L
        val acceptRanges = response.header("Accept-Ranges", "")
        val acceptsRanges = acceptRanges?.contains("bytes", ignoreCase = true) == true
        val disposition = response.header("Content-Disposition", "")
        var filename = defaultFilename
        if (!disposition.isNullOrBlank()) {
          val matcher = Regex("filename\\s*=\\s*[\"']?([^\"';]+)[\"']?", RegexOption.IGNORE_CASE).find(disposition)
          if (matcher != null && matcher.groupValues.size > 1) {
            filename = matcher.groupValues[1].trim()
          }
        }

        if (code in 200..399) {
          return@withContext LinkAnalysisResult(
            url = url,
            filename = filename,
            contentLength = contentLength,
            contentType = contentType,
            acceptsRanges = acceptsRanges,
            isValid = true
          )
        } else {
          return@withContext LinkAnalysisResult(
            url = url,
            filename = filename,
            contentLength = contentLength,
            contentType = contentType,
            acceptsRanges = acceptsRanges,
            isValid = true,
            error = "HTTP status $code"
          )
        }
      }
    } catch (_: Exception) {
      return@withContext LinkAnalysisResult(
        url = url,
        filename = defaultFilename,
        contentLength = -1L,
        contentType = "",
        acceptsRanges = false,
        isValid = true
      )
    }
  }
}

object BatchLinkImporter {
  fun parseBatch(rawText: String): List<String> {
    return rawText.lineSequence()
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .filter { LinkValidationManager.isValidDownloadUrl(it) }
      .distinct()
      .toList()
  }
}
