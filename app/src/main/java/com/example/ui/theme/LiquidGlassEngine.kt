package com.example.ui.theme

import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.settings.AppBackgroundType
import com.example.data.settings.AppearanceStudioConfig
import com.example.data.settings.BackgroundPreset
import com.example.data.settings.BackgroundScaleMode
import com.example.ui.settings.BackgroundImageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Slots for reusable non-recursive Liquid Glass backdrop capture.
 */
enum class JaasBackdropSlot {
  AMBIENT,
  CONTENT
}

/**
 * Holds recorded [GraphicsLayer] backdrops and their root-space origins for floating glass chrome.
 */
@Stable
class JaasBackdropController {
  var ambientLayer: GraphicsLayer? by mutableStateOf(null)
  var ambientOriginRoot: Offset by mutableStateOf(Offset.Zero)
  var ambientReady: Boolean by mutableStateOf(false)

  var contentLayer: GraphicsLayer? by mutableStateOf(null)
  var contentOriginRoot: Offset by mutableStateOf(Offset.Zero)
  var contentReady: Boolean by mutableStateOf(false)

  fun clearSlot(slot: JaasBackdropSlot) {
    when (slot) {
      JaasBackdropSlot.AMBIENT -> {
        ambientReady = false
        ambientLayer = null
      }
      JaasBackdropSlot.CONTENT -> {
        contentReady = false
        contentLayer = null
      }
    }
  }

  fun layerFor(slot: JaasBackdropSlot): Pair<GraphicsLayer, Offset>? {
    return when (slot) {
      JaasBackdropSlot.CONTENT -> {
        val layer = contentLayer
        if (contentReady && layer != null && layer.size.width > 0 && layer.size.height > 0) {
          layer to contentOriginRoot
        } else {
          val ambient = ambientLayer
          if (ambientReady && ambient != null && ambient.size.width > 0 && ambient.size.height > 0) {
            ambient to ambientOriginRoot
          } else {
            null
          }
        }
      }
      JaasBackdropSlot.AMBIENT -> {
        val ambient = ambientLayer
        if (ambientReady && ambient != null && ambient.size.width > 0 && ambient.size.height > 0) {
          ambient to ambientOriginRoot
        } else {
          null
        }
      }
    }
  }
}

val LocalJaasBackdropController = staticCompositionLocalOf<JaasBackdropController?> { null }
val LocalGlassNestingDepth = compositionLocalOf { 0 }
val LocalGlassReducedEffects = compositionLocalOf { false }

/**
 * Records a background/content subtree into [JaasBackdropController] without recursive capture.
 * Must only wrap sibling layers drawn BEFORE floating glass overlays.
 * Automatically disables recording and clears its slot when [enabled] is false (e.g. on WebView Browser).
 */
@Composable
fun Modifier.recordJaasBackdrop(
  slot: JaasBackdropSlot,
  enabled: Boolean = true
): Modifier {
  val controller = LocalJaasBackdropController.current ?: return this
  DisposableEffect(controller, slot, enabled) {
    if (!enabled) {
      controller.clearSlot(slot)
    }
    onDispose {
      controller.clearSlot(slot)
    }
  }
  if (!enabled) return this

  val layer = rememberGraphicsLayer()
  return this
    .onGloballyPositioned { coords ->
      if (coords.isAttached) {
        val origin = coords.positionInRoot()
        when (slot) {
          JaasBackdropSlot.AMBIENT -> {
            controller.ambientLayer = layer
            controller.ambientOriginRoot = origin
            controller.ambientReady = coords.size.width > 0 && coords.size.height > 0
          }
          JaasBackdropSlot.CONTENT -> {
            controller.contentLayer = layer
            controller.contentOriginRoot = origin
            controller.contentReady = coords.size.width > 0 && coords.size.height > 0
          }
        }
      }
    }
    .drawWithContent {
      val widthPx = size.width.roundToInt().coerceAtLeast(1)
      val heightPx = size.height.roundToInt().coerceAtLeast(1)
      var recorded = false
      try {
        layer.record(
          density = this,
          layoutDirection = layoutDirection,
          size = IntSize(widthPx, heightPx)
        ) {
          this@drawWithContent.drawContent()
        }
        recorded = true
      } catch (_: Throwable) {
        recorded = false
      }
      if (recorded) {
        try {
          drawLayer(layer)
        } catch (_: Throwable) {
          this@drawWithContent.drawContent()
        }
      } else {
        this@drawWithContent.drawContent()
      }
    }
}

/**
 * Piecewise true-transparency surface alpha curve mapping opacity (0f..1f) to a calibrated
 * surface alpha (0f..0.99f) across dark AMOLED and Pearl Light themes.
 */
