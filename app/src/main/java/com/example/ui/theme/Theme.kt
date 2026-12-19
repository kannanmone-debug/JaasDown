package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.settings.AppBackgroundType
import com.example.data.settings.AppearanceStudioConfig
import com.example.data.settings.BackgroundPreset
import kotlin.math.max
import kotlin.math.min

@Immutable
data class JaasSpacingTokens(
  val xxs: Dp = 4.dp,
  val xs: Dp = 6.dp,
  val sm: Dp = 10.dp,
  val md: Dp = 12.dp,
  val lg: Dp = 16.dp,
  val xl: Dp = 20.dp,
  val xxl: Dp = 24.dp,
  val screenHorizontal: Dp = 14.dp,
  val sectionGap: Dp = 12.dp,
  val cardPadding: Dp = 12.dp
)

@Immutable
data class JaasRadiusTokens(
  val chip: Dp = 10.dp,
  val squircle: Dp = 12.dp,
  val buttonSmall: Dp = 12.dp,
  val button: Dp = 14.dp,
  val buttonLarge: Dp = 18.dp,
  val card: Dp = 20.dp,
  val heroCard: Dp = 24.dp,
  val dialog: Dp = 22.dp
)

@Immutable
data class JaasIconSizeTokens(
  val xs: Dp = 14.dp,
  val sm: Dp = 16.dp,
  val md: Dp = 18.dp,
  val lg: Dp = 20.dp,
  val xl: Dp = 24.dp,
  val hero: Dp = 28.dp
)

@Immutable
data class JaasElevationTokens(
  val none: Dp = 0.dp,
  val subtle: Dp = 1.dp,
  val card: Dp = 2.dp,
  val floating: Dp = 4.dp,
  val glassBorderWidth: Dp = 0.75.dp
)

@Immutable
data class JaasGlassAlphaTokens(
  val surfaceLight: Float = 0.85f,
  val surfaceDark: Float = 0.72f,
  val elevatedLight: Float = 0.92f,
  val elevatedDark: Float = 0.82f,
  val borderLight: Float = 0.32f,
  val borderDark: Float = 0.28f,
  val glowLight: Float = 0.11f,
  val glowDark: Float = 0.20f
)

@Immutable
data class JaasExtendedColors(
  val successContainer: Color,
  val onSuccessContainer: Color,
  val errorContainer: Color,
  val onErrorContainer: Color,
  val tealWaiting: Color,
  val tealWaitingContainer: Color,
  val track: Color,
  val surfaceContainer: Color,
  val surfaceContainerHigh: Color,
  val heroContainer: Color,
  val heroOnContainer: Color,
  val heroMutedText: Color,
  val heroWave: Color,
  val heroBadge: Color,
  val accentSecondary: Color,
  val glassSurface: Color,
  val glassSurfaceElevated: Color,
  val glassSurfaceAlpha: Float,
  val glassBorder: Color,
  val glassBorderStrong: Color,
  val glassHighlight: Color,
  val violetGlow: Color,
  val subtleShadow: Color,
  val isDark: Boolean,
  val isGlassTheme: Boolean = false,
  val glassTransparency: Float = 0.15f,
  val backgroundBlur: Float = 12f,
  val glassBorderIntensity: Float = 0.32f,
  val backgroundTintIntensity: Float = 0.0f,
  val glassGlowEnabled: Boolean = true,
  val glassGlowStrength: Float = 0.65f,
  val glassReflectionEnabled: Boolean = true,
  val glassReflectionIntensity: Float = 0.36f,
  val navActiveColor: Color? = null,
  val customIconColor: Color? = null,
  val appearanceConfig: AppearanceStudioConfig = AppearanceStudioConfig()
)

val LightExtendedColors = JaasExtendedColors(
  successContainer = SuccessContainerLight,
  onSuccessContainer = OnSuccessContainerLight,
  errorContainer = ErrorContainerLight,
  onErrorContainer = OnErrorContainerLight,
  tealWaiting = TealWaitingLight,
  tealWaitingContainer = TealWaitingContainerLight,
  track = ExpressiveTrack,
  surfaceContainer = ExpressiveSurfaceContainer,
  surfaceContainerHigh = ExpressiveSurfaceContainerHigh,
  heroContainer = ExpressivePrimary,
  heroOnContainer = Color.White,
  heroMutedText = ExpressivePrimaryContainer,
  heroWave = HeroWaveLight,
  heroBadge = HeroBadgeLight,
  accentSecondary = ExpressiveSecondary,
  glassSurface = GlassSurfaceLight,
  glassSurfaceElevated = GlassSurfaceElevatedLight,
  glassSurfaceAlpha = 0.85f,
  glassBorder = GlassBorderLight,
  glassBorderStrong = GlassBorderStrongLight,
  glassHighlight = GlassHighlightLight,
  violetGlow = VioletGlowLight,
  subtleShadow = SubtleShadowLight,
  isDark = false
)

