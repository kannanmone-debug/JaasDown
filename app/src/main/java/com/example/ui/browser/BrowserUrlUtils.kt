package com.example.ui.browser

import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import com.example.engine.FileMerger
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

sealed class AddressResolution {
  data class Navigate(val url: String) : AddressResolution()
  data class Blocked(val reason: String) : AddressResolution()
}

data class DownloadCandidate(
  val url: String,
  val fileName: String,
  val mimeType: String,
  val contentLength: Long,
  val cookie: String? = null,
  val userAgent: String? = null,
  val referer: String? = null,
  val isPrivate: Boolean = false,
  val isFromClipboard: Boolean = false
)

object BrowserUrlUtils {

  const val HOME_URL = "https://www.google.com"
  const val PRIVATE_BROWSING_NOTICE =
    "Private tabs do not save browsing history in this app and clear cookies, cache, and site storage when closed. They do not hide your traffic from your ISP, local network, or visited websites."

  private val UNSAFE_SCHEMES = listOf(
    "javascript:",
    "file:",
    "content:",
    "data:",
    "intent:",
    "vbscript:",
    "blob:",
    "tel:",
    "mailto:",
    "sms:",
    "market:",
    "geo:"
  )

  private val STREAMING_PLAYLIST_EXTENSIONS = setOf("m3u8", "mpd", "ism", "isml")

  private val DIRECT_DOWNLOAD_EXTENSIONS = setOf(
    "pdf", "apk", "zip", "rar", "7z", "tar", "gz", "bz2", "xz",
    "mp4", "mkv", "webm", "avi", "mov", "m4v",
    "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus",
    "iso", "dmg", "exe", "msi", "deb", "rpm",
    "doc", "docx", "xls", "xlsx", "ppt", "pptx",
    "epub", "mobi", "csv", "bin", "img"
  )

  private val DIRECT_DOWNLOAD_MIME_PREFIXES = listOf(
    "video/",
    "audio/"
  )

  private val DIRECT_DOWNLOAD_EXACT_MIMES = setOf(
    "application/pdf",
    "application/vnd.android.package-archive",
    "application/zip",
    "application/x-zip-compressed",
    "application/x-rar-compressed",
    "application/vnd.rar",
    "application/x-7z-compressed",
    "application/x-tar",
    "application/gzip",
    "application/octet-stream",
    "application/x-msdownload",
    "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/epub+zip"
  )

  fun isUnsafeScheme(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val normalized = url.trim().lowercase(Locale.US)
    if (UNSAFE_SCHEMES.any { normalized.startsWith(it) }) return true
    val colonIdx = normalized.indexOf(':')
    if (colonIdx > 0) {
      val scheme = normalized.substring(0, colonIdx)
      if (scheme.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) {
        return scheme != "http" && scheme != "https" && normalized != "about:blank"
      }
    }
    return false
  }

