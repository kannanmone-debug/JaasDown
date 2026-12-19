package com.example.social

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

enum class SocialPlatform(
  val displayName: String,
  val isDirectDownloadAuthorized: Boolean,
  val policyStatement: String,
  val badgeLabel: String
) {
  WIKIMEDIA_COMMONS(
    displayName = "Wikimedia Commons",
    isDirectDownloadAuthorized = true,
    policyStatement = "Public domain and Creative Commons educational media via Wikimedia Public API.",
    badgeLabel = "Wikimedia"
  ),
  INTERNET_ARCHIVE(
    displayName = "Internet Archive",
    isDirectDownloadAuthorized = true,
    policyStatement = "Open-access public cultural media via Internet Archive Public Metadata API.",
    badgeLabel = "Archive.org"
  ),
  REDDIT_PUBLIC(
    displayName = "Reddit Public Media",
    isDirectDownloadAuthorized = true,
    policyStatement = "Publicly accessible Reddit post media streams.",
    badgeLabel = "Reddit"
  ),
  SOUNDCLOUD_PUBLIC(
    displayName = "SoundCloud",
    isDirectDownloadAuthorized = false,
    policyStatement = "SoundCloud streams require official player playback. Direct downloads are not authorized by the platform.",
    badgeLabel = "SoundCloud"
  ),
  DIRECT_MEDIA(
    displayName = "Direct Media",
    isDirectDownloadAuthorized = true,
    policyStatement = "Direct web-accessible media stream.",
    badgeLabel = "Direct"
  ),
  YOUTUBE(
    displayName = "YouTube",
    isDirectDownloadAuthorized = false,
    policyStatement = "YouTube downloading is strictly prohibited by Google Play Developer Policy and YouTube Terms of Service. Open the link in your browser to view.",
    badgeLabel = "YouTube"
  ),
  TIKTOK(
    displayName = "TikTok",
    isDirectDownloadAuthorized = false,
    policyStatement = "TikTok prohibits unauthorized automated media scraping. Open the link in your browser to view.",
    badgeLabel = "TikTok"
  ),
  INSTAGRAM(
    displayName = "Instagram",
    isDirectDownloadAuthorized = false,
    policyStatement = "Instagram content requires authentication and prohibits unauthorized scraping. Open the link in your browser to view.",
    badgeLabel = "Instagram"
  ),
  FACEBOOK(
    displayName = "Facebook",
    isDirectDownloadAuthorized = false,
    policyStatement = "Facebook content requires account authorization and prohibits automated downloading. Open the link in your browser to view.",
    badgeLabel = "Facebook"
  ),
  TWITTER_X(
    displayName = "X (Twitter)",
    isDirectDownloadAuthorized = false,
    policyStatement = "X (Twitter) restricts public media extraction and requires authenticated API tokens. Open the link in your browser to view.",
    badgeLabel = "X"
  ),
  GENERIC_WEB(
    displayName = "Web URL",
    isDirectDownloadAuthorized = true,
    policyStatement = "Public web resource.",
    badgeLabel = "Web"
  ),
  UNSUPPORTED(
    displayName = "Unsupported",
    isDirectDownloadAuthorized = false,
    policyStatement = "Invalid, unsupported, or unsafe URL scheme.",
    badgeLabel = "Unsupported"
  );

  val icon: ImageVector
    get() = when (this) {
      WIKIMEDIA_COMMONS -> Icons.Default.Public
      INTERNET_ARCHIVE -> Icons.Default.AccountBalance
      REDDIT_PUBLIC -> Icons.Default.Forum
      SOUNDCLOUD_PUBLIC -> Icons.Default.Audiotrack
      DIRECT_MEDIA -> Icons.Default.VideoLibrary
      YOUTUBE -> Icons.Default.OndemandVideo
      TIKTOK -> Icons.Default.Movie
      INSTAGRAM -> Icons.Default.CameraAlt
      FACEBOOK -> Icons.Default.Groups
      TWITTER_X -> Icons.Default.Tag
      GENERIC_WEB -> Icons.Default.Language
      UNSUPPORTED -> Icons.Default.LinkOff
    }
}
