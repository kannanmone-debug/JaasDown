package com.example.ui.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.LruCache
import com.example.data.settings.SuggestedAccentColors
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Safely copies Android Photo Picker images into app-private storage so custom
 * backgrounds survive app restarts without requesting broad storage permissions.
 */
object BackgroundImageManager {
  private const val TAG = "BackgroundImageManager"
  private const val BACKGROUNDS_DIR = "backgrounds"
  private const val FILE_PREFIX = "custom_bg_"
  private const val TEMP_PREFIX = "import_tmp_"
  private const val MAX_STORAGE_DIMENSION_PX = 1920
  private const val DEFAULT_DISPLAY_MAX_PX = 1440
  private const val SOFTWARE_BLUR_MAX_PX = 420

  // Small in-memory cache strictly for UI display bitmaps (never recycled by callers).
  private val displayCache = object : LruCache<String, Bitmap>(2) {}

  private fun backgroundsDirectory(context: Context): File {
    val appCtx = context.applicationContext ?: context
    return File(appCtx.filesDir, BACKGROUNDS_DIR).apply { mkdirs() }
  }

  /**
   * Copies a picked image URI into app-private storage using a single stream read
   * (avoiding double openInputStream failures on Photo Picker / cloud URIs),
   * normalizes EXIF orientation, supports HEIC/AVIF via ImageDecoder on API 28+,
   * and writes the final JPEG atomically.
   */
  fun copyPickerImageToAppStorage(context: Context, sourceUri: Uri): String? {
    val appCtx = context.applicationContext ?: context
    val bgDir = backgroundsDirectory(appCtx)
    val uniqueSuffix = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
    val tempSource = File(bgDir, "${TEMP_PREFIX}${uniqueSuffix}.bin")
    val stagingOut = File(bgDir, "${FILE_PREFIX}${uniqueSuffix}.tmp")
    val finalOut = File(bgDir, "${FILE_PREFIX}${uniqueSuffix}.jpg")

    return try {
      val copiedBytes = appCtx.contentResolver.openInputStream(sourceUri)?.use { input ->
        FileOutputStream(tempSource).use { output ->
          val total = input.copyTo(output)
          output.flush()
          total
        }
      } ?: run {
        Log.e(TAG, "openInputStream returned null for URI: $sourceUri")
        return null
      }

      if (copiedBytes <= 0L || !tempSource.exists() || tempSource.length() <= 0L) {
        Log.e(TAG, "Copied image stream was empty for URI: $sourceUri")
        return null
      }

      val decoded = decodeNormalizedFile(tempSource, MAX_STORAGE_DIMENSION_PX) ?: run {
        Log.e(TAG, "Failed to decode copied image file from URI: $sourceUri")
        return null
      }

      val scaled = scaleDownIfNeeded(decoded, MAX_STORAGE_DIMENSION_PX)
      try {
        FileOutputStream(stagingOut).use { fos ->
          if (!scaled.compress(Bitmap.CompressFormat.JPEG, 90, fos)) {
            Log.e(TAG, "JPEG compression returned false for URI: $sourceUri")
            return null
          }
          fos.flush()
        }
      } finally {
        if (scaled !== decoded && !scaled.isRecycled) scaled.recycle()
        if (!decoded.isRecycled) decoded.recycle()
      }

      if (!stagingOut.exists() || stagingOut.length() <= 0L) {
        Log.e(TAG, "Staged output image was empty for URI: $sourceUri")
        return null
      }

      val moved = stagingOut.renameTo(finalOut)
      if (!moved) {
        stagingOut.copyTo(finalOut, overwrite = true)
        stagingOut.delete()
      }

      if (finalOut.exists() && finalOut.length() > 0L) {
        finalOut.absolutePath
      } else {
        Log.e(TAG, "Final output image missing after move for URI: $sourceUri")
        null
      }
    } catch (t: Throwable) {
      Log.e(TAG, "Error importing background image from URI: $sourceUri", t)
      stagingOut.delete()
      finalOut.delete()
      null
    } finally {
      tempSource.delete()
      if (stagingOut.exists()) stagingOut.delete()
    }
  }