  fun isAllowedWebUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val trimmed = url.trim()
    if (isUnsafeScheme(trimmed)) return false
    val parsed = trimmed.toHttpUrlOrNull() ?: return false
    return (parsed.scheme == "http" || parsed.scheme == "https") && parsed.host.isNotBlank()
  }

  fun isSecureHttps(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val parsed = url.trim().toHttpUrlOrNull() ?: return false
    return parsed.scheme == "https"
  }

  fun resolveAddressInput(input: String): AddressResolution {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) {
      return AddressResolution.Blocked("Please enter a URL or search query")
    }
    if (isUnsafeScheme(trimmed)) {
      return AddressResolution.Blocked("Blocked unsafe or unsupported URL scheme")
    }
    if (trimmed.contains("://")) {
      val parsed = trimmed.toHttpUrlOrNull()
      return if (parsed != null && (parsed.scheme == "http" || parsed.scheme == "https") && parsed.host.isNotBlank()) {
        AddressResolution.Navigate(parsed.toString())
      } else {
        AddressResolution.Blocked("Only valid HTTP and HTTPS URLs are supported")
      }
    }

    val looksLikeHost = !trimmed.contains(' ') && (
      trimmed.contains('.') ||
        trimmed.startsWith("localhost", ignoreCase = true)
      )

    if (looksLikeHost) {
      val candidateUrl = "https://$trimmed"
      val parsed = candidateUrl.toHttpUrlOrNull()
      if (parsed != null && parsed.host.isNotBlank()) {
        return AddressResolution.Navigate(parsed.toString())
      }
    }

    val encodedQuery = URLEncoder.encode(trimmed, "UTF-8")
    return AddressResolution.Navigate("https://www.google.com/search?q=$encodedQuery")
  }

  fun isStreamingPlaylistUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val parsed = url.trim().toHttpUrlOrNull() ?: return false
    val ext = parsed.pathSegments.lastOrNull()?.substringAfterLast('.', "")?.lowercase(Locale.US).orEmpty()
    return ext in STREAMING_PLAYLIST_EXTENSIONS
  }

  fun isDirectDownloadUrl(url: String?, mimeType: String? = null): Boolean {
    if (!isAllowedWebUrl(url)) return false
    val safeUrl = url!!.trim()
    if (isStreamingPlaylistUrl(safeUrl)) return false

    val parsed = safeUrl.toHttpUrlOrNull() ?: return false
    val lastSegment = parsed.pathSegments.lastOrNull().orEmpty()
    val ext = lastSegment.substringAfterLast('.', "").lowercase(Locale.US)
    if (ext.isNotEmpty() && ext in DIRECT_DOWNLOAD_EXTENSIONS) {
      return true
    }

    val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
    if (normalizedMime.isNotEmpty()) {
      if (normalizedMime in DIRECT_DOWNLOAD_EXACT_MIMES) return true
      if (DIRECT_DOWNLOAD_MIME_PREFIXES.any { normalizedMime.startsWith(it) }) return true
    }
    return false
  }

  fun inferMimeType(url: String, explicitMimeType: String?): String {
    val cleanExplicit = explicitMimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
    if (cleanExplicit.isNotEmpty() && cleanExplicit != "application/octet-stream" && cleanExplicit != "binary/octet-stream") {
      return cleanExplicit
    }
    val parsed = url.toHttpUrlOrNull()
    val ext = parsed?.pathSegments?.lastOrNull()
      ?.substringAfterLast('.', "")
      ?.lowercase(Locale.US)
      .orEmpty()

    if (ext.isNotEmpty()) {
      val fromMap = when (ext) {
        "pdf" -> "application/pdf"
        "apk" -> "application/vnd.android.package-archive"
        "zip" -> "application/zip"
        "rar" -> "application/vnd.rar"
        "7z" -> "application/x-7z-compressed"
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "iso" -> "application/x-iso9660-image"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
      }
      if (!fromMap.isNullOrBlank()) return fromMap
    }

    return cleanExplicit.ifEmpty { "application/octet-stream" }
  }

  fun resolveSuggestedFileName(
    url: String,
    contentDisposition: String?,
    mimeType: String?
  ): String {
    val fromDisposition = parseContentDispositionFilename(contentDisposition)
    if (!fromDisposition.isNullOrBlank()) {
      return FileMerger.sanitizeFileName(fromDisposition)
    }

    val parsedUrl = url.toHttpUrlOrNull()
    val rawLastSegment = parsedUrl?.pathSegments?.lastOrNull()?.takeIf { it.isNotBlank() }
    if (!rawLastSegment.isNullOrBlank() && rawLastSegment.contains('.')) {
      val decoded = try {
        URLDecoder.decode(rawLastSegment, "UTF-8")
      } catch (_: Exception) {
        rawLastSegment
      }
      return FileMerger.sanitizeFileName(decoded)
    }

    val guessed = try {
      URLUtil.guessFileName(url, contentDisposition, mimeType)
    } catch (_: Exception) {
      null
    }

    val chosen = guessed?.takeIf { it.isNotBlank() && it != "downloadfile.bin" }
      ?: rawLastSegment
      ?: "downloaded_file"

    return FileMerger.sanitizeFileName(chosen)
  }

  private fun parseContentDispositionFilename(disposition: String?): String? {
    if (disposition.isNullOrBlank()) return null

    // Prefer RFC 5987 filename*=UTF-8''...
    val extRegex = Regex("filename\\*\\s*=\\s*(?:UTF-8''|utf-8'')?\"?([^\";]+)\"?")
    val extMatch = extRegex.find(disposition)?.groupValues?.getOrNull(1)?.trim()
    if (!extMatch.isNullOrBlank()) {
      val decoded = try {
        URLDecoder.decode(extMatch, "UTF-8")
      } catch (_: Exception) {
        extMatch
      }
      return decoded.substringAfterLast('/').substringAfterLast('\\').trim()
    }

    val stdRegex = Regex("filename\\s*=\\s*\"?([^\";]+)\"?")
    val stdMatch = stdRegex.find(disposition)?.groupValues?.getOrNull(1)?.trim()
    if (!stdMatch.isNullOrBlank()) {
      return stdMatch.substringAfterLast('/').substringAfterLast('\\').trim()
    }
    return null
  }

  fun extractClipboardDownloadUrl(clipText: String?): String? {
    if (clipText.isNullOrBlank()) return null
    val trimmed = clipText.trim()
    if (isUnsafeScheme(trimmed)) return null
    if (isAllowedWebUrl(trimmed)) {
      return trimmed.toHttpUrlOrNull()?.toString()
    }

    val urlRegex = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    val match = urlRegex.find(trimmed)?.value ?: return null
    val cleaned = match.trimEnd('.', ',', ';', ')', ']')
    return cleaned.toHttpUrlOrNull()?.toString()
  }

  fun formatDisplayFileSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown size"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
      gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
      mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
      kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
      else -> "$bytes B"
    }
  }
}
