package com.example.torrent

import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.TorrentInfo
import java.io.File
import java.util.Locale

data class ParsedTorrentFile(
  val fileIndex: Int,
  val relativePath: String,
  val sizeBytes: Long
)

data class ParsedTorrentInfo(
  val infoHash: String,
  val name: String,
  val totalSize: Long,
  val numPieces: Int,
  val pieceLength: Int,
  val files: List<ParsedTorrentFile>
)

data class ParsedMagnetInfo(
  val uri: String,
  val infoHash: String,
  val displayName: String
)

object TorrentSecurityUtils {

  const val MAX_TORRENT_FILE_BYTES = 16 * 1024 * 1024 // 16 MB upper bound

  fun isMagnetUri(input: String): Boolean {
    val trimmed = input.trim()
    if (!trimmed.startsWith("magnet:?", ignoreCase = true)) return false
    return parseMagnetUri(trimmed) != null
  }

  fun parseMagnetUri(rawUri: String): ParsedMagnetInfo? {
    val trimmed = rawUri.trim()
    if (!trimmed.startsWith("magnet:?", ignoreCase = true)) return null
    return try {
      val params = AddTorrentParams.parseMagnetUri(trimmed)
      val bestHash = params.infoHashes.best.toHex().lowercase(Locale.ROOT)
      val cleanHash = if (bestHash.isNotBlank() && !bestHash.all { it == '0' }) {
        bestHash
      } else {
        extractInfoHashFromMagnetString(trimmed).orEmpty()
      }
      if (cleanHash.isBlank()) return null
      val dn = params.name.takeIf { it.isNotBlank() } ?: "Torrent_${cleanHash.take(8)}"
      ParsedMagnetInfo(
        uri = trimmed,
        infoHash = cleanHash,
        displayName = sanitizeLeafName(dn)
      )
    } catch (_: Throwable) {
      val hash = extractInfoHashFromMagnetString(trimmed) ?: return null
      val dn = extractDisplayNameFromMagnet(trimmed) ?: "Torrent_${hash.take(8)}"
      ParsedMagnetInfo(
        uri = trimmed,
        infoHash = hash,
        displayName = sanitizeLeafName(dn)
      )
    }
  }

  private fun extractInfoHashFromMagnetString(uri: String): String? {
    val hexMatch = Regex("""(?:^|[?&])xt=urn:btih:([0-9a-fA-F]{40})(?:&|$)""").find(uri)
    if (hexMatch != null) return hexMatch.groupValues[1].lowercase(Locale.ROOT)

    val b32Match = Regex("""(?:^|[?&])xt=urn:btih:([A-Za-z2-7]{32})(?:&|$)""").find(uri)
    if (b32Match != null) return decodeBase32ToHex(b32Match.groupValues[1])

    val v2Match = Regex("""(?:^|[?&])xt=urn:btmh:1220([0-9a-fA-F]{64})(?:&|$)""").find(uri)
    if (v2Match != null) return v2Match.groupValues[1].lowercase(Locale.ROOT).take(40)
    return null
  }

  private fun extractDisplayNameFromMagnet(uri: String): String? {
    val match = Regex("""(?:^|[?&])dn=([^&]+)""").find(uri) ?: return null
    return try {
      java.net.URLDecoder.decode(match.groupValues[1], "UTF-8").takeIf { it.isNotBlank() }
    } catch (_: Exception) {
      match.groupValues[1]
    }
  }

  private fun decodeBase32ToHex(base32: String): String? {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    var buffer = 0
    var bitsLeft = 0
    val out = ArrayList<Byte>(20)
    for (ch in base32.uppercase(Locale.ROOT)) {
      val value = alphabet.indexOf(ch)
      if (value < 0) return null
      buffer = (buffer shl 5) or value
      bitsLeft += 5
      if (bitsLeft >= 8) {
        out.add(((buffer shr (bitsLeft - 8)) and 0xFF).toByte())
        bitsLeft -= 8
      }
    }
    return out.joinToString("") { "%02x".format(it) }.takeIf { it.length == 40 }
  }

  fun parseTorrentBytes(bytes: ByteArray): ParsedTorrentInfo? {
    if (bytes.isEmpty() || bytes.size > MAX_TORRENT_FILE_BYTES) return null
    return try {
      val ti = TorrentInfo.bdecode(bytes)
      if (!ti.isValid) return null
      val fs = ti.files()
      val files = (0 until fs.numFiles()).map { idx ->
        ParsedTorrentFile(
          fileIndex = idx,
          relativePath = sanitizeRelativeTorrentPath(fs.filePath(idx)),
          sizeBytes = fs.fileSize(idx).coerceAtLeast(0L)
        )
      }
      val rawHash = ti.infoHash().toHex().lowercase(Locale.ROOT)
      val hash = if (rawHash.isNotBlank() && !rawHash.all { it == '0' }) {
        rawHash
      } else {
        ti.infoHashes().best.toHex().lowercase(Locale.ROOT)
      }
      ParsedTorrentInfo(
        infoHash = hash,
        name = sanitizeLeafName(ti.name().ifBlank { "Torrent_${hash.take(8)}" }),
        totalSize = ti.totalSize().coerceAtLeast(0L),
        numPieces = ti.numPieces(),
        pieceLength = ti.pieceLength(),
        files = files
      )
    } catch (_: Throwable) {
      null
    }
  }

  /**
   * Sanitizes a relative path inside a torrent so directory traversal (`..`),
   * Windows drive prefixes, backslashes, or leading slashes cannot escape the download root.
   */
  fun sanitizeRelativeTorrentPath(rawPath: String): String {
    val normalized = rawPath.replace('\\', '/')
    val safeSegments = normalized.split('/')
      .map { it.trim() }
      .filter { it.isNotEmpty() && it != "." && it != ".." }
      .map { segment ->
        segment.replace(Regex("[^a-zA-Z0-9._\\- ()]"), "_")
          .trimStart('.')
          .ifBlank { "file" }
      }
    return if (safeSegments.isEmpty()) "torrent_file" else safeSegments.joinToString("/")
  }

  fun sanitizeLeafName(rawName: String): String {
    val leaf = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
    val cleaned = leaf.replace(Regex("[^a-zA-Z0-9._\\- ()]"), "_").trim()
    return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "torrent_download" else cleaned
  }

  fun hasUnsafePathTraversal(rawPath: String): Boolean {
    val normalized = rawPath.replace('\\', '/')
    if (normalized.startsWith('/')) return true
    if (Regex("^[A-Za-z]:").containsMatchIn(normalized)) return true
    return normalized.split('/').any { it.trim() == ".." }
  }

  /**
   * Verifies that resolving [relativePath] under [rootDir] stays strictly inside [rootDir].
   */
  fun isWithinDirectory(rootDir: File, relativePath: String): Boolean {
    val rootCanonical = rootDir.canonicalFile
    val candidate = File(rootCanonical, sanitizeRelativeTorrentPath(relativePath)).canonicalFile
    return candidate == rootCanonical || candidate.path.startsWith(rootCanonical.path + File.separator)
  }
}