fun computeGlassSurfaceAlpha(
  opacityFraction: Float,
  isDark: Boolean,
  elevated: Boolean = false,
  reducedEffects: Boolean = false
): Float {
  val rawOpacity = opacityFraction.coerceIn(0f, 1f)
  if (rawOpacity <= 0.0001f) return 0f
  if (reducedEffects) {
    val reducedFloor = if (isDark) 0.72f else 0.78f
    return max(reducedFloor, rawOpacity).coerceIn(0.68f, 0.99f)
  }

  val elevatedDelta = if (elevated) 0.04f else 0f
  val at10Pct = (if (isDark) 0.11f else 0.15f) + elevatedDelta

  val computed = when {
    rawOpacity <= 0.10f -> {
      val t = (rawOpacity / 0.10f).coerceIn(0f, 1f)
      (t * at10Pct).coerceIn(0f, 0.35f)
    }
    rawOpacity <= 0.95f -> {
      val normalized = ((rawOpacity - 0.10f) / 0.85f).coerceIn(0f, 1f)
      val base = if (isDark) {
        0.11f + normalized * 0.81f
      } else {
        0.15f + normalized * 0.79f
      }
      (base + elevatedDelta).coerceIn(0.08f, 0.96f)
    }
    else -> {
      val highT = ((rawOpacity - 0.95f) / 0.05f).coerceIn(0f, 1f)
      val at95 = computeGlassSurfaceAlpha(0.95f, isDark = isDark, elevated = elevated, reducedEffects = false)
      at95 + (0.99f - at95) * highT
    }
  }
  return computed.coerceIn(0f, 0.99f)
}

/**
 * Converts JAAS's stored [glassTransparency] slider (where higher means clearer) into the
 * 0f..1f opacity fraction expected by [computeGlassSurfaceAlpha].
 */
fun glassTransparencyToOpacityFraction(glassTransparency: Float): Float {
  return (1.0f - glassTransparency).coerceIn(0f, 1f)
}

/**
 * Dampens glass fill alpha inside nested glass containers so multi-level surfaces remain
 * crisp and layered rather than becoming muddy or overly opaque.
 */
fun dampenNestedGlassAlpha(baseAlpha: Float, nestingDepth: Int): Float {
  if (nestingDepth <= 0) return baseAlpha.coerceIn(0f, 0.99f)
  val factor = when (nestingDepth) {
    1 -> 0.58f
    else -> 0.42f
  }
  return (baseAlpha * factor).coerceIn(0f, 0.58f)
}

/**
 * Dampens rim border alpha inside nested glass containers.
 */
fun dampenNestedBorderAlpha(baseAlpha: Float, nestingDepth: Int): Float {
  if (nestingDepth <= 0) return baseAlpha.coerceIn(0f, 1f)
  val factor = when (nestingDepth) {
    1 -> 0.55f
    else -> 0.40f
  }
  return (baseAlpha * factor).coerceIn(0f, 0.48f)
}

/**
 * WCAG luminance & contrast resolver for adaptive Liquid Glass legibility across AMOLED Dark,
 * Pearl Light, translucent surfaces, and custom accent colors.
 */
object GlassContrastResolver {
  fun contrastRatio(foreground: Color, background: Color): Float {
    val opaqueBg = background.copy(alpha = 1f)
    val opaqueFg = if (foreground.alpha >= 0.999f) {
      foreground.copy(alpha = 1f)
    } else {
      compositeOver(foreground, opaqueBg)
    }
    return wcagContrastRatio(opaqueFg, opaqueBg)
  }

  /**
   * Standard Porter-Duff src-over compositing of translucent [foreground] atop opaque [background].
   */
  fun compositeOver(foreground: Color, background: Color): Color {
    val a = foreground.alpha.coerceIn(0f, 1f)
    val invA = 1f - a
    return Color(
      red = (foreground.red * a + background.red * invA).coerceIn(0f, 1f),
      green = (foreground.green * a + background.green * invA).coerceIn(0f, 1f),
      blue = (foreground.blue * a + background.blue * invA).coerceIn(0f, 1f),
      alpha = 1f
    )
  }

  fun resolveReadableForeground(
    surfaceEstimate: Color,
    isDarkSurface: Boolean = surfaceEstimate.luminance() < 0.42f,
    highContrast: Boolean = false
  ): Color {
    val darkText = if (highContrast) Color(0xFF020617) else ExpressiveOnSurface
    val lightText = if (highContrast) Color.White else DarkOnSurface
    val darkScore = contrastRatio(darkText, surfaceEstimate)
    val lightScore = contrastRatio(lightText, surfaceEstimate)
    if (highContrast) {
      return if (lightScore >= darkScore) Color.White else Color(0xFF020617)
    }
    val preferred = if (isDarkSurface) lightText else darkText
    val preferredScore = if (isDarkSurface) lightScore else darkScore
    val alternate = if (isDarkSurface) darkText else lightText
    return if (preferredScore >= 4.5f) {
      preferred
    } else if (preferredScore >= max(lightScore, darkScore)) {
      preferred
    } else {
      alternate
    }
  }