val DarkExtendedColors = JaasExtendedColors(
  successContainer = SuccessContainerDark,
  onSuccessContainer = OnSuccessContainerDark,
  errorContainer = ErrorContainerDark,
  onErrorContainer = OnErrorContainerDark,
  tealWaiting = TealWaitingDark,
  tealWaitingContainer = TealWaitingContainerDark,
  track = DarkSurfaceContainerHighest,
  surfaceContainer = DarkSurfaceContainer,
  surfaceContainerHigh = DarkSurfaceContainerHigh,
  heroContainer = HeroContainerDark,
  heroOnContainer = Color.White,
  heroMutedText = DarkOnPrimaryContainer,
  heroWave = HeroWaveDark,
  heroBadge = HeroBadgeDark,
  accentSecondary = DarkSecondary,
  glassSurface = GlassSurfaceDark,
  glassSurfaceElevated = GlassSurfaceElevatedDark,
  glassSurfaceAlpha = 0.72f,
  glassBorder = GlassBorderDark,
  glassBorderStrong = GlassBorderStrongDark,
  glassHighlight = GlassHighlightDark,
  violetGlow = VioletGlowDark,
  subtleShadow = SubtleShadowDark,
  isDark = true
)

val LocalJaasColors = staticCompositionLocalOf { LightExtendedColors }
val LocalJaasTypography = staticCompositionLocalOf { DefaultJaasTypographyTokens }
val LocalJaasSpacing = staticCompositionLocalOf { JaasSpacingTokens() }
val LocalJaasRadius = staticCompositionLocalOf { JaasRadiusTokens() }
val LocalJaasIconSize = staticCompositionLocalOf { JaasIconSizeTokens() }
val LocalJaasElevation = staticCompositionLocalOf { JaasElevationTokens() }
val LocalJaasGlassAlpha = staticCompositionLocalOf { JaasGlassAlphaTokens() }
val LocalJaasBottomNavClearance = staticCompositionLocalOf { 0.dp }

object JaasTheme {
  val colors: JaasExtendedColors
    @Composable
    get() = LocalJaasColors.current

  val typography: JaasTypographyTokens
    @Composable
    get() = LocalJaasTypography.current

  val spacing: JaasSpacingTokens
    @Composable
    get() = LocalJaasSpacing.current

  val radius: JaasRadiusTokens
    @Composable
    get() = LocalJaasRadius.current

  val iconSize: JaasIconSizeTokens
    @Composable
    get() = LocalJaasIconSize.current

  val elevation: JaasElevationTokens
    @Composable
    get() = LocalJaasElevation.current

  val glassAlpha: JaasGlassAlphaTokens
    @Composable
    get() = LocalJaasGlassAlpha.current

  val bottomNavClearance: Dp
    @Composable
    get() = LocalJaasBottomNavClearance.current

  val glassTextColors: ResolvedGlassTextColors
    @Composable
    get() = LocalJaasGlassTextColors.current

  val nestingDepth: Int
    @Composable
    get() = LocalGlassNestingDepth.current
}

private val ExpressiveLightColorScheme = lightColorScheme(
  primary = ExpressivePrimary,
  onPrimary = ExpressiveOnPrimary,
  primaryContainer = ExpressivePrimaryContainer,
  onPrimaryContainer = ExpressiveOnPrimaryContainer,
  secondary = ExpressiveSecondary,
  onSecondary = ExpressiveOnSecondary,
  secondaryContainer = ExpressiveSurfaceContainerHigh,
  onSecondaryContainer = ExpressiveOnBackground,
  tertiary = TealWaitingLight,
  onTertiary = Color.White,
  background = ExpressiveBackground,
  onBackground = ExpressiveOnBackground,
  surface = ExpressiveSurface,
  onSurface = ExpressiveOnSurface,
  surfaceVariant = ExpressiveSurfaceContainer,
  onSurfaceVariant = ExpressiveOnSurfaceVariant,
  surfaceContainerLowest = ExpressiveSurfaceContainerLow,
  surfaceContainerLow = ExpressiveSurfaceContainerLow,
  surfaceContainer = ExpressiveSurfaceContainer,
  surfaceContainerHigh = ExpressiveSurfaceContainerHigh,
  surfaceContainerHighest = ExpressiveSurfaceContainerHighest,
  outline = ExpressiveOutline,
  outlineVariant = ExpressiveOutlineVariant,
  error = ErrorLight,
  onError = Color.White,
  errorContainer = ErrorContainerLight,
  onErrorContainer = OnErrorContainerLight
)

