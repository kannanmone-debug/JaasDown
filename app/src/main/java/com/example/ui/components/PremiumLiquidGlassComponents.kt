package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GlassContrastResolver
import com.example.ui.theme.JaasTheme
import com.example.ui.theme.LocalGlassNestingDepth
import com.example.ui.theme.dampenNestedBorderAlpha
import com.example.ui.theme.dampenNestedGlassAlpha
import com.example.ui.theme.liquidGlassSurfaceDecoration

enum class PremiumButtonStyle {
  Primary,
  Glass
}

enum class PremiumStatusTone {
  Neutral,
  Active,
  Success,
  Error,
  Waiting
}

/**
 * Tonal Material 3 Expressive container card with Liquid Glass support, nested glass depth
 * protection, directional specular sheen, subtle inner accent glow, and gradient rim borders.
 */
@Composable
fun PremiumGlassCard(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(JaasTheme.radius.card),
  elevated: Boolean = false,
  highlighted: Boolean = false,
  onClick: (() -> Unit)? = null,
  contentPadding: PaddingValues = PaddingValues(JaasTheme.spacing.cardPadding),
  content: @Composable ColumnScope.() -> Unit
) {
  val colors = JaasTheme.colors
  val elevation = JaasTheme.elevation
  val nestingDepth = LocalGlassNestingDepth.current
  val isNested = nestingDepth > 0
  val interactionSource = remember { MutableInteractionSource() }

  val baseGlassColor = if (highlighted || elevated) colors.glassSurfaceElevated else colors.glassSurface
  val containerColor = when {
    colors.isGlassTheme -> {
      val effectiveAlpha = if (isNested) {
        dampenNestedGlassAlpha(baseGlassColor.alpha, nestingDepth)
      } else {
        baseGlassColor.alpha
      }
      baseGlassColor.copy(alpha = effectiveAlpha)
    }
    highlighted -> {
      val highlightAlpha = when {
        isNested && colors.isDark -> 0.28f
        isNested -> 0.36f
        colors.isDark -> 0.40f
        else -> 0.55f
      }
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = highlightAlpha)
    }
    else -> {
      if (isNested) {
        colors.surfaceContainer.copy(alpha = if (colors.isDark) 0.68f else 0.78f)
      } else {
        colors.surfaceContainer
      }
    }
  }

  val border = when {
    highlighted -> {
      val alpha = if (isNested) dampenNestedBorderAlpha(0.46f, nestingDepth) else 0.46f
      val topHl = if (colors.isDark) 0.42f else 0.55f
      BorderStroke(
        width = elevation.glassBorderWidth,
        brush = Brush.linearGradient(
          colors = listOf(
            Color.White.copy(alpha = if (isNested) dampenNestedBorderAlpha(topHl, nestingDepth) else topHl),
            MaterialTheme.colorScheme.primary.copy(alpha = alpha),
            colors.accentSecondary.copy(alpha = alpha * 0.72f)
          ),
          start = Offset.Zero,
          end = Offset(640f, 640f)
        )
      )
    }
    colors.isGlassTheme -> {
      val baseBorderAlpha = colors.glassBorder.alpha.coerceIn(0.10f, 0.62f)
      val rimTopAlpha = if (colors.isDark) {
        (0.24f + baseBorderAlpha * 0.44f).coerceIn(0.20f, 0.48f)
      } else {
        (0.36f + baseBorderAlpha * 0.30f).coerceIn(0.28f, 0.62f)
      }
      val effectiveTop = if (isNested) dampenNestedBorderAlpha(rimTopAlpha, nestingDepth) else rimTopAlpha
      val effectiveAccent = if (isNested) dampenNestedBorderAlpha(baseBorderAlpha, nestingDepth) else baseBorderAlpha
      BorderStroke(
        width = elevation.glassBorderWidth,
        brush = Brush.linearGradient(
          colors = listOf(
            Color.White.copy(alpha = effectiveTop),
            colors.glassBorder.copy(alpha = effectiveAccent),
            colors.accentSecondary.copy(alpha = (effectiveAccent * 0.68f).coerceIn(0f, 0.44f))
          ),
          start = Offset.Zero,
          end = Offset(640f, 640f)
        )
      )
    }
    colors.isDark -> {
      val alpha = if (isNested) 0.16f else 0.28f
      BorderStroke(elevation.glassBorderWidth, colors.glassBorder.copy(alpha = alpha))
    }
    else -> null
  }

  val glassEffectMod = if (colors.isGlassTheme) {
    Modifier.liquidGlassSurfaceDecoration(
      shape = shape,
      accentColor = MaterialTheme.colorScheme.primary,
      isDark = colors.isDark,
      glowAlpha = when {
        isNested -> 0f
        highlighted || elevated -> if (colors.isDark) 0.16f else 0.08f
        else -> if (colors.isDark) 0.11f else 0.04f
      },
      specularIntensity = if (colors.isDark) 0.28f else 0.30f,
      nestingDepth = nestingDepth
    )
  } else {
    Modifier
  }

  val cardContent: @Composable () -> Unit = {
    CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .then(glassEffectMod)
          .padding(contentPadding),
        content = content
      )
    }
  }

  if (onClick != null) {
    Surface(
      onClick = onClick,
      interactionSource = interactionSource,
      shape = shape,
      color = containerColor,
      tonalElevation = elevation.none,
      shadowElevation = elevation.none,
      border = border,
      modifier = modifier
        .fillMaxWidth()
        .expressivePressScale(interactionSource, pressedScale = 0.985f)
    ) {
      cardContent()
    }
  } else {
    Surface(
      shape = shape,
      color = containerColor,
      tonalElevation = elevation.none,
      shadowElevation = elevation.none,
      border = border,
      modifier = modifier.fillMaxWidth()
    ) {
      cardContent()
    }
  }
}

