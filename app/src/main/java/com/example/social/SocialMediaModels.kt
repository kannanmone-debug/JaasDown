package com.example.social

import java.util.UUID

enum class SocialMediaType {
  VIDEO,
  AUDIO,
  IMAGE,
  DOCUMENT,
  UNKNOWN
}

data class SocialMediaFormat(
  val id: String,
  val label: String,
  val downloadUrl: String,
  val mediaType: SocialMediaType,
  val resolution: String? = null,
  val fileExtension: String = "mp4",
  val fileSizeBytes: Long = -1L,
  val mimeType: String = "video/mp4"
)

data class SocialMediaMetadata(
  val originalUrl: String,
  val platform: SocialPlatform,
  val title: String,
  val author: String? = null,
  val thumbnailUrl: String? = null,
  val durationSeconds: Long? = null,
  val mediaType: SocialMediaType = SocialMediaType.VIDEO,
  val isAuthorized: Boolean = true,
  val restrictionNotice: String? = null,
  val formats: List<SocialMediaFormat> = emptyList(),
  val description: String? = null
)

sealed class SocialResolutionResult {
  data class Success(val metadata: SocialMediaMetadata) : SocialResolutionResult()
  data class Restricted(
    val platform: SocialPlatform,
    val message: String,
    val originalUrl: String
  ) : SocialResolutionResult()
  data class Error(
    val platform: SocialPlatform,
    val message: String,
    val originalUrl: String
  ) : SocialResolutionResult()
}

enum class BatchItemStatus {
  PENDING,
  RESOLVING,
  READY,
  RESTRICTED,
  ERROR
}

data class BatchSocialItem(
  val id: String = UUID.randomUUID().toString(),
  val url: String,
  val status: BatchItemStatus = BatchItemStatus.PENDING,
  val result: SocialResolutionResult? = null,
  val selected: Boolean = true,
  val isDuplicate: Boolean = false,
  val selectedFormatIndex: Int = 0
) {
  val platform: SocialPlatform
    get() = when (result) {
      is SocialResolutionResult.Success -> result.metadata.platform
      is SocialResolutionResult.Restricted -> result.platform
      is SocialResolutionResult.Error -> result.platform
      null -> SocialMediaDetector.detectPlatform(url)
    }

  val displayTitle: String
    get() = when (result) {
      is SocialResolutionResult.Success -> result.metadata.title
      is SocialResolutionResult.Restricted -> "Restricted: ${result.platform.displayName}"
      is SocialResolutionResult.Error -> "Error: ${result.message}"
      null -> url
    }
}