  /**
   * Guarantees [candidate] meets at least [minRatio] WCAG contrast against [background]
   * by nudging luminance toward the highest-contrast neutral pole.
   */
  fun ensureWcagContrast(
    candidate: Color,
    background: Color,
    minRatio: Float = 4.5f,
    highContrast: Boolean = false
  ): Color {
    val bg = background.copy(alpha = 1f)
    val lightPole = Color.White
    val darkPole = Color(0xFF020617)
    val lightPoleContrast = contrastRatio(lightPole, bg)
    val darkPoleContrast = contrastRatio(darkPole, bg)
    val targetPole = if (lightPoleContrast >= darkPoleContrast) lightPole else darkPole

    if (highContrast) {
      val baseRatio = contrastRatio(candidate, bg)
      if (baseRatio >= 7.0f) return candidate
      val hiGoal = max(minRatio, 6.2f).coerceAtMost(max(lightPoleContrast, darkPoleContrast))
      for (step in 1..20) {
        val mixed = lerp(candidate, targetPole, step / 20f)
        if (contrastRatio(mixed, bg) >= hiGoal) return mixed
      }
      return targetPole
    }

    if (contrastRatio(candidate, bg) >= minRatio) {
      return candidate
    }
    for (step in 1..24) {
      val nudged = lerp(candidate, targetPole, step / 24f)
      if (contrastRatio(nudged, bg) >= minRatio) {
        return nudged
      }
    }
    return targetPole
  }

  /**
   * Preserves and reuses JAAS's container text contrast algorithm for accented tonal containers.
   */
  fun resolveContainerText(
    accent: Color,
    container: Color,
    darkTheme: Boolean,
    minRatio: Float = 4.5f
  ): Color = ensureContainerTextContrast(
    accent = accent,
    container = container,
    darkTheme = darkTheme,
    minRatio = minRatio
  )

  /**
   * Adjusts a custom [accent] color in HSV space so it stays vibrant yet meets [minRatio]
   * contrast against [background] (typically `>= 3.0f` for large UI/icons or `>= 4.5f` for labels).
   */
  fun resolveAccentForBackdrop(
    accent: Color,
    background: Color,
    minRatio: Float = 3.0f,
    highContrast: Boolean = false
  ): Color {
    val bg = background.copy(alpha = 1f)
    val goal = if (highContrast) max(minRatio, 4.5f) else minRatio
    if (contrastRatio(accent, bg) >= goal) return accent

    val hsv = rgbToHsvPure(accent.red, accent.green, accent.blue)
    val preferBright = bg.luminance() < 0.42f
    val startV = hsv[2]
    val endV = if (preferBright) 0.98f else 0.22f
    for (step in 1..16) {
      val t = step / 16f
      val v = startV + (endV - startV) * t
      val s = if (preferBright && t > 0.65f) hsv[1] * (1f - (t - 0.65f) * 0.6f) else hsv[1]
      val candidate = hsvToComposeColorPure(
        hue = hsv[0],
        sat = s.coerceIn(0f, 1f),
        value = v.coerceIn(0.15f, 1f),
        alpha = accent.alpha
      )
      if (contrastRatio(candidate, bg) >= goal) {
        return candidate
      }
    }
    return ensureWcagContrast(accent, bg, goal, highContrast)
  }

  /**
   * Subtle protective contrast shadow for ultra-transparent glass surfaces (`surfaceAlpha < 0.32f`).
   */
  fun glassTextContrastShadow(
    textColor: Color,
    surfaceAlpha: Float,
    customBackdropActive: Boolean
  ): Shadow? {
    if (!customBackdropActive && surfaceAlpha >= 0.32f) return null
    if (surfaceAlpha >= 0.50f) return null
    val textIsLight = textColor.luminance() > 0.45f
    val shadowColor = if (textIsLight) {
      Color.Black.copy(alpha = (0.34f * (1f - surfaceAlpha)).coerceIn(0.08f, 0.32f))
    } else {
      Color.White.copy(alpha = (0.26f * (1f - surfaceAlpha)).coerceIn(0.06f, 0.22f))
    }
    return Shadow(
      color = shadowColor,
      offset = Offset(0f, 1f),
      blurRadius = 3f
    )
  }
}

