package com.example.social

import android.net.Uri
import java.util.Locale

object SocialMediaDetector {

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
    "geo:",
    "about:"
  )

  private val DIRECT_MEDIA_EXTENSIONS = setOf(
    "mp4", "mkv", "webm", "avi", "mov", "m4v", "flv", "3gp",
    "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus"
  )

  fun isValidWebUrl(rawUrl: String): Boolean {
    val trimmed = rawUrl.trim()
    if (trimmed.isBlank()) return false
    val lower = trimmed.lowercase(Locale.US)
    if (UNSAFE_SCHEMES.any { lower.startsWith(it) }) return false
    return lower.startsWith("http://") || lower.startsWith("https://")
  }

  fun detectPlatform(rawUrl: String): SocialPlatform {
    if (!isValidWebUrl(rawUrl)) return SocialPlatform.UNSUPPORTED

    val host = try {
      Uri.parse(rawUrl).host?.lowercase(Locale.US) ?: ""
    } catch (_: Exception) {
      ""
    }

    if (host.isBlank()) return SocialPlatform.UNSUPPORTED

    return when {
      // Wikimedia Commons
      host == "commons.wikimedia.org" ||
        host.endsWith(".wikimedia.org") ||
        host == "upload.wikimedia.org" -> SocialPlatform.WIKIMEDIA_COMMONS

      // Internet Archive
      host == "archive.org" || host.endsWith(".archive.org") -> SocialPlatform.INTERNET_ARCHIVE

      // Reddit
      host == "reddit.com" ||
        host.endsWith(".reddit.com") ||
        host == "redd.it" ||
        host == "v.redd.it" -> SocialPlatform.REDDIT_PUBLIC

      // SoundCloud
      host == "soundcloud.com" || host.endsWith(".soundcloud.com") -> SocialPlatform.SOUNDCLOUD_PUBLIC

      // YouTube (Restricted by Google Play Policy & ToS)
      host == "youtube.com" ||
        host.endsWith(".youtube.com") ||
        host == "youtu.be" -> SocialPlatform.YOUTUBE

      // TikTok (Restricted by ToS / Anti-bot)
      host == "tiktok.com" || host.endsWith(".tiktok.com") -> SocialPlatform.TIKTOK

      // Instagram (Restricted by ToS / Auth)
      host == "instagram.com" || host.endsWith(".instagram.com") -> SocialPlatform.INSTAGRAM

      // Facebook (Restricted by ToS / Auth)
      host == "facebook.com" ||
        host.endsWith(".facebook.com") ||
        host == "fb.watch" ||
        host == "fb.com" -> SocialPlatform.FACEBOOK

      // Twitter / X (Restricted by API policies)
      host == "twitter.com" ||
        host.endsWith(".twitter.com") ||
        host == "x.com" ||
        host.endsWith(".x.com") -> SocialPlatform.TWITTER_X

      // Direct media link
      isDirectMediaUrl(rawUrl) -> SocialPlatform.DIRECT_MEDIA

      else -> SocialPlatform.GENERIC_WEB
    }
  }

  fun isDirectMediaUrl(url: String): Boolean {
    val extension = extractExtension(url)
    return extension in DIRECT_MEDIA_EXTENSIONS
  }

  fun extractExtension(url: String): String {
    return try {
      val uri = Uri.parse(url)
      val path = uri.path ?: ""
      val lastSegment = path.substringAfterLast('/')
      val cleanSegment = lastSegment.substringBefore('?')
      if (cleanSegment.contains('.')) {
        cleanSegment.substringAfterLast('.').lowercase(Locale.US)
      } else {
        ""
      }
    } catch (_: Exception) {
      ""
    }
  }

  fun inferMediaTypeFromExtension(extension: String): SocialMediaType {
    return when (extension.lowercase(Locale.US)) {
      "mp4", "mkv", "webm", "avi", "mov", "m4v", "flv", "3gp" -> SocialMediaType.VIDEO
      "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus" -> SocialMediaType.AUDIO
      "jpg", "jpeg", "png", "webp", "gif", "svg" -> SocialMediaType.IMAGE
      "pdf", "epub", "doc", "docx" -> SocialMediaType.DOCUMENT
      else -> SocialMediaType.UNKNOWN
    }
  }

  fun extractTitleGuess(url: String): String {
    return try {
      val uri = Uri.parse(url)
      val lastSegment = uri.lastPathSegment ?: ""
      val decoded = Uri.decode(lastSegment)
      if (decoded.isNotBlank()) {
        decoded.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
          .ifBlank { "media_download" }
      } else {
        "media_download"
      }
    } catch (_: Exception) {
      "media_download"
    }
  }
}