private val ExpressiveDarkColorScheme = darkColorScheme(
  primary = DarkPrimary,
  onPrimary = DarkOnPrimary,
  primaryContainer = DarkPrimaryContainer,
  onPrimaryContainer = DarkOnPrimaryContainer,
  secondary = DarkSecondary,
  onSecondary = DarkOnSecondary,
  secondaryContainer = DarkSurfaceContainerHigh,
  onSecondaryContainer = DarkOnSurface,
  tertiary = TealWaitingDark,
  onTertiary = Color.Black,
  background = DarkBackground,
  onBackground = DarkOnBackground,
  surface = DarkSurface,
  onSurface = DarkOnSurface,
  surfaceVariant = DarkSurfaceContainer,
  onSurfaceVariant = DarkOnSurfaceVariant,
  surfaceContainerLowest = DarkBackground,
  surfaceContainerLow = DarkSurfaceContainerLow,
  surfaceContainer = DarkSurfaceContainer,
  surfaceContainerHigh = DarkSurfaceContainerHigh,
  surfaceContainerHighest = DarkSurfaceContainerHighest,
  outline = DarkOutline,
  outlineVariant = DarkOutlineVariant,
  error = ErrorDark,
  onError = Color(0xFF690005),
  errorContainer = ErrorContainerDark,
  onErrorContainer = OnErrorContainerDark
)