@Immutable
data class ResolvedGlassTextColors(
  val primary: Color,
  val secondary: Color,
  val accent: Color,
  val selectedAccent: Color,
  val onGlassSurface: Color,
  val navSelected: Color,
  val navUnselected: Color,
  val onPrimaryFill: Color,
  val contrastShadow: Shadow? = null,
  val effectiveCardSurface: Color = ExpressiveSurfaceContainer,
  val effectiveNavSurface: Color = ExpressiveSurface
) {
  companion object {
    fun resolve(
      backdropColor: Color,
      cardSurfaceColor: Color,
      navSurfaceColor: Color,
      primaryAccent: Color,
      darkTheme: Boolean,
      isGlassTheme: Boolean
    ): ResolvedGlassTextColors {
      val opaqueCard = GlassContrastResolver.compositeOver(cardSurfaceColor, backdropColor)
      val opaqueNav = GlassContrastResolver.compositeOver(navSurfaceColor, backdropColor)
      val cardIsDark = opaqueCard.luminance() < 0.42f
      val navIsDark = opaqueNav.luminance() < 0.42f

      val basePrimary = if (cardIsDark) DarkOnSurface else ExpressiveOnSurface
      val resolvedPrimary = GlassContrastResolver.ensureWcagContrast(basePrimary, opaqueCard, 4.5f)
      val baseSecondary = if (cardIsDark) DarkOnSurfaceVariant else ExpressiveOnSurfaceVariant
      val resolvedSecondary = GlassContrastResolver.ensureWcagContrast(baseSecondary, opaqueCard, 4.5f)

      val resolvedAccent = GlassContrastResolver.resolveAccentForBackdrop(
        accent = primaryAccent,
        background = opaqueCard,
        minRatio = 3.0f
      )
      val resolvedSelectedAccent = GlassContrastResolver.resolveContainerText(
        accent = primaryAccent,
        container = opaqueCard,
        darkTheme = cardIsDark,
        minRatio = 4.5f
      )

      val resolvedNavSelected = GlassContrastResolver.resolveAccentForBackdrop(
        accent = primaryAccent,
        background = opaqueNav,
        minRatio = 4.5f
      )
      val resolvedNavUnselected = GlassContrastResolver.ensureWcagContrast(
        candidate = if (navIsDark) DarkOnSurfaceVariant else ExpressiveOnSurfaceVariant,
        background = opaqueNav,
        minRatio = 4.5f
      )
      val resolvedOnPrimary = bestContrastOnColor(primaryAccent)
      val shadow = GlassContrastResolver.glassTextContrastShadow(
        textColor = resolvedPrimary,
        surfaceAlpha = cardSurfaceColor.alpha,
        customBackdropActive = isGlassTheme
      )

      return ResolvedGlassTextColors(
        primary = resolvedPrimary,
        secondary = resolvedSecondary,
        accent = resolvedAccent,
        selectedAccent = resolvedSelectedAccent,
        onGlassSurface = resolvedPrimary,
        navSelected = resolvedNavSelected,
        navUnselected = resolvedNavUnselected,
        onPrimaryFill = resolvedOnPrimary,
        contrastShadow = shadow,
        effectiveCardSurface = opaqueCard,
        effectiveNavSurface = opaqueNav
      )
    }
  }
}

val LocalJaasGlassTextColors = staticCompositionLocalOf {
  ResolvedGlassTextColors.resolve(
    backdropColor = ExpressiveBackground,
    cardSurfaceColor = ExpressiveSurfaceContainer,
    navSurfaceColor = ExpressiveSurface,
    primaryAccent = ExpressivePrimary,
    darkTheme = false,
    isGlassTheme = false
  )
}

/**
 * Renders optional cropped/blurred backdrop (on API 31+ for designated floating chrome when not nested),
 * subtle inner accent glow halo, directional specular sheen, and clipped top catchlight hairline.
 *
 * API 24–30 automatically skips [RenderEffect] and uses a lightweight translucent glass fallback.
 */
