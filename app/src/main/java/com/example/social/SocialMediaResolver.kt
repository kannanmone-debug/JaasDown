package com.example.social

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

class SocialMediaResolver(
  private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(12, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()
) {

  private val userAgent = "Mozilla/5.0 (Linux; Android 14; JAAS-Download-Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

  suspend fun resolve(rawUrl: String): SocialResolutionResult = withContext(Dispatchers.IO) {
    val trimmed = rawUrl.trim()
    if (!SocialMediaDetector.isValidWebUrl(trimmed)) {
      return@withContext SocialResolutionResult.Error(
        platform = SocialPlatform.UNSUPPORTED,
        message = "Invalid or unsupported web URL scheme",
        originalUrl = trimmed
      )
    }

    val platform = SocialMediaDetector.detectPlatform(trimmed)

    when (platform) {
      SocialPlatform.YOUTUBE -> SocialResolutionResult.Restricted(
        platform = platform,
        message = SocialPlatform.YOUTUBE.policyStatement,
        originalUrl = trimmed
      )
      SocialPlatform.TIKTOK -> SocialResolutionResult.Restricted(
        platform = platform,
        message = SocialPlatform.TIKTOK.policyStatement,
        originalUrl = trimmed
      )
      SocialPlatform.INSTAGRAM -> SocialResolutionResult.Restricted(
        platform = platform,
        message = SocialPlatform.INSTAGRAM.policyStatement,
        originalUrl = trimmed
      )
      SocialPlatform.FACEBOOK -> SocialResolutionResult.Restricted(
        platform = platform,
        message = SocialPlatform.FACEBOOK.policyStatement,
        originalUrl = trimmed
      )
      SocialPlatform.TWITTER_X -> SocialResolutionResult.Restricted(
        platform = platform,
        message = SocialPlatform.TWITTER_X.policyStatement,
        originalUrl = trimmed
      )
      SocialPlatform.SOUNDCLOUD_PUBLIC -> resolveSoundCloud(trimmed)
      SocialPlatform.WIKIMEDIA_COMMONS -> resolveWikimedia(trimmed)
      SocialPlatform.INTERNET_ARCHIVE -> resolveInternetArchive(trimmed)
      SocialPlatform.REDDIT_PUBLIC -> resolveReddit(trimmed)
      SocialPlatform.DIRECT_MEDIA -> resolveDirectMedia(trimmed)
      SocialPlatform.GENERIC_WEB -> resolveGenericWeb(trimmed)
      SocialPlatform.UNSUPPORTED -> SocialResolutionResult.Error(
        platform = platform,
        message = "Unsupported URL or invalid protocol",
        originalUrl = trimmed
      )
    }
  }

  private fun resolveSoundCloud(url: String): SocialResolutionResult {
    try {
      val encoded = URLEncoder.encode(url, "UTF-8")
      val apiUrl = "https://soundcloud.com/oembed?format=json&url=$encoded"
      val request = Request.Builder()
        .url(apiUrl)
        .header("User-Agent", userAgent)
        .build()

      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          return SocialResolutionResult.Restricted(
            platform = SocialPlatform.SOUNDCLOUD_PUBLIC,
            message = "SoundCloud track metadata could not be fetched (${response.code}). Direct downloads are restricted.",
            originalUrl = url
          )
        }
        val bodyStr = response.body?.string() ?: ""
        val json = JSONObject(bodyStr)
        val title = json.optString("title", "SoundCloud Audio")
        val author = json.optString("author_name", "SoundCloud Creator")
        val thumbnail = json.optString("thumbnail_url").takeIf { it.isNotBlank() }

        return SocialResolutionResult.Restricted(
          platform = SocialPlatform.SOUNDCLOUD_PUBLIC,
          message = "Found: \"$title\" by $author. ${SocialPlatform.SOUNDCLOUD_PUBLIC.policyStatement}",
          originalUrl = url
        )
      }
    } catch (e: Exception) {
      return SocialResolutionResult.Restricted(
        platform = SocialPlatform.SOUNDCLOUD_PUBLIC,
        message = SocialPlatform.SOUNDCLOUD_PUBLIC.policyStatement,
        originalUrl = url
      )
    }
  }

  private fun resolveWikimedia(url: String): SocialResolutionResult {
    try {
      val uri = Uri.parse(url)
      val path = uri.path ?: ""

      // Direct upload link e.g. upload.wikimedia.org/.../File.webm
      if (uri.host?.contains("upload.wikimedia.org") == true) {
        return resolveDirectMedia(url, customPlatform = SocialPlatform.WIKIMEDIA_COMMONS)
      }

      // Commons File: page
      val fileTitle = when {
        path.contains("/wiki/File:") -> path.substringAfter("/wiki/")
        path.contains("/wiki/Image:") -> path.substringAfter("/wiki/")
        path.contains("File:") -> path.substringAfterLast('/')
        else -> null
      }

      if (fileTitle == null) {
        // Fall back to direct media inspection if it links directly to a file
        return resolveDirectMedia(url, customPlatform = SocialPlatform.WIKIMEDIA_COMMONS)
      }

      val encodedTitle = URLEncoder.encode(fileTitle, "UTF-8")
      val apiUrl = "https://commons.wikimedia.org/w/api.php?action=query&titles=$encodedTitle&prop=imageinfo&iiprop=url|size|mime|extmetadata|derivatives&format=json"

      val request = Request.Builder()
        .url(apiUrl)
        .header("User-Agent", userAgent)
        .build()

      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          return SocialResolutionResult.Error(
            platform = SocialPlatform.WIKIMEDIA_COMMONS,
            message = "Wikimedia API returned HTTP ${response.code}",
            originalUrl = url
          )
        }

        val jsonStr = response.body?.string() ?: ""
        val root = JSONObject(jsonStr)
        val query = root.optJSONObject("query") ?: return SocialResolutionResult.Error(
          platform = SocialPlatform.WIKIMEDIA_COMMONS,
          message = "No media info returned by Wikimedia",
          originalUrl = url
        )

        val pages = query.optJSONObject("pages") ?: return SocialResolutionResult.Error(
          platform = SocialPlatform.WIKIMEDIA_COMMONS,
          message = "Page not found on Wikimedia",
          originalUrl = url
        )

        val keys = pages.keys()
        if (!keys.hasNext()) {
          return SocialResolutionResult.Error(
            platform = SocialPlatform.WIKIMEDIA_COMMONS,
            message = "Empty Wikimedia page result",
            originalUrl = url
          )
        }

        val pageObj = pages.getJSONObject(keys.next())
        val title = pageObj.optString("title", fileTitle).replace("File:", "").replace('_', ' ')
        val imageInfoArray = pageObj.optJSONArray("imageinfo")

        if (imageInfoArray == null || imageInfoArray.length() == 0) {
          return SocialResolutionResult.Error(
            platform = SocialPlatform.WIKIMEDIA_COMMONS,
            message = "No downloadable media stream found for file",
            originalUrl = url
          )
        }

        val info = imageInfoArray.getJSONObject(0)
        val directUrl = info.optString("url")
        val sizeBytes = info.optLong("size", -1L)
        val mime = info.optString("mime", "video/mp4")
        val thumbUrl = info.optString("thumburl").takeIf { it.isNotBlank() }
        val ext = SocialMediaDetector.extractExtension(directUrl).ifBlank { "mp4" }
        val mediaType = SocialMediaDetector.inferMediaTypeFromExtension(ext)

        val formats = mutableListOf<SocialMediaFormat>()
        formats.add(
          SocialMediaFormat(
            id = "original",
            label = "Original Quality (${ext.uppercase(Locale.US)})",
            downloadUrl = directUrl,
            mediaType = mediaType,
            fileExtension = ext,
            fileSizeBytes = sizeBytes,
            mimeType = mime
          )
        )

        // Parse transcoded derivatives if available (e.g. webm / mp4 transcode)
        val derivatives = info.optJSONArray("derivatives")
        if (derivatives != null) {
          for (i in 0 until derivatives.length()) {
            val d = derivatives.optJSONObject(i) ?: continue
            val dUrl = d.optString("src")
            val dType = d.optString("type", mime)
            val dWidth = d.optInt("width", 0)
            val dExt = SocialMediaDetector.extractExtension(dUrl).ifBlank { ext }
            if (dUrl.isNotBlank()) {
              formats.add(
                SocialMediaFormat(
                  id = "transcode_$i",
                  label = if (dWidth > 0) "${dWidth}p (${dExt.uppercase(Locale.US)})" else "${dExt.uppercase(Locale.US)} Format",
                  downloadUrl = dUrl,
                  mediaType = mediaType,
                  resolution = if (dWidth > 0) "${dWidth}p" else null,
                  fileExtension = dExt,
                  fileSizeBytes = -1L,
                  mimeType = dType
                )
              )
            }
          }
        }

        val extMeta = info.optJSONObject("extmetadata")
        val author = extMeta?.optJSONObject("Artist")?.optString("value")?.replace(Regex("<[^>]*>"), "")

        return SocialResolutionResult.Success(
          SocialMediaMetadata(
            originalUrl = url,
            platform = SocialPlatform.WIKIMEDIA_COMMONS,
            title = title,
            author = author,
            thumbnailUrl = thumbUrl,
            mediaType = mediaType,
            isAuthorized = true,
            formats = formats
          )
        )
      }
    } catch (e: Exception) {
      return SocialResolutionResult.Error(
        platform = SocialPlatform.WIKIMEDIA_COMMONS,
        message = "Failed to parse Wikimedia media: ${e.message ?: "Network error"}",
        originalUrl = url
      )
    }
  }

  private fun resolveInternetArchive(url: String): SocialResolutionResult {
    try {
      val uri = Uri.parse(url)
      val path = uri.path ?: ""
      val identifier = when {
        path.startsWith("/details/") -> path.substringAfter("/details/").substringBefore('/')
        path.startsWith("/download/") -> path.substringAfter("/download/").substringBefore('/')
        else -> uri.lastPathSegment ?: ""
      }.trim()

      if (identifier.isBlank()) {
        return SocialResolutionResult.Error(
          platform = SocialPlatform.INTERNET_ARCHIVE,
          message = "Could not identify Internet Archive item ID",
          originalUrl = url
        )
      }

      val apiUrl = "https://archive.org/metadata/$identifier"
      val request = Request.Builder()
        .url(apiUrl)
        .header("User-Agent", userAgent)
        .build()

      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          return SocialResolutionResult.Error(
            platform = SocialPlatform.INTERNET_ARCHIVE,
            message = "Internet Archive metadata API returned HTTP ${response.code}",
            originalUrl = url
          )
        }

        val jsonStr = response.body?.string() ?: ""
        val root = JSONObject(jsonStr)
        val meta = root.optJSONObject("metadata") ?: return SocialResolutionResult.Error(
          platform = SocialPlatform.INTERNET_ARCHIVE,
          message = "No metadata found for item $identifier",
          originalUrl = url
        )

        val title = meta.optString("title", identifier)
        val creator = meta.optString("creator").takeIf { it.isNotBlank() }
        val description = meta.optString("description").takeIf { it.isNotBlank() }
        val thumbUrl = "https://archive.org/services/img/$identifier"

        val filesArray = root.optJSONArray("files")
        val formats = mutableListOf<SocialMediaFormat>()

        if (filesArray != null) {
          for (i in 0 until filesArray.length()) {
            val fileObj = filesArray.optJSONObject(i) ?: continue
            val fileName = fileObj.optString("name")
            val formatName = fileObj.optString("format", "")
            val size = fileObj.optLong("size", -1L)
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)

            // Filter for primary audio/video media files, skipping metadata XMLs, torrens, checksums
            val isMedia = ext in listOf("mp4", "mkv", "webm", "avi", "mov", "mp3", "ogg", "flac", "wav", "m4a")
            if (isMedia && fileName.isNotBlank()) {
              val dlUrl = "https://archive.org/download/$identifier/$fileName"
              val mediaType = SocialMediaDetector.inferMediaTypeFromExtension(ext)
              val label = if (formatName.isNotBlank()) "$formatName (${ext.uppercase(Locale.US)})" else "${ext.uppercase(Locale.US)} file"
              formats.add(
                SocialMediaFormat(
                  id = "ia_$i",
                  label = label,
                  downloadUrl = dlUrl,
                  mediaType = mediaType,
                  fileExtension = ext,
                  fileSizeBytes = size,
                  mimeType = if (mediaType == SocialMediaType.VIDEO) "video/$ext" else "audio/$ext"
                )
              )
            }
          }
        }

        if (formats.isEmpty()) {
          return SocialResolutionResult.Error(
            platform = SocialPlatform.INTERNET_ARCHIVE,
            message = "No direct public media formats found for item",
            originalUrl = url
          )
        }

        val overallType = if (formats.any { it.mediaType == SocialMediaType.VIDEO }) SocialMediaType.VIDEO else SocialMediaType.AUDIO

        return SocialResolutionResult.Success(
          SocialMediaMetadata(
            originalUrl = url,
            platform = SocialPlatform.INTERNET_ARCHIVE,
            title = title,
            author = creator,
            thumbnailUrl = thumbUrl,
            mediaType = overallType,
            description = description,
            isAuthorized = true,
            formats = formats
          )
        )
      }
    } catch (e: Exception) {
      return SocialResolutionResult.Error(
        platform = SocialPlatform.INTERNET_ARCHIVE,
        message = "Failed to load Internet Archive metadata: ${e.message ?: "Network error"}",
        originalUrl = url
      )
    }
  }

  private fun resolveReddit(url: String): SocialResolutionResult {
    try {
      // Strip query parameters and trailing slash, append .json
      val cleanUrl = url.substringBefore('?').removeSuffix("/")
      val jsonUrl = if (cleanUrl.endsWith(".json")) cleanUrl else "$cleanUrl.json"

      val request = Request.Builder()
        .url(jsonUrl)
        .header("User-Agent", "JAAS-Download-Pro/1.0 (Android Mobile App)")
        .build()

      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          return SocialResolutionResult.Error(
            platform = SocialPlatform.REDDIT_PUBLIC,
            message = "Reddit public API returned HTTP ${response.code}",
            originalUrl = url
          )
        }

        val bodyStr = response.body?.string() ?: ""
        // Reddit listing returns a JSON array where first element is post listing
        val array = org.json.JSONArray(bodyStr)
        if (array.length() == 0) {
          return SocialResolutionResult.Error(
            platform = SocialPlatform.REDDIT_PUBLIC,
            message = "No post data found",
            originalUrl = url
          )
        }

        val listing = array.getJSONObject(0)
        val data = listing.optJSONObject("data")
        val children = data?.optJSONArray("children")
        if (children == null || children.length() == 0) {
          return SocialResolutionResult.Error(
            platform = SocialPlatform.REDDIT_PUBLIC,
            message = "No post children found",
            originalUrl = url
          )
        }

        val post = children.getJSONObject(0).optJSONObject("data") ?: return SocialResolutionResult.Error(
          platform = SocialPlatform.REDDIT_PUBLIC,
          message = "Malformed post data",
          originalUrl = url
        )

        val title = post.optString("title", "Reddit Media")
        val author = post.optString("author").takeIf { it.isNotBlank() }
        val thumbnail = post.optString("thumbnail").takeIf { it.startsWith("http") }

        val secureMedia = post.optJSONObject("secure_media") ?: post.optJSONObject("media")
        val redditVideo = secureMedia?.optJSONObject("reddit_video")

        if (redditVideo != null) {
          val fallbackUrl = redditVideo.optString("fallback_url")
          val height = redditVideo.optInt("height", 720)
          val duration = redditVideo.optLong("duration", 0L).takeIf { it > 0 }

          if (fallbackUrl.isNotBlank()) {
            val format = SocialMediaFormat(
              id = "reddit_video",
              label = "${height}p MP4 Video",
              downloadUrl = fallbackUrl,
              mediaType = SocialMediaType.VIDEO,
              resolution = "${height}p",
              fileExtension = "mp4",
              fileSizeBytes = -1L,
              mimeType = "video/mp4"
            )
            return SocialResolutionResult.Success(
              SocialMediaMetadata(
                originalUrl = url,
                platform = SocialPlatform.REDDIT_PUBLIC,
                title = title,
                author = author,
                thumbnailUrl = thumbnail,
                durationSeconds = duration,
                mediaType = SocialMediaType.VIDEO,
                isAuthorized = true,
                formats = listOf(format)
              )
            )
          }
        }

        // Check if direct media url
        val postUrl = post.optString("url")
        if (postUrl.isNotBlank() && SocialMediaDetector.isDirectMediaUrl(postUrl)) {
          return resolveDirectMedia(postUrl, customPlatform = SocialPlatform.REDDIT_PUBLIC, customTitle = title)
        }

        return SocialResolutionResult.Error(
          platform = SocialPlatform.REDDIT_PUBLIC,
          message = "No direct video or audio stream found in this Reddit post",
          originalUrl = url
        )
      }
    } catch (e: Exception) {
      return SocialResolutionResult.Error(
        platform = SocialPlatform.REDDIT_PUBLIC,
        message = "Could not resolve Reddit post: ${e.message ?: "Unknown error"}",
        originalUrl = url
      )
    }
  }

  private fun resolveDirectMedia(
    url: String,
    customPlatform: SocialPlatform = SocialPlatform.DIRECT_MEDIA,
    customTitle: String? = null
  ): SocialResolutionResult {
    val title = customTitle?.takeIf { it.isNotBlank() } ?: SocialMediaDetector.extractTitleGuess(url)
    val ext = SocialMediaDetector.extractExtension(url).ifBlank { "mp4" }
    val mediaType = SocialMediaDetector.inferMediaTypeFromExtension(ext)

    var sizeBytes = -1L
    var mime = if (mediaType == SocialMediaType.VIDEO) "video/$ext" else "audio/$ext"

    try {
      val req = Request.Builder()
        .url(url)
        .head()
        .header("User-Agent", userAgent)
        .build()

      client.newCall(req).execute().use { res ->
        if (res.isSuccessful) {
          sizeBytes = res.header("Content-Length")?.toLongOrNull() ?: -1L
          val ct = res.header("Content-Type")
          if (!ct.isNullOrBlank()) mime = ct.substringBefore(';')
        }
      }
    } catch (_: Exception) {
      // Continue with best-effort values
    }

    val format = SocialMediaFormat(
      id = "direct_original",
      label = "Direct Stream (${ext.uppercase(Locale.US)})",
      downloadUrl = url,
      mediaType = mediaType,
      fileExtension = ext,
      fileSizeBytes = sizeBytes,
      mimeType = mime
    )

    return SocialResolutionResult.Success(
      SocialMediaMetadata(
        originalUrl = url,
        platform = customPlatform,
        title = title,
        mediaType = mediaType,
        isAuthorized = true,
        formats = listOf(format)
      )
    )
  }

  private fun resolveGenericWeb(url: String): SocialResolutionResult {
    if (SocialMediaDetector.isDirectMediaUrl(url)) {
      return resolveDirectMedia(url)
    }

    return SocialResolutionResult.Error(
      platform = SocialPlatform.GENERIC_WEB,
      message = "This link appears to be a web page rather than a direct public media stream. You can open it in the built-in Browser to locate downloadable files.",
      originalUrl = url
    )
  }
}