val ExpressiveShapes = Shapes(
  extraSmall = RoundedCornerShape(10.dp),
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = false,
  themeMode: String = "SINGLE",
  primaryColorHex: String = "#4B0082",
  secondaryColorHex: String = "#6B2EB8",
  glassTransparency: Float = 0.15f,
  backgroundBlur: Float = 12f,
  glassBorderIntensity: Float = 0.32f,
  backgroundTintIntensity: Float = 0.0f,
  accentSaturation: Float = 1.0f,
  accentVibrance: Float = 1.0f,
  adaptiveGlassAccent: Boolean = true,
  glassReducedEffects: Boolean = false,
  glassGlowEnabled: Boolean = true,
  glassGlowStrength: Float = 0.65f,
  glassReflectionEnabled: Boolean = true,
  glassReflectionIntensity: Float = 0.36f,
  appearanceConfig: AppearanceStudioConfig = AppearanceStudioConfig(),
  content: @Composable () -> Unit
) {
  val cleanConfig = remember(appearanceConfig) { appearanceConfig.sanitize() }
  val rawPrimary = parseHexColor(primaryColorHex, if (darkTheme) DarkPrimary else ExpressivePrimary)
  val rawSecondary = if (themeMode == "DUAL") {
    parseHexColor(secondaryColorHex, if (darkTheme) DarkSecondary else ExpressiveSecondary)
  } else {
    rawPrimary.copy(red = (rawPrimary.red * 1.15f).coerceIn(0f, 1f), blue = (rawPrimary.blue * 1.2f).coerceIn(0f, 1f))
  }

  val primaryColor = adjustColorSaturationAndVibrance(rawPrimary, accentSaturation, accentVibrance)
  val secondaryColor = adjustColorSaturationAndVibrance(rawSecondary, accentSaturation, accentVibrance)

  val baseColorScheme = if (darkTheme) ExpressiveDarkColorScheme else ExpressiveLightColorScheme
  val baseExtendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

  val defaultBaseBg = if (darkTheme) DarkBackground else ExpressiveBackground
  val configuredBg = cleanConfig.backgroundColorHex.takeIf { it.isNotBlank() }?.let { parseHexColor(it, defaultBaseBg) }
  val baseBg = when {
    cleanConfig.backgroundType == AppBackgroundType.SOLID_COLOR.id && configuredBg != null -> configuredBg
    cleanConfig.backgroundType == AppBackgroundType.GRADIENT.id -> parseHexColor(cleanConfig.gradientStartHex, configuredBg ?: defaultBaseBg)
    cleanConfig.backgroundType == AppBackgroundType.PRESET.id -> parseHexColor(BackgroundPreset.fromId(cleanConfig.presetId).startHex, configuredBg ?: defaultBaseBg)
    configuredBg != null -> configuredBg
    else -> defaultBaseBg
  }
  val finalBg = if (backgroundTintIntensity > 0f && cleanConfig.backgroundColorHex.isBlank()) {
    blendColors(baseBg, primaryColor, backgroundTintIntensity * 0.1f)
  } else {
    baseBg
  }

  val isDefaultPrimary = (!darkTheme && primaryColor == ExpressivePrimary) || (darkTheme && primaryColor == DarkPrimary)
  val resolvedPrimaryContainer = when {
    isDefaultPrimary -> baseColorScheme.primaryContainer
    else -> blendColors(baseBg, primaryColor, if (darkTheme) 0.24f else 0.16f)
  }
  val resolvedOnPrimaryContainer = when {
    isDefaultPrimary -> baseColorScheme.onPrimaryContainer
    else -> ensureContainerTextContrast(
      accent = primaryColor,
      container = resolvedPrimaryContainer,
      darkTheme = darkTheme
    )
  }

  val isDefaultSecondary = themeMode != "DUAL" && isDefaultPrimary
  val resolvedSecondaryContainer = when {
    isDefaultSecondary -> baseColorScheme.secondaryContainer
    else -> blendColors(baseBg, secondaryColor, if (darkTheme) 0.22f else 0.14f)
  }
  val resolvedOnSecondaryContainer = when {
    isDefaultSecondary -> baseColorScheme.onSecondaryContainer
    else -> ensureContainerTextContrast(
      accent = secondaryColor,
      container = resolvedSecondaryContainer,
      darkTheme = darkTheme
    )
  }

  val customTextColor = cleanConfig.textColorHex.takeIf { it.isNotBlank() }?.let { parseHexColor(it, baseColorScheme.onSurface) }
  val customIconColor = cleanConfig.iconColorHex.takeIf { it.isNotBlank() }?.let { parseHexColor(it, baseColorScheme.onSurfaceVariant) }
  val customNavActiveColor = cleanConfig.navActiveColorHex.takeIf { it.isNotBlank() }?.let { parseHexColor(it, primaryColor) }

  val colorScheme = baseColorScheme.copy(
    primary = primaryColor,
    onPrimary = bestContrastOnColor(primaryColor),
    primaryContainer = resolvedPrimaryContainer,
    onPrimaryContainer = resolvedOnPrimaryContainer,
    secondary = secondaryColor,
    onSecondary = bestContrastOnColor(secondaryColor),
    secondaryContainer = resolvedSecondaryContainer,
    onSecondaryContainer = resolvedOnSecondaryContainer,
    background = finalBg,
    surface = finalBg,
    onBackground = customTextColor ?: baseColorScheme.onBackground,
    onSurface = customTextColor ?: baseColorScheme.onSurface,
    onSurfaceVariant = customIconColor ?: baseColorScheme.onSurfaceVariant
  )

  val isGlassTheme = true
  val clampedTransparency = glassTransparency.coerceIn(0.05f, 0.45f)
  val opacityFraction = glassTransparencyToOpacityFraction(clampedTransparency)
  val rawGlassAlpha = computeGlassSurfaceAlpha(
    opacityFraction = opacityFraction,
    isDark = darkTheme,
    elevated = false,
    reducedEffects = glassReducedEffects
  )
  val rawGlassElevatedAlpha = computeGlassSurfaceAlpha(
    opacityFraction = opacityFraction,
    isDark = darkTheme,
    elevated = true,
    reducedEffects = glassReducedEffects
  )
  // Calibrate surface alpha so AMOLED dark glass feels genuinely translucent & frosted over the violet refraction backdrop
  val glassAlphaVal = (rawGlassAlpha * if (darkTheme) 0.56f else 0.78f)
    .coerceIn(if (darkTheme) 0.26f else 0.42f, if (glassReducedEffects) 0.92f else if (darkTheme) 0.64f else 0.86f)
  val glassElevatedAlpha = (rawGlassElevatedAlpha * if (darkTheme) 0.68f else 0.86f)
    .coerceIn(if (darkTheme) 0.36f else 0.50f, if (glassReducedEffects) 0.96f else if (darkTheme) 0.76f else 0.92f)
  val tintMix = (backgroundTintIntensity * if (darkTheme) 0.20f else 0.12f).coerceIn(0f, 0.24f)
  val customGlassTint = cleanConfig.glassTintColorHex.takeIf { it.isNotBlank() }?.let { parseHexColor(it, primaryColor) }
  val tintTargetColor = customGlassTint ?: primaryColor
  val baseGlassSurf = if (darkTheme) Color(0xFF0A0612) else ExpressiveSurfaceContainerLow
  val baseGlassElevated = if (darkTheme) Color(0xFF140B22) else ExpressiveSurfaceContainer
  val effectiveTintMix = if (customGlassTint != null) tintMix.coerceAtLeast(if (darkTheme) 0.16f else 0.10f) else tintMix
  val glassSurf = (if (effectiveTintMix > 0f) blendColors(baseGlassSurf, tintTargetColor, effectiveTintMix) else baseGlassSurf)
    .copy(alpha = glassAlphaVal)
  val glassElevated = (if (effectiveTintMix > 0f) blendColors(baseGlassElevated, tintTargetColor, effectiveTintMix) else baseGlassElevated)
    .copy(alpha = glassElevatedAlpha)
  val glassBorderColor = if (adaptiveGlassAccent) {
    primaryColor.copy(alpha = (glassBorderIntensity * if (darkTheme) 0.72f else 0.35f).coerceIn(if (darkTheme) 0.18f else 0.10f, 0.65f))
  } else {
    primaryColor.copy(alpha = glassBorderIntensity.coerceIn(0.14f, 0.68f))
  }

  val colorSchemeWithGlass = colorScheme.copy(
    surfaceContainerLowest = glassSurf.copy(alpha = (glassAlphaVal * 0.80f).coerceIn(0.22f, 0.86f)),
    surfaceContainerLow = glassSurf.copy(alpha = (glassAlphaVal * 0.90f).coerceIn(0.25f, 0.88f)),
    surfaceContainer = glassSurf,
    surfaceContainerHigh = glassElevated,
    surfaceContainerHighest = glassElevated.copy(alpha = (glassElevatedAlpha + 0.06f).coerceAtMost(0.92f))
  )

  val resolvedHeroContainer = when {
    isDefaultPrimary -> baseExtendedColors.heroContainer
    darkTheme -> blendColors(DarkBackground, primaryColor, 0.36f)
    else -> primaryColor
  }
  val resolvedHeroOnContainer = when {
    isDefaultPrimary -> baseExtendedColors.heroOnContainer
    else -> bestContrastOnColor(resolvedHeroContainer)
  }
  val resolvedHeroMuted = when {
    isDefaultPrimary -> baseExtendedColors.heroMutedText
    else -> resolvedHeroOnContainer.copy(alpha = 0.86f)
  }
  val resolvedHeroWave = when {
    isDefaultPrimary -> baseExtendedColors.heroWave
    else -> blendColors(resolvedHeroContainer, resolvedHeroOnContainer, 0.55f)
  }
  val resolvedHeroBadge = when {
    isDefaultPrimary -> baseExtendedColors.heroBadge
    else -> blendColors(resolvedHeroContainer, resolvedHeroOnContainer, 0.16f)
  }

  val typographyTokens = DefaultJaasTypographyTokens

  val extendedColors = baseExtendedColors.copy(
    heroContainer = resolvedHeroContainer,
    heroOnContainer = resolvedHeroOnContainer,
    heroMutedText = resolvedHeroMuted,
    heroWave = resolvedHeroWave,
    heroBadge = resolvedHeroBadge,
    accentSecondary = secondaryColor,
    glassSurface = glassSurf,
    glassSurfaceElevated = glassElevated,
    glassSurfaceAlpha = glassAlphaVal,
    glassBorder = glassBorderColor,
    glassBorderStrong = primaryColor.copy(alpha = (glassBorderIntensity * 1.5f).coerceAtMost(1f)),
    isDark = darkTheme,
    isGlassTheme = isGlassTheme,
    glassTransparency = glassTransparency,
    backgroundBlur = backgroundBlur,
    glassBorderIntensity = glassBorderIntensity,
    backgroundTintIntensity = backgroundTintIntensity,
    glassGlowEnabled = glassGlowEnabled,
    glassGlowStrength = glassGlowStrength.coerceIn(0f, 1f),
    glassReflectionEnabled = glassReflectionEnabled,
    glassReflectionIntensity = glassReflectionIntensity.coerceIn(0f, 1f),
    navActiveColor = customNavActiveColor,
    customIconColor = customIconColor,
    appearanceConfig = cleanConfig
  )

  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = view.context.findActivity()?.window
      if (window != null) {
        val insetsController = WindowCompat.getInsetsController(window, view)
        insetsController.isAppearanceLightStatusBars = !darkTheme
        insetsController.isAppearanceLightNavigationBars = !darkTheme
      }
    }
  }

  val resolvedGlassTextColors = remember(
    finalBg,
    glassSurf,
    colorScheme.surfaceContainer,
    primaryColor,
    darkTheme,
    isGlassTheme
  ) {
    ResolvedGlassTextColors.resolve(
      backdropColor = finalBg,
      cardSurfaceColor = if (isGlassTheme) glassSurf else colorScheme.surfaceContainer,
      navSurfaceColor = glassSurf,
      primaryAccent = primaryColor,
      darkTheme = darkTheme,
      isGlassTheme = isGlassTheme
    )
  }

  val existingController = LocalJaasBackdropController.current
  val backdropController = existingController ?: remember { JaasBackdropController() }

  CompositionLocalProvider(
    LocalJaasColors provides extendedColors,
    LocalJaasTypography provides typographyTokens,
    LocalJaasSpacing provides JaasSpacingTokens(),
    LocalJaasRadius provides JaasRadiusTokens(),
    LocalJaasIconSize provides JaasIconSizeTokens(),
    LocalJaasElevation provides JaasElevationTokens(),
    LocalJaasGlassAlpha provides JaasGlassAlphaTokens(),
    LocalJaasBackdropController provides backdropController,
    LocalJaasGlassTextColors provides resolvedGlassTextColors,
    LocalGlassReducedEffects provides glassReducedEffects,
    LocalGlassNestingDepth provides 0
  ) {
    MaterialTheme(
      colorScheme = colorSchemeWithGlass,
      typography = ExpressiveTypography,
      shapes = ExpressiveShapes,
      content = content
    )
  }
}