@Composable
fun Modifier.liquidGlassEffects(
  shape: Shape,
  accentColor: Color,
  isDark: Boolean,
  enableBackdrop: Boolean = false,
  backdropSlot: JaasBackdropSlot = JaasBackdropSlot.CONTENT,
  blurRadiusDp: Dp = 0.dp,
  glowAlpha: Float = 0f,
  specularIntensity: Float = 0.24f,
  nestingDepth: Int = LocalGlassNestingDepth.current,
  reducedEffects: Boolean = LocalGlassReducedEffects.current
): Modifier {
  val isNested = nestingDepth > 0
  if (reducedEffects || (!enableBackdrop && glowAlpha <= 0.005f && specularIntensity <= 0.005f)) {
    return this
  }

  val controller = if (enableBackdrop && !isNested) LocalJaasBackdropController.current else null
  val canUseBackdrop = enableBackdrop && !isNested && controller != null && blurRadiusDp > 0.dp
  val cropLayer = if (canUseBackdrop) rememberGraphicsLayer() else null
  var originInRoot by remember { mutableStateOf(Offset.Zero) }
  var hasPosition by remember { mutableStateOf(false) }

  val positionedMod = if (canUseBackdrop) {
    Modifier.onGloballyPositioned { coords ->
      if (coords.isAttached) {
        originInRoot = coords.positionInRoot()
        hasPosition = true
      }
    }
  } else {
    Modifier
  }

  val themeColors = JaasTheme.colors
  val glowFactor = if (themeColors.glassGlowEnabled) (themeColors.glassGlowStrength / 0.65f).coerceIn(0f, 1.5f) else 0f
  val reflFactor = if (themeColors.glassReflectionEnabled) (themeColors.glassReflectionIntensity / 0.36f).coerceIn(0f, 1.5f) else 0f
  val effectiveGlowAlpha = if (isNested) 0f else (glowAlpha * glowFactor).coerceIn(0f, 0.28f)
  val effectiveSpecular = if (isNested) {
    (specularIntensity * reflFactor * 0.40f).coerceIn(0f, 0.16f)
  } else {
    (specularIntensity * reflFactor).coerceIn(0f, 0.48f)
  }

  return this
    .then(positionedMod)
    .drawWithContent {
      // 1. Optional cropped + API 31+ RenderEffect blurred backdrop underneath surface fill
      if (canUseBackdrop && cropLayer != null && hasPosition && size.width > 1f && size.height > 1f) {
        val backdropPair = controller.layerFor(backdropSlot)
        if (backdropPair != null) {
          val (backdropLayer, backdropOrigin) = backdropPair
          val dx = originInRoot.x - backdropOrigin.x
          val dy = originInRoot.y - backdropOrigin.y
          val wPx = size.width.roundToInt().coerceAtLeast(1)
          val hPx = size.height.roundToInt().coerceAtLeast(1)
          val blurRadiusPx = (blurRadiusDp.value * density).coerceIn(0f, 72f)
          try {
            cropLayer.record(
              density = this,
              layoutDirection = layoutDirection,
              size = IntSize(wPx, hPx)
            ) {
              translate(left = -dx, top = -dy) {
                drawLayer(backdropLayer)
              }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurRadiusPx >= 1.2f) {
              cropLayer.renderEffect = RenderEffect.createBlurEffect(
                blurRadiusPx,
                blurRadiusPx,
                Shader.TileMode.CLAMP
              ).asComposeRenderEffect()
            } else {
              cropLayer.renderEffect = null
            }
            drawLayer(cropLayer)
          } catch (_: Throwable) {
            // API 24-30 / software / Robolectric safe fallback
          }
        }
      }

      // 2. Surface background & child content
      drawContent()

      // 3. Subtle inner radial accent glow + directional specular reflection sweep
      if ((effectiveGlowAlpha > 0.005f || effectiveSpecular > 0.005f) && size.width > 4f && size.height > 4f) {
        val outline = shape.createOutline(size, layoutDirection, this)
        val clipPathObj = Path().apply {
          when (outline) {
            is Outline.Rectangle -> addRect(outline.rect)
            is Outline.Rounded -> addRoundRect(outline.roundRect)
            is Outline.Generic -> addPath(outline.path)
          }
        }
        clipPath(clipPathObj) {
          if (effectiveGlowAlpha > 0.005f) {
            val radius = max(size.width, size.height) * 0.72f
            val glowCenter = Offset(size.width * 0.16f, size.height * 0.14f)
            drawCircle(
              brush = Brush.radialGradient(
                colors = listOf(
                  accentColor.copy(alpha = effectiveGlowAlpha),
                  Color.Transparent
                ),
                center = glowCenter,
                radius = radius
              ),
              radius = radius,
              center = glowCenter
            )
          }

          if (effectiveSpecular > 0.005f) {
            val topSheenAlpha = (effectiveSpecular * if (isDark) 0.56f else 0.78f).coerceIn(0f, 0.38f)
            drawRect(
              brush = Brush.linearGradient(
                0.0f to Color.White.copy(alpha = topSheenAlpha),
                0.28f to Color.White.copy(alpha = topSheenAlpha * 0.28f),
                0.55f to Color.Transparent,
                0.85f to accentColor.copy(alpha = if (isDark) topSheenAlpha * 0.16f else 0f),
                1.0f to accentColor.copy(alpha = if (isDark) topSheenAlpha * 0.34f else 0f),
                start = Offset.Zero,
                end = Offset(size.width * 0.88f, size.height)
              ),
              size = size
            )
            // Fine top-edge pearl catchlight hairline
            drawLine(
              brush = Brush.horizontalGradient(
                colors = listOf(
                  Color.Transparent,
                  Color.White.copy(alpha = (topSheenAlpha * 1.65f).coerceIn(0f, 0.58f)),
                  accentColor.copy(alpha = (topSheenAlpha * 0.90f).coerceIn(0f, 0.34f)),
                  Color.Transparent
                )
              ),
              start = Offset(size.width * 0.06f, 0.9f),
              end = Offset(size.width * 0.94f, 0.9f),
              strokeWidth = 1.4f
            )
            // Subtle bottom internal purple reflection rim for realistic glass thickness
            if (isDark) {
              drawLine(
                brush = Brush.horizontalGradient(
                  colors = listOf(
                    Color.Transparent,
                    accentColor.copy(alpha = (topSheenAlpha * 1.05f).coerceIn(0f, 0.32f)),
                    Color.Transparent
                  )
                ),
                start = Offset(size.width * 0.14f, size.height - 1.1f),
                end = Offset(size.width * 0.86f, size.height - 1.1f),
                strokeWidth = 1.15f
              )
            }
          }
        }
      }
    }
}

/**
 * Scroll-safe Liquid Glass surface decoration (inner radial accent glow, directional specular sheen,
 * and clipped top catchlight hairline) drawn behind card/button children with zero extra [GraphicsLayer] overhead.
 */