  private fun decodeNormalizedFile(file: File, maxDimensionPx: Int): Bitmap? {
    // Try BitmapFactory first (fast, universal, works cleanly in Robolectric and API 24+).
    val factoryBitmap = try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.absolutePath, bounds)
      if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        val opts = BitmapFactory.Options().apply {
          inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
          inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts)
        if (raw != null) {
          applyExifOrientationIfNeeded(file, raw)
        } else {
          null
        }
      } else {
        null
      }
    } catch (t: Throwable) {
      Log.w(TAG, "BitmapFactory decode failed for ${file.name}, trying fallback", t)
      null
    }
    if (factoryBitmap != null) return factoryBitmap

    // Fallback to ImageDecoder on API 28+ (supports HEIC/HEIF/AVIF and applies EXIF automatically).
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      return try {
        val source = ImageDecoder.createSource(file)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
          decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
          val w = info.size.width
          val h = info.size.height
          val largest = max(w, h)
          if (largest > maxDimensionPx && largest > 0) {
            val ratio = maxDimensionPx.toFloat() / largest.toFloat()
            decoder.setTargetSize(
              (w * ratio).roundToInt().coerceAtLeast(1),
              (h * ratio).roundToInt().coerceAtLeast(1)
            )
          }
        }
      } catch (t: Throwable) {
        Log.e(TAG, "ImageDecoder decode failed for ${file.name}", t)
        null
      }
    }
    return null
  }

  private fun applyExifOrientationIfNeeded(file: File, bitmap: Bitmap): Bitmap {
    return try {
      val exif = ExifInterface(file.absolutePath)
      val orientation = exif.getAttributeInt(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.ORIENTATION_NORMAL
      )
      val matrix = Matrix()
      when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
          matrix.postRotate(90f)
          matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
          matrix.postRotate(270f)
          matrix.postScale(-1f, 1f)
        }
        else -> return bitmap
      }
      val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
      if (transformed !== bitmap && !bitmap.isRecycled) {
        bitmap.recycle()
      }
      transformed
    } catch (_: Throwable) {
      bitmap
    }
  }

  fun resolveValidImageFile(path: String?): File? {
    if (path.isNullOrBlank()) return null
    return try {
      val file = File(path.trim())
      if (file.exists() && file.isFile && file.canRead() && file.length() > 0L) file else null
    } catch (_: Throwable) {
      null
    }
  }

  fun fileSignature(path: String?): String {
    val file = resolveValidImageFile(path) ?: return ""
    return try {
      "${file.canonicalPath}|${file.length()}|${file.lastModified()}"
    } catch (_: Throwable) {
      "${file.absolutePath}|${file.length()}|${file.lastModified()}"
    }
  }

  fun getImageDimensions(path: String?): Pair<Int, Int>? {
    val file = resolveValidImageFile(path) ?: return null
    return try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.absolutePath, bounds)
      if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        bounds.outWidth to bounds.outHeight
      } else {
        null
      }
    } catch (_: Throwable) {
      null
    }
  }

  fun getCachedDisplayBitmap(
    signature: String,
    maxDimensionPx: Int = DEFAULT_DISPLAY_MAX_PX,
    softwareBlurRadius: Int = 0
  ): Bitmap? {
    if (signature.isBlank()) return null
    val key = "$signature|$maxDimensionPx|$softwareBlurRadius"
    val cached = displayCache.get(key)
    return if (cached != null && !cached.isRecycled) cached else null
  }

  /**
   * Decodes and caches a bitmap strictly for UI display (do NOT call recycle() on the result).
   * Supports optional fast software blur for Android API 24–30 where RenderEffect blur is unavailable.
   */
  fun decodeDisplayBitmap(
    path: String?,
    maxDimensionPx: Int = DEFAULT_DISPLAY_MAX_PX,
    softwareBlurRadius: Int = 0
  ): Bitmap? {
    val file = resolveValidImageFile(path) ?: return null
    val sig = fileSignature(file.absolutePath)
    if (sig.isBlank()) return null
    val safeBlur = softwareBlurRadius.coerceIn(0, 25)
    val key = "$sig|$maxDimensionPx|$safeBlur"
    displayCache.get(key)?.let { cached ->
      if (!cached.isRecycled) return cached
    }

    val decoded = if (safeBlur > 0) {
      val smallBase = decodeScaledBitmap(file.absolutePath, SOFTWARE_BLUR_MAX_PX) ?: return null
      val blurred = fastBoxBlur(smallBase, radius = safeBlur)
      if (blurred !== smallBase && !smallBase.isRecycled) {
        smallBase.recycle()
      }
      blurred
    } else {
      decodeScaledBitmap(file.absolutePath, maxDimensionPx)
    } ?: return null

    displayCache.put(key, decoded)
    return decoded
  }

  fun decodeScaledBitmap(path: String?, maxDimensionPx: Int = DEFAULT_DISPLAY_MAX_PX): Bitmap? {
    val file = resolveValidImageFile(path) ?: return null
    return decodeNormalizedFile(file, maxDimensionPx)
  }

  /**
   * Lightweight 2-pass separable box blur on ARGB_8888 bitmap for pre-API-31 background blur.
   */
  private fun fastBoxBlur(source: Bitmap, radius: Int): Bitmap {
    val clampedRadius = radius.coerceIn(1, 20)
    val w = source.width
    val h = source.height
    if (w <= 2 || h <= 2) return source
    val pixels = IntArray(w * h)
    val temp = IntArray(w * h)
    source.getPixels(pixels, 0, w, 0, 0, w, h)

    repeat(2) {
      // Horizontal pass
      for (y in 0 until h) {
        val rowOffset = y * w
        var rSum = 0
        var gSum = 0
        var bSum = 0
        val div = clampedRadius * 2 + 1
        for (k in -clampedRadius..clampedRadius) {
          val cx = k.coerceIn(0, w - 1)
          val p = pixels[rowOffset + cx]
          rSum += (p shr 16) and 0xFF
          gSum += (p shr 8) and 0xFF
          bSum += p and 0xFF
        }
        for (x in 0 until w) {
          temp[rowOffset + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
          val removeX = (x - clampedRadius).coerceIn(0, w - 1)
          val addX = (x + clampedRadius + 1).coerceIn(0, w - 1)
          val pRemove = pixels[rowOffset + removeX]
          val pAdd = pixels[rowOffset + addX]
          rSum += ((pAdd shr 16) and 0xFF) - ((pRemove shr 16) and 0xFF)
          gSum += ((pAdd shr 8) and 0xFF) - ((pRemove shr 8) and 0xFF)
          bSum += (pAdd and 0xFF) - (pRemove and 0xFF)
        }
      }
      // Vertical pass
      for (x in 0 until w) {
        var rSum = 0
        var gSum = 0
        var bSum = 0
        val div = clampedRadius * 2 + 1
        for (k in -clampedRadius..clampedRadius) {
          val cy = k.coerceIn(0, h - 1)
          val p = temp[cy * w + x]
          rSum += (p shr 16) and 0xFF
          gSum += (p shr 8) and 0xFF
          bSum += p and 0xFF
        }
        for (y in 0 until h) {
          pixels[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
          val removeY = (y - clampedRadius).coerceIn(0, h - 1)
          val addY = (y + clampedRadius + 1).coerceIn(0, h - 1)
          val pRemove = temp[removeY * w + x]
          val pAdd = temp[addY * w + x]
          rSum += ((pAdd shr 16) and 0xFF) - ((pRemove shr 16) and 0xFF)
          gSum += ((pAdd shr 8) and 0xFF) - ((pRemove shr 8) and 0xFF)
          bSum += (pAdd and 0xFF) - (pRemove and 0xFF)
        }
      }
    }

    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
  }

  fun deleteImageFileSafely(path: String?) {
    if (path.isNullOrBlank()) return
    try {
      val file = File(path.trim())
      if (file.exists() && file.isFile && file.name.startsWith(FILE_PREFIX)) {
        file.delete()
        evictPathFromCache(file.absolutePath)
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Failed to delete image file: $path", t)
    }
  }

  private fun evictPathFromCache(path: String) {
    val snapshot = displayCache.snapshot()
    val canonical = try { File(path).canonicalPath } catch (_: Throwable) { path }
    snapshot.keys.forEach { key ->
      if (key.startsWith("$canonical|") || key.startsWith("$path|")) {
        displayCache.remove(key)
      }
    }
  }

  fun pruneUnusedBackgrounds(context: Context, keepPath: String?) {
    try {
      val appCtx = context.applicationContext ?: context
      val dir = File(appCtx.filesDir, BACKGROUNDS_DIR)
      if (!dir.exists() || !dir.isDirectory) return
      val keepCanonical = keepPath?.takeIf { it.isNotBlank() }?.let { File(it).canonicalPath }
      dir.listFiles()?.forEach { file ->
        val isManaged = file.isFile && (file.name.startsWith(FILE_PREFIX) || file.name.startsWith(TEMP_PREFIX))
        if (isManaged) {
          val matchesKeep = keepCanonical != null && file.canonicalPath == keepCanonical
          if (!matchesKeep) {
            file.delete()
            evictPathFromCache(file.absolutePath)
          }
        }
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Failed to prune unused backgrounds", t)
    }
  }

  /**
   * Extracts dominant vibrant primary, secondary, and average background HEX colors
   * from an image file using lightweight HSV hue-bucket quantization.
   */
  fun extractDominantColors(path: String?): SuggestedAccentColors? {
    val bitmap = decodeScaledBitmap(path, maxDimensionPx = 96) ?: return null
    return try {
      extractDominantColorsFromBitmap(bitmap)
    } finally {
      bitmap.recycle()
    }
  }

  fun extractDominantColorsFromBitmap(bitmap: Bitmap): SuggestedAccentColors {
    val w = bitmap.width.coerceAtLeast(1)
    val h = bitmap.height.coerceAtLeast(1)
    val bucketWeight = FloatArray(12)
    val bucketR = FloatArray(12)
    val bucketG = FloatArray(12)
    val bucketB = FloatArray(12)
    val hsv = FloatArray(3)

    var avgR = 0.0
    var avgG = 0.0
    var avgB = 0.0
    var totalPixels = 0

    val stepX = max(1, w / 48)
    val stepY = max(1, h / 48)
    var y = 0
    while (y < h) {
      var x = 0
      while (x < w) {
        val px = bitmap.getPixel(x, y)
        val r = AndroidColor.red(px)
        val g = AndroidColor.green(px)
        val b = AndroidColor.blue(px)
        avgR += r
        avgG += g
        avgB += b
        totalPixels++

        AndroidColor.RGBToHSV(r, g, b, hsv)
        val sat = hsv[1]
        val value = hsv[2]
        if (sat > 0.16f && value in 0.15f..0.96f) {
          val bucket = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
          val vibrancyScore = sat * (1f - abs(value - 0.58f))
          val weight = vibrancyScore.coerceAtLeast(0.05f)
          bucketWeight[bucket] += weight
          bucketR[bucket] += r * weight
          bucketG[bucket] += g * weight
          bucketB[bucket] += b * weight
        }
        x += stepX
      }
      y += stepY
    }

    val safeCount = max(1, totalPixels)
    val bgR = (avgR / safeCount).roundToInt().coerceIn(0, 255)
    val bgG = (avgG / safeCount).roundToInt().coerceIn(0, 255)
    val bgB = (avgB / safeCount).roundToInt().coerceIn(0, 255)
    // Darken slightly so glass surfaces stay rich and legible over the suggested background
    val bgHex = toHex(
      (bgR * 0.25f).roundToInt().coerceIn(0, 255),
      (bgG * 0.25f).roundToInt().coerceIn(0, 255),
      (bgB * 0.25f).roundToInt().coerceIn(0, 255)
    )

    val rankedBuckets = (0 until 12)
      .filter { bucketWeight[it] > 0f }
      .sortedByDescending { bucketWeight[it] }

    if (rankedBuckets.isEmpty()) {
      return SuggestedAccentColors(
        primaryHex = "#9D4EDD",
        secondaryHex = "#4B0082",
        backgroundHex = bgHex
      )
    }

    val primaryIdx = rankedBuckets.first()
    val primaryHex = averageBucketHex(primaryIdx, bucketWeight, bucketR, bucketG, bucketB, boostSaturation = true)

    val secondaryIdx = rankedBuckets.firstOrNull { idx ->
      val dist = abs(idx - primaryIdx)
      minOf(dist, 12 - dist) >= 2
    } ?: rankedBuckets.getOrNull(1)

    val secondaryHex = if (secondaryIdx != null) {
      averageBucketHex(secondaryIdx, bucketWeight, bucketR, bucketG, bucketB, boostSaturation = true)
    } else {
      shiftHueHex(primaryHex, 42f)
    }

    return SuggestedAccentColors(
      primaryHex = primaryHex,
      secondaryHex = secondaryHex,
      backgroundHex = bgHex
    )
  }

  private fun averageBucketHex(
    idx: Int,
    weights: FloatArray,
    rs: FloatArray,
    gs: FloatArray,
    bs: FloatArray,
    boostSaturation: Boolean
  ): String {
    val w = weights[idx].coerceAtLeast(1e-4f)
    val r = (rs[idx] / w).roundToInt().coerceIn(0, 255)
    val g = (gs[idx] / w).roundToInt().coerceIn(0, 255)
    val b = (bs[idx] / w).roundToInt().coerceIn(0, 255)
    if (!boostSaturation) return toHex(r, g, b)

    val hsv = FloatArray(3)
    AndroidColor.RGBToHSV(r, g, b, hsv)
    hsv[1] = hsv[1].coerceIn(0.45f, 0.90f)
    hsv[2] = hsv[2].coerceIn(0.48f, 0.94f)
    val rgb = AndroidColor.HSVToColor(hsv)
    return String.format(Locale.US, "#%06X", 0xFFFFFF and rgb)
  }

  private fun shiftHueHex(hex: String, deltaDeg: Float): String {
    val color = AndroidColor.parseColor(hex)
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(color, hsv)
    hsv[0] = (hsv[0] + deltaDeg + 360f) % 360f
    return String.format(Locale.US, "#%06X", 0xFFFFFF and AndroidColor.HSVToColor(hsv))
  }

  private fun toHex(r: Int, g: Int, b: Int): String {
    return String.format(Locale.US, "#%02X%02X%02X", r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
  }

  private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
    var sample = 1
    var w = width
    var h = height
    while (w > maxDim * 2 || h > maxDim * 2) {
      sample *= 2
      w /= 2
      h /= 2
    }
    return sample.coerceAtLeast(1)
  }

  private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
    val largest = max(bitmap.width, bitmap.height)
    if (largest <= maxDim) return bitmap
    val ratio = maxDim.toFloat() / largest.toFloat()
    val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
    val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
  }
}