fun parseHexColor(hex: String, defaultColor: Color): Color {
  return try {
    val clean = if (hex.startsWith("#")) hex else "#$hex"
    Color(android.graphics.Color.parseColor(clean))
  } catch (_: Throwable) {
    defaultColor
  }
}

fun isColorDark(color: Color): Boolean {
  return wcagContrastRatio(Color.White, color) >= wcagContrastRatio(Color.Black, color)
}

fun wcagContrastRatio(foreground: Color, background: Color): Float {
  val fgLum = foreground.luminance()
  val bgLum = background.luminance()
  val l1 = max(fgLum, bgLum) + 0.05f
  val l2 = min(fgLum, bgLum) + 0.05f
  return l1 / l2
}

fun bestContrastOnColor(background: Color): Color {
  return if (wcagContrastRatio(Color.White, background) >= wcagContrastRatio(Color.Black, background)) {
    Color.White
  } else {
    Color.Black
  }
}

fun ensureContainerTextContrast(
  accent: Color,
  container: Color,
  darkTheme: Boolean,
  minRatio: Float = 4.5f
): Color {
  if (darkTheme) {
    val whiteRatio = wcagContrastRatio(Color.White, container)
    return if (whiteRatio >= minRatio) Color.White else bestContrastOnColor(container)
  }
  val ratios = listOf(0f, 0.35f, 0.55f, 0.72f, 0.85f)
  for (step in ratios) {
    val candidate = if (step == 0f) accent else blendColors(accent, Color.Black, step)
    if (wcagContrastRatio(candidate, container) >= minRatio) {
      return candidate
    }
  }
  return bestContrastOnColor(container)
}

fun blendColors(color1: Color, color2: Color, ratio: Float): Color {
  val inverseRatio = 1f - ratio
  return Color(
    red = color1.red * inverseRatio + color2.red * ratio,
    green = color1.green * inverseRatio + color2.green * ratio,
    blue = color1.blue * inverseRatio + color2.blue * ratio,
    alpha = color1.alpha * inverseRatio + color2.alpha * ratio
  )
}

fun adjustColorSaturationAndVibrance(color: Color, saturationFactor: Float, vibranceFactor: Float): Color {
  val hsv = floatArrayOf(0f, 1f, 1f)
  android.graphics.Color.RGBToHSV(
    (color.red * 255).toInt(),
    (color.green * 255).toInt(),
    (color.blue * 255).toInt(),
    hsv
  )
  hsv[1] = (hsv[1] * saturationFactor).coerceIn(0f, 1f)
  hsv[2] = (hsv[2] * vibranceFactor).coerceIn(0.1f, 1f)
  val rgbInt = android.graphics.Color.HSVToColor(hsv)
  return Color(rgbInt).copy(alpha = color.alpha)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}