@Composable
fun Modifier.liquidGlassSurfaceDecoration(
  shape: Shape,
  accentColor: Color,
  isDark: Boolean,
  glowAlpha: Float = 0f,
  specularIntensity: Float = 0.24f,
  nestingDepth: Int = LocalGlassNestingDepth.current,
  reducedEffects: Boolean = LocalGlassReducedEffects.current
): Modifier {
  val isNested = nestingDepth > 0
  if (reducedEffects || (glowAlpha <= 0.005f && specularIntensity <= 0.005f)) {
    return this
  }
  val themeColors = JaasTheme.colors
  val glowFactor = if (themeColors.glassGlowEnabled) (themeColors.glassGlowStrength / 0.65f).coerceIn(0f, 1.5f) else 0f
  val reflFactor = if (themeColors.glassReflectionEnabled) (themeColors.glassReflectionIntensity / 0.36f).coerceIn(0f, 1.5f) else 0f
  val effectiveGlowAlpha = if (isNested) 0f else (glowAlpha * glowFactor).coerceIn(0f, 0.26f)
  val effectiveSpecular = if (isNested) {
    (specularIntensity * reflFactor * 0.40f).coerceIn(0f, 0.14f)
  } else {
    (specularIntensity * reflFactor).coerceIn(0f, 0.44f)
  }

  return this.drawWithContent {
    if ((effectiveGlowAlpha > 0.005f || effectiveSpecular > 0.005f) && size.width > 4f && size.height > 4f) {
      val outline = shape.createOutline(size, layoutDirection, this)
      val clipPathObj = Path().apply {
        when (outline) {
          is Outline.Rectangle -> addRect(outline.rect)
          is Outline.Rounded -> addRoundRect(outline.roundRect)
          is Outline.Generic -> addPath(outline.path)
        }
      }
      clipPath(clipPathObj) {
        if (effectiveGlowAlpha > 0.005f) {
          val radius = max(size.width, size.height) * 0.72f
          val glowCenter = Offset(size.width * 0.16f, size.height * 0.14f)
          drawCircle(
            brush = Brush.radialGradient(
              colors = listOf(
                accentColor.copy(alpha = effectiveGlowAlpha),
                Color.Transparent
              ),
              center = glowCenter,
              radius = radius
            ),
            radius = radius,
            center = glowCenter
          )
        }
        if (effectiveSpecular > 0.005f) {
          val topSheenAlpha = (effectiveSpecular * if (isDark) 0.52f else 0.72f).coerceIn(0f, 0.36f)
          drawRect(
            brush = Brush.linearGradient(
              0.0f to Color.White.copy(alpha = topSheenAlpha),
              0.26f to Color.White.copy(alpha = topSheenAlpha * 0.24f),
              0.56f to Color.Transparent,
              0.86f to accentColor.copy(alpha = if (isDark) topSheenAlpha * 0.14f else 0f),
              1.0f to accentColor.copy(alpha = if (isDark) topSheenAlpha * 0.30f else 0f),
              start = Offset.Zero,
              end = Offset(size.width * 0.88f, size.height)
            ),
            size = size
          )
          // Crisp top catchlight hairline
          drawLine(
            brush = Brush.horizontalGradient(
              colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = (topSheenAlpha * 1.55f).coerceIn(0f, 0.52f)),
                accentColor.copy(alpha = (topSheenAlpha * 0.80f).coerceIn(0f, 0.28f)),
                Color.Transparent
              )
            ),
            start = Offset(size.width * 0.07f, 0.9f),
            end = Offset(size.width * 0.93f, 0.9f),
            strokeWidth = 1.35f
          )
          // Subtle bottom internal purple bounce rim
          if (isDark && size.height > 28f) {
            drawLine(
              brush = Brush.horizontalGradient(
                colors = listOf(
                  Color.Transparent,
                  accentColor.copy(alpha = (topSheenAlpha * 0.90f).coerceIn(0f, 0.26f)),
                  Color.Transparent
                )
              ),
              start = Offset(size.width * 0.16f, size.height - 1.0f),
              end = Offset(size.width * 0.84f, size.height - 1.0f),
              strokeWidth = 1.1f
            )
          }
        }
      }
    }
    drawContent()
  }
}

/**
 * Global ambient Liquid Glass backdrop rendered behind all screens using lightweight
 * radial gradients (zero extra [GraphicsLayer] overhead, safe on API 24–30+).
 *
 * Pearl Light stays luminous and airy with soft pearl-lavender depth instead of flat white.
 * AMOLED Dark preserves true black between restrained obsidian-violet ambient pools.
 */