/**
 * Tactile tonal or primary filled Material 3 Expressive button meeting >= 48dp touch target,
 * with nested glass protection and WCAG AA contrast resolution.
 */
@Composable
fun PremiumGlassButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  style: PremiumButtonStyle = PremiumButtonStyle.Primary,
  leadingIcon: ImageVector? = null,
  enabled: Boolean = true,
  shape: Shape = RoundedCornerShape(JaasTheme.radius.button)
) {
  val colors = JaasTheme.colors
  val glassText = JaasTheme.glassTextColors
  val nestingDepth = LocalGlassNestingDepth.current
  val isNested = nestingDepth > 0
  val interactionSource = remember { MutableInteractionSource() }

  val targetContainer = when (style) {
    PremiumButtonStyle.Primary -> MaterialTheme.colorScheme.primary
    PremiumButtonStyle.Glass -> if (colors.isGlassTheme) {
      val base = colors.glassSurfaceElevated
      base.copy(alpha = if (isNested) dampenNestedGlassAlpha(base.alpha, nestingDepth) else base.alpha)
    } else {
      colors.surfaceContainerHigh
    }
  }
  val targetContent = when (style) {
    PremiumButtonStyle.Primary -> GlassContrastResolver.ensureWcagContrast(
      candidate = MaterialTheme.colorScheme.onPrimary,
      background = MaterialTheme.colorScheme.primary,
      minRatio = 4.5f
    )
    PremiumButtonStyle.Glass -> if (colors.isGlassTheme) {
      glassText.onGlassSurface
    } else {
      GlassContrastResolver.ensureWcagContrast(
        candidate = MaterialTheme.colorScheme.onSurface,
        background = targetContainer,
        minRatio = 4.5f
      )
    }
  }
  val borderStroke = when {
    style == PremiumButtonStyle.Glass && colors.isGlassTheme -> {
      val baseAlpha = colors.glassBorder.alpha.coerceIn(0.14f, 0.78f)
      val rimTop = if (colors.isDark) 0.38f else 0.65f
      BorderStroke(
        width = JaasTheme.elevation.glassBorderWidth,
        brush = Brush.linearGradient(
          colors = listOf(
            Color.White.copy(alpha = if (isNested) dampenNestedBorderAlpha(rimTop, nestingDepth) else rimTop),
            colors.glassBorder.copy(alpha = if (isNested) dampenNestedBorderAlpha(baseAlpha, nestingDepth) else baseAlpha),
            colors.accentSecondary.copy(alpha = if (isNested) dampenNestedBorderAlpha(baseAlpha * 0.65f, nestingDepth) else baseAlpha * 0.65f)
          )
        )
      )
    }
    style == PremiumButtonStyle.Primary && colors.isDark -> {
      BorderStroke(
        width = JaasTheme.elevation.glassBorderWidth,
        brush = Brush.verticalGradient(
          colors = listOf(
            Color.White.copy(alpha = 0.40f),
            Color.Transparent
          )
        )
      )
    }
    else -> null
  }
  val buttonGlassDeco = if (style == PremiumButtonStyle.Glass && colors.isGlassTheme) {
    Modifier.liquidGlassSurfaceDecoration(
      shape = shape,
      accentColor = MaterialTheme.colorScheme.primary,
      isDark = colors.isDark,
      glowAlpha = if (colors.isDark && !isNested) 0.08f else 0f,
      specularIntensity = if (colors.isDark) 0.24f else 0.24f,
      nestingDepth = nestingDepth
    )
  } else {
    Modifier
  }

  Surface(
    onClick = onClick,
    enabled = enabled,
    interactionSource = interactionSource,
    shape = shape,
    color = if (enabled) targetContainer else targetContainer.copy(alpha = 0.45f),
    contentColor = if (enabled) targetContent else targetContent.copy(alpha = 0.55f),
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    border = borderStroke,
    modifier = modifier
      .heightIn(min = 48.dp)
      .expressivePressScale(interactionSource, pressedScale = 0.97f)
  ) {
    CompositionLocalProvider(LocalGlassNestingDepth provides nestingDepth + 1) {
      Row(
        modifier = Modifier
          .then(buttonGlassDeco)
          .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
      ) {
        if (leadingIcon != null) {
          Icon(
            imageVector = leadingIcon,
            contentDescription = null,
            modifier = Modifier.size(JaasTheme.iconSize.sm)
          )
        }
        Text(
          text = text,
          style = JaasTheme.typography.button,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
  }
}

/**
 * Tonal icon button enforcing >= 48dp accessible touch target.
 * Renders a 48dp squircle (16dp radius) when [isSquircle] is true, or a 40dp round tonal pill otherwise.
 */
@Composable
fun PremiumGlassIconButton(
  onClick: () -> Unit,
  icon: ImageVector,
  contentDescription: String,
  modifier: Modifier = Modifier,
  selected: Boolean = false,
  enabled: Boolean = true,
  isSquircle: Boolean = false
) {
  val colors = JaasTheme.colors
  val glassText = JaasTheme.glassTextColors
  val nestingDepth = LocalGlassNestingDepth.current
  val isNested = nestingDepth > 0
  val interactionSource = remember { MutableInteractionSource() }
  val shape = if (isSquircle) RoundedCornerShape(JaasTheme.radius.chip) else CircleShape

  val glassIconBg = if (isNested) {
    colors.glassSurfaceElevated.copy(alpha = dampenNestedGlassAlpha(colors.glassSurfaceElevated.alpha, nestingDepth))
  } else {
    colors.glassSurfaceElevated
  }
  val bgColor by animateColorAsState(
    targetValue = when {
      selected -> MaterialTheme.colorScheme.primaryContainer
      colors.isGlassTheme -> glassIconBg
      else -> colors.surfaceContainerHigh
    },
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "tonal_icon_bg"
  )
  val rawTint = if (selected) {
    MaterialTheme.colorScheme.onPrimaryContainer
  } else if (colors.isGlassTheme) {
    glassText.secondary
  } else {
    MaterialTheme.colorScheme.onSurfaceVariant
  }
  val tintColor by animateColorAsState(
    targetValue = rawTint,
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "tonal_icon_tint"
  )
  val borderStroke = if (colors.isGlassTheme) {
    val rawBorder = if (selected) colors.glassBorderStrong else colors.glassBorder
    val effectiveBorder = if (isNested && !selected) {
      rawBorder.copy(alpha = dampenNestedBorderAlpha(rawBorder.alpha, nestingDepth))
    } else {
      rawBorder
    }
    BorderStroke(
      width = JaasTheme.elevation.glassBorderWidth,
      color = effectiveBorder
    )
  } else {
    null
  }

  if (isSquircle) {
    Box(
      modifier = modifier
        .size(48.dp)
        .expressivePressScale(interactionSource, pressedScale = 0.94f),
      contentAlignment = Alignment.Center
    ) {
      Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = shape,
        color = if (enabled) bgColor else bgColor.copy(alpha = 0.5f),
        contentColor = if (enabled) tintColor else tintColor.copy(alpha = 0.45f),
        border = borderStroke,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .size(36.dp)
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(JaasTheme.iconSize.md)
          )
        }
      }
    }
  } else {
    IconButton(
      onClick = onClick,
      enabled = enabled,
      interactionSource = interactionSource,
      modifier = modifier
        .size(48.dp)
        .expressivePressScale(interactionSource, pressedScale = 0.92f)
    ) {
      Surface(
        shape = shape,
        color = if (enabled) bgColor else bgColor.copy(alpha = 0.5f),
        contentColor = if (enabled) tintColor else tintColor.copy(alpha = 0.45f),
        border = borderStroke,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.size(34.dp)
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(17.dp)
          )
        }
      }
    }
  }
}