@Composable
fun JaasGlobalGlassBackdrop(
  modifier: Modifier = Modifier,
  overrideConfig: AppearanceStudioConfig? = null
) {
  val colors = JaasTheme.colors
  val config = overrideConfig ?: colors.appearanceConfig
  val primary = androidx.compose.material3.MaterialTheme.colorScheme.primary
  val secondary = colors.accentSecondary
  val isDark = colors.isDark
  val tintBoost = colors.backgroundTintIntensity.coerceIn(0f, 0.5f)
  val reducedEffects = LocalGlassReducedEffects.current

  val bgType = AppBackgroundType.fromId(config.backgroundType)
  val imageSignature = remember(bgType, config.customImagePath) {
    if (bgType == AppBackgroundType.CUSTOM_IMAGE && config.customImagePath.isNotBlank()) {
      BackgroundImageManager.fileSignature(config.customImagePath)
    } else {
      ""
    }
  }
  val usePlatformBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
  val softwareBlurRadius = if (!reducedEffects && !usePlatformBlur && config.imageBlurDp >= 0.5f) {
    config.imageBlurDp.coerceIn(0f, 20f).roundToInt()
  } else {
    0
  }

  // Synchronously reuse cached display bitmap to eliminate black flashes across navigation and slider drags.
  val cachedBitmap = remember(imageSignature, softwareBlurRadius) {
    if (imageSignature.isNotBlank()) {
      BackgroundImageManager.getCachedDisplayBitmap(
        signature = imageSignature,
        maxDimensionPx = 1440,
        softwareBlurRadius = softwareBlurRadius
      )
    } else {
      null
    }
  }

  // Async bitmap load only when CUSTOM_IMAGE is active; safely falls back to default backdrop if missing
  val loadedBitmap: Bitmap? by produceState<Bitmap?>(
    initialValue = cachedBitmap,
    config.customImagePath,
    bgType,
    imageSignature,
    softwareBlurRadius
  ) {
    if (bgType != AppBackgroundType.CUSTOM_IMAGE || imageSignature.isBlank()) {
      value = null
      return@produceState
    }
    if (cachedBitmap != null && !cachedBitmap.isRecycled) {
      value = cachedBitmap
      return@produceState
    }
    value = withContext(Dispatchers.IO) {
      BackgroundImageManager.decodeDisplayBitmap(
        path = config.customImagePath,
        maxDimensionPx = 1440,
        softwareBlurRadius = softwareBlurRadius
      )
    }
  }

  val defaultBaseColor = if (isDark) DarkBackground else ExpressiveBackground
  val baseColor = config.backgroundColorHex.takeIf { it.isNotBlank() }
    ?.let { parseHexColor(it, defaultBaseColor) } ?: defaultBaseColor
  val baseWithTint = if (tintBoost > 0.01f && config.backgroundColorHex.isBlank()) {
    blendColors(baseColor, primary, tintBoost * if (isDark) 0.14f else 0.08f)
  } else {
    baseColor
  }

  when {
    bgType == AppBackgroundType.SOLID_COLOR -> {
      Box(modifier = modifier.background(baseWithTint))
      return
    }
    bgType == AppBackgroundType.GRADIENT -> {
      val startCol = parseHexColor(config.gradientStartHex, baseColor)
      val endCol = parseHexColor(config.gradientEndHex, primary.copy(alpha = 0.45f))
      Box(
        modifier = modifier.background(
          Brush.linearGradient(
            colors = listOf(startCol, blendColors(startCol, endCol, 0.52f), endCol)
          )
        )
      )
      return
    }
    bgType == AppBackgroundType.PRESET -> {
      val preset = BackgroundPreset.fromId(config.presetId)
      val startCol = parseHexColor(preset.startHex, defaultBaseColor)
      val endCol = parseHexColor(preset.endHex, primary.copy(alpha = 0.40f))
      Box(
        modifier = modifier.background(
          Brush.linearGradient(
            colors = listOf(startCol, blendColors(startCol, endCol, 0.55f), endCol)
          )
        )
      )
      return
    }
    bgType == AppBackgroundType.CUSTOM_IMAGE && loadedBitmap != null && !loadedBitmap!!.isRecycled -> {
      val bitmap = loadedBitmap!!
      val scaleMode = BackgroundScaleMode.fromId(config.imageScaleMode)
      val contentScale = when (scaleMode) {
        BackgroundScaleMode.FIT -> ContentScale.Fit
        BackgroundScaleMode.FILL -> ContentScale.Crop
        BackgroundScaleMode.CROP -> ContentScale.Crop
      }
      val zoomFactor = if (scaleMode == BackgroundScaleMode.CROP) 1.18f else 1.0f
      val brightness = config.imageBrightness.coerceIn(0.4f, 1.5f)
      val colorMatrix = remember(brightness) {
        ColorMatrix(
          floatArrayOf(
            brightness, 0f, 0f, 0f, 0f,
            0f, brightness, 0f, 0f, 0f,
            0f, 0f, brightness, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
          )
        )
      }
      val blurModifier = if (!reducedEffects && usePlatformBlur && config.imageBlurDp >= 0.5f) {
        Modifier.blur(
          radius = config.imageBlurDp.coerceIn(0f, 25f).dp,
          edgeTreatment = BlurredEdgeTreatment.Rectangle
        )
      } else {
        Modifier
      }
      Box(
        modifier = modifier
          .background(defaultBaseColor)
          .clipToBounds()
      ) {
        Image(
          bitmap = bitmap.asImageBitmap(),
          contentDescription = null,
          contentScale = contentScale,
          colorFilter = ColorFilter.colorMatrix(colorMatrix),
          modifier = Modifier
            .fillMaxSize()
            .then(blurModifier)
            .graphicsLayer {
              scaleX = zoomFactor
              scaleY = zoomFactor
              translationX = config.imageOffsetX.coerceIn(-1f, 1f) * size.width * 0.22f
              translationY = config.imageOffsetY.coerceIn(-1f, 1f) * size.height * 0.22f
            }
            .testTag("jaas_global_bg_image")
        )
        // Dimming scrim ensures Liquid Glass foreground text remains crisp
        val scrimColor = if (isDark) Color.Black else Color.White
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(scrimColor.copy(alpha = config.imageDimming.coerceIn(0f, 0.85f)))
        )
      }
      return
    }
  }

  Canvas(
    modifier = modifier.background(baseWithTint)
  ) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return@Canvas

    if (reducedEffects) {
      drawRect(
        brush = Brush.verticalGradient(
          colors = if (isDark) {
            listOf(primary.copy(alpha = 0.08f + tintBoost * 0.06f), Color.Transparent, secondary.copy(alpha = 0.05f))
          } else {
            listOf(primary.copy(alpha = 0.06f + tintBoost * 0.06f), Color.Transparent, secondary.copy(alpha = 0.05f))
          }
        )
      )
      return@Canvas
    }

    val topLeftAlpha = if (isDark) (0.28f + tintBoost * 0.22f).coerceAtMost(0.42f) else (0.14f + tintBoost * 0.14f).coerceAtMost(0.24f)
    val midRightAlpha = if (isDark) (0.22f + tintBoost * 0.18f).coerceAtMost(0.34f) else (0.11f + tintBoost * 0.12f).coerceAtMost(0.20f)
    val centerDeepAlpha = if (isDark) (0.15f + tintBoost * 0.12f).coerceAtMost(0.24f) else 0.06f
    val bottomAlpha = if (isDark) (0.20f + tintBoost * 0.16f).coerceAtMost(0.32f) else (0.10f + tintBoost * 0.10f).coerceAtMost(0.18f)

    // 1. Top-left luminous primary violet refraction orb
    val r1 = max(w, h) * 0.62f
    val c1 = Offset(w * 0.12f, h * 0.07f)
    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(
          primary.copy(alpha = topLeftAlpha),
          secondary.copy(alpha = topLeftAlpha * 0.32f),
          Color.Transparent
        ),
        center = c1,
        radius = r1
      ),
      radius = r1,
      center = c1
    )

    // 2. Right-center deep indigo-violet aurora pool (refracts behind cards & lists)
    val r2 = max(w, h) * 0.58f
    val c2 = Offset(w * 0.94f, h * 0.38f)
    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(
          secondary.copy(alpha = midRightAlpha),
          primary.copy(alpha = midRightAlpha * 0.28f),
          Color.Transparent
        ),
        center = c2,
        radius = r2
      ),
      radius = r2,
      center = c2
    )

    // 3. Soft center-left obsidian-plum depth pool (creates multi-layer glass separation)
    val rMid = max(w, h) * 0.46f
    val cMid = Offset(w * 0.26f, h * 0.56f)
    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(
          (if (isDark) Color(0xFF3E1868) else primary).copy(alpha = centerDeepAlpha),
          Color.Transparent
        ),
        center = cMid,
        radius = rMid
      ),
      radius = rMid,
      center = cMid
    )

    // 4. Bottom luminous purple mist pool (visible directly through floating bottom glass capsule)
    val r3 = max(w, h) * 0.56f
    val c3 = Offset(w * 0.48f, h * 0.94f)
    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(
          (if (isDark) secondary else primary).copy(alpha = bottomAlpha),
          primary.copy(alpha = bottomAlpha * 0.35f),
          Color.Transparent
        ),
        center = c3,
        radius = r3
      ),
      radius = r3,
      center = c3
    )

    // 5. Subtle upper glass specular vignette
    if (isDark) {
      drawRect(
        brush = Brush.verticalGradient(
          0f to primary.copy(alpha = 0.08f),
          0.22f to Color.Transparent,
          0.80f to Color.Transparent,
          1f to secondary.copy(alpha = 0.06f)
        )
      )
    } else {
      drawRect(
        brush = Brush.verticalGradient(
          0f to Color.White.copy(alpha = 0.26f),
          0.35f to Color.Transparent,
          1f to primary.copy(alpha = 0.04f)
        )
      )
    }
  }
}