/**
 * Semantic tonal status pill chip with AA contrast across all theme modes.
 */
@Composable
fun PremiumStatusChip(
  label: String,
  modifier: Modifier = Modifier,
  tone: PremiumStatusTone = PremiumStatusTone.Neutral,
  leadingIcon: ImageVector? = null,
  showDot: Boolean = false,
  onClick: (() -> Unit)? = null
) {
  val colors = JaasTheme.colors
  val nestingDepth = LocalGlassNestingDepth.current
  val isNested = nestingDepth > 0
  val (rawContainer, rawContent, rawBorder) = when (tone) {
    PremiumStatusTone.Neutral -> Triple(
      if (colors.isGlassTheme) colors.glassSurfaceElevated else colors.surfaceContainerHigh,
      MaterialTheme.colorScheme.onSurfaceVariant,
      colors.glassBorder
    )
    PremiumStatusTone.Active -> Triple(
      MaterialTheme.colorScheme.primaryContainer,
      MaterialTheme.colorScheme.onPrimaryContainer,
      colors.glassBorderStrong
    )
    PremiumStatusTone.Success -> Triple(
      colors.successContainer,
      colors.onSuccessContainer,
      colors.onSuccessContainer.copy(alpha = 0.25f)
    )
    PremiumStatusTone.Error -> Triple(
      colors.errorContainer,
      colors.onErrorContainer,
      colors.onErrorContainer.copy(alpha = 0.25f)
    )
    PremiumStatusTone.Waiting -> Triple(
      colors.tealWaitingContainer,
      colors.tealWaiting,
      colors.tealWaiting.copy(alpha = 0.28f)
    )
  }

  val containerColor = if (colors.isGlassTheme && isNested && tone == PremiumStatusTone.Neutral) {
    rawContainer.copy(alpha = dampenNestedGlassAlpha(rawContainer.alpha, nestingDepth))
  } else {
    rawContainer
  }
  val effectiveSurfaceForContrast = if (containerColor.alpha < 0.99f) {
    GlassContrastResolver.compositeOver(containerColor, MaterialTheme.colorScheme.background)
  } else {
    containerColor
  }
  val contentColor = GlassContrastResolver.ensureWcagContrast(
    candidate = rawContent,
    background = effectiveSurfaceForContrast,
    minRatio = 4.5f
  )
  val borderColor = if (colors.isGlassTheme && isNested) {
    rawBorder.copy(alpha = dampenNestedBorderAlpha(rawBorder.alpha, nestingDepth))
  } else {
    rawBorder
  }

  val border = if (colors.isGlassTheme) {
    BorderStroke(JaasTheme.elevation.glassBorderWidth, borderColor)
  } else {
    null
  }

  val chipShape = RoundedCornerShape(JaasTheme.radius.chip)
  val chipContent: @Composable () -> Unit = {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
      if (leadingIcon != null) {
        Icon(
          imageVector = leadingIcon,
          contentDescription = null,
          tint = contentColor,
          modifier = Modifier.size(12.dp)
        )
      } else if (showDot) {
        Box(
          modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(contentColor)
        )
      }
      Text(
        text = label,
        style = JaasTheme.typography.navLabel,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }

  if (onClick != null) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
      onClick = onClick,
      interactionSource = interactionSource,
      shape = chipShape,
      color = containerColor,
      border = border,
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
      modifier = modifier
        .minimumInteractiveComponentSize()
        .expressivePressScale(interactionSource, pressedScale = 0.95f)
    ) {
      chipContent()
    }
  } else {
    Surface(
      shape = chipShape,
      color = containerColor,
      border = border,
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
      modifier = modifier
    ) {
      chipContent()
    }
  }
}

/**
 * Calm section heading with optional subtitle, leading icon, and trailing action.
 */
@Composable
fun PremiumSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  leadingIcon: ImageVector? = null,
  trailingContent: (@Composable () -> Unit)? = null
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween
  ) {
    Row(
      modifier = Modifier.weight(1f),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      if (leadingIcon != null) {
        Icon(
          imageVector = leadingIcon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(JaasTheme.iconSize.sm)
        )
      }
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = JaasTheme.typography.sectionHeading,
          color = MaterialTheme.colorScheme.onBackground,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        if (!subtitle.isNullOrBlank()) {
          Text(
            text = subtitle,
            style = JaasTheme.typography.secondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }
    }
    if (trailingContent != null) {
      Spacer(modifier = Modifier.width(JaasTheme.spacing.xs))
      trailingContent()
    }
  }
}