private fun rgbToHsvPure(r: Float, g: Float, b: Float): FloatArray {
  val maxC = max(r, max(g, b))
  val minC = min(r, min(g, b))
  val delta = maxC - minC
  val hue = when {
    delta <= 1e-5f -> 0f
    maxC == r -> 60f * (((g - b) / delta) % 6f)
    maxC == g -> 60f * (((b - r) / delta) + 2f)
    else -> 60f * (((r - g) / delta) + 4f)
  }.let { if (it < 0f) it + 360f else it }
  val sat = if (maxC <= 1e-5f) 0f else delta / maxC
  return floatArrayOf(hue, sat, maxC)
}

private fun hsvToComposeColorPure(
  hue: Float,
  sat: Float,
  value: Float,
  alpha: Float = 1f
): Color {
  val h = ((hue % 360f) + 360f) % 360f
  val c = value * sat
  val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
  val m = value - c
  val (r1, g1, b1) = when {
    h < 60f -> Triple(c, x, 0f)
    h < 120f -> Triple(x, c, 0f)
    h < 180f -> Triple(0f, c, x)
    h < 240f -> Triple(0f, x, c)
    h < 300f -> Triple(x, 0f, c)
    else -> Triple(c, 0f, x)
  }
  return Color(
    red = (r1 + m).coerceIn(0f, 1f),
    green = (g1 + m).coerceIn(0f, 1f),
    blue = (b1 + m).coerceIn(0f, 1f),
    alpha = alpha.coerceIn(0f, 1f)
  )
}
