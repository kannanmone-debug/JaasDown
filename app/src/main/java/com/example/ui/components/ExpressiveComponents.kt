package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JaasTheme

/**
 * Spring-like press scale micro-interaction for Material 3 Expressive surfaces and buttons.
 */
fun Modifier.expressivePressScale(
  interactionSource: MutableInteractionSource,
  pressedScale: Float = 0.97f
): Modifier = composed {
  val isPressed by interactionSource.collectIsPressedAsState()
  val scale by animateFloatAsState(
    targetValue = if (isPressed) pressedScale else 1f,
    animationSpec = spring(
      dampingRatio = Spring.DampingRatioMediumBouncy,
      stiffness = Spring.StiffnessMedium
    ),
    label = "expressive_press_scale"
  )
  graphicsLayer {
    scaleX = scale
    scaleY = scale
  }
}

/**
 * Sleek 7dp Material 3 Expressive linear progress bar with spring animation
 * and a stop indicator dot at the right end of the track.
 */
@Composable
fun ExpressiveLinearProgressBar(
  progress: Float,
  modifier: Modifier = Modifier,
  barColor: Color = MaterialTheme.colorScheme.primary,
  trackColor: Color = JaasTheme.colors.track,
  barHeight: Dp = 7.dp,
  showStopDot: Boolean = true
) {
  val animatedProgress by animateFloatAsState(
    targetValue = progress.coerceIn(0f, 1f),
    animationSpec = spring(
      dampingRatio = Spring.DampingRatioNoBouncy,
      stiffness = Spring.StiffnessMediumLow
    ),
    label = "expressive_progress"
  )
  val animatedColor by animateColorAsState(
    targetValue = barColor,
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "expressive_progress_color"
  )

  Canvas(
    modifier = modifier
      .fillMaxWidth()
      .height(barHeight)
  ) {
    val h = size.height
    val w = size.width
    val radius = h / 2f
    val corner = CornerRadius(radius, radius)
    val gapPx = 4.dp.toPx()

    when {
      animatedProgress <= 0.005f -> {
        drawRoundRect(
          color = trackColor,
          topLeft = Offset.Zero,
          size = Size(w, h),
          cornerRadius = corner
        )
      }
      animatedProgress >= 0.995f -> {
        drawRoundRect(
          color = animatedColor,
          topLeft = Offset.Zero,
          size = Size(w, h),
          cornerRadius = corner
        )
      }
      else -> {
        val fillWidth = (w * animatedProgress).coerceAtLeast(h).coerceAtMost(w)
        drawRoundRect(
          color = animatedColor,
          topLeft = Offset.Zero,
          size = Size(fillWidth, h),
          cornerRadius = corner
        )
        val trackStart = fillWidth + gapPx
        val remainingWidth = w - trackStart
        if (remainingWidth > 0f) {
          val trackRadius = minOf(radius, remainingWidth / 2f)
          drawRoundRect(
            color = trackColor,
            topLeft = Offset(trackStart, 0f),
            size = Size(remainingWidth, h),
            cornerRadius = CornerRadius(trackRadius, trackRadius)
          )
        }
      }
    }

    // Stop dot at the end of the track (only when not 100% covered)
    if (showStopDot && animatedProgress < 0.97f) {
      val dotRadius = (h * 0.24f).coerceAtLeast(1.75.dp.toPx())
      val dotCenterX = (w - h / 2f).coerceAtLeast(dotRadius)
      if (w * animatedProgress + gapPx < dotCenterX - dotRadius) {
        drawCircle(
          color = animatedColor,
          radius = dotRadius,
          center = Offset(dotCenterX, h / 2f)
        )
      }
    }
  }
}

/**
 * Thick 16dp Material 3 Expressive slider with rounded track, stop dot, and crisp thumb.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveThickSlider(
  value: Float,
  onValueChange: (Float) -> Unit,
  valueRange: ClosedFloatingPointRange<Float>,
  modifier: Modifier = Modifier,
  steps: Int = 0
) {
  val activeColor = MaterialTheme.colorScheme.primary
  val trackColor = JaasTheme.colors.track
  val interactionSource = remember { MutableInteractionSource() }

  Slider(
    value = value,
    onValueChange = onValueChange,
    valueRange = valueRange,
    steps = steps,
    interactionSource = interactionSource,
    modifier = modifier.fillMaxWidth(),
    thumb = {
      Box(
        modifier = Modifier
          .size(width = 4.dp, height = 22.dp)
          .clip(RoundedCornerShape(50))
          .background(activeColor)
      )
    },
    track = { sliderState ->
      val rangeSpan = (sliderState.valueRange.endInclusive - sliderState.valueRange.start).coerceAtLeast(0.0001f)
      val fraction = ((sliderState.value - sliderState.valueRange.start) / rangeSpan).coerceIn(0f, 1f)
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(10.dp)
      ) {
        val h = size.height
        val w = size.width
        val corner = CornerRadius(h / 2f, h / 2f)
        drawRoundRect(
          color = trackColor,
          topLeft = Offset.Zero,
          size = Size(w, h),
          cornerRadius = corner
        )
        val activeW = (w * fraction).coerceAtLeast(if (fraction > 0f) h else 0f)
        if (activeW > 0f) {
          drawRoundRect(
            color = activeColor,
            topLeft = Offset.Zero,
            size = Size(activeW.coerceAtMost(w), h),
            cornerRadius = corner
          )
        }
        if (fraction < 0.96f) {
          drawCircle(
            color = activeColor,
            radius = 2.dp.toPx(),
            center = Offset(w - h / 2f, h / 2f)
          )
        }
      }
    }
  )
}

/**
 * Material 3 Switch styled per spec:
 * On = purple track with white thumb; Off = outlined grey.
 */
@Composable
fun ExpressiveSwitch(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier
) {
  Switch(
    checked = checked,
    onCheckedChange = onCheckedChange,
    modifier = modifier,
    colors = SwitchDefaults.colors(
      checkedThumbColor = Color.White,
      checkedTrackColor = MaterialTheme.colorScheme.primary,
      checkedBorderColor = MaterialTheme.colorScheme.primary,
      uncheckedThumbColor = MaterialTheme.colorScheme.outline,
      uncheckedTrackColor = JaasTheme.colors.glassSurfaceElevated,
      uncheckedBorderColor = JaasTheme.colors.glassBorder
    )
  )
}

/**
 * Material 3 Expressive Tonal/Filled Chip with 12dp radius and >= 48dp touch target.
 */
@Composable
fun ExpressiveChip(
  selected: Boolean,
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  leadingIcon: ImageVector? = null
) {
  val interactionSource = remember { MutableInteractionSource() }
  val colors = JaasTheme.colors
  val bgColor by animateColorAsState(
    targetValue = if (selected) {
      MaterialTheme.colorScheme.primary.copy(alpha = if (colors.isDark) 0.88f else 1f)
    } else {
      if (colors.isDark) colors.glassSurfaceElevated else colors.surfaceContainerHigh
    },
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "chip_bg"
  )
  val contentColor by animateColorAsState(
    targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "chip_fg"
  )
  val border = if (colors.isGlassTheme) {
    BorderStroke(
      width = JaasTheme.elevation.glassBorderWidth,
      color = if (selected) Color.White.copy(alpha = if (colors.isDark) 0.34f else 0.18f) else colors.glassBorder
    )
  } else {
    null
  }

  Surface(
    onClick = onClick,
    interactionSource = interactionSource,
    shape = RoundedCornerShape(10.dp),
    color = bgColor,
    border = border,
    modifier = modifier
      .minimumInteractiveComponentSize()
      .expressivePressScale(interactionSource, pressedScale = 0.95f)
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      if (leadingIcon != null) {
        Icon(
          imageVector = leadingIcon,
          contentDescription = null,
          tint = contentColor,
          modifier = Modifier.size(14.dp)
        )
      }
      Text(
        text = label,
        style = JaasTheme.typography.secondary,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}

/**
 * Connected Expressive Button Group:
 * Selected = purple fill, fully rounded pill; Others = squarer (12dp) on #ECE5F5.
 */
@Composable
fun ExpressiveConnectedButtonGroup(
  options: List<String>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    options.forEachIndexed { index, title ->
      val selected = index == selectedIndex
      val interactionSource = remember { MutableInteractionSource() }
      val bgColor by animateColorAsState(
        targetValue = if (selected) {
          MaterialTheme.colorScheme.primary.copy(alpha = if (JaasTheme.colors.isDark) 0.88f else 1f)
        } else {
          if (JaasTheme.colors.isDark) JaasTheme.colors.glassSurfaceElevated else JaasTheme.colors.surfaceContainerHigh
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "connected_btn_bg"
      )
      val fgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "connected_btn_fg"
      )
      val shape = when {
        selected -> RoundedCornerShape(50)
        index == 0 -> RoundedCornerShape(topStart = 19.dp, bottomStart = 19.dp, topEnd = 8.dp, bottomEnd = 8.dp)
        index == options.lastIndex -> RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 19.dp, bottomEnd = 19.dp)
        else -> RoundedCornerShape(8.dp)
      }

      Box(
        modifier = Modifier
          .weight(1f)
          .heightIn(min = 48.dp)
          .expressivePressScale(interactionSource, pressedScale = 0.96f),
        contentAlignment = Alignment.Center
      ) {
        Surface(
          onClick = { onSelect(index) },
          interactionSource = interactionSource,
          shape = shape,
          color = bgColor,
          border = if (JaasTheme.colors.isGlassTheme) {
            BorderStroke(
              JaasTheme.elevation.glassBorderWidth,
              if (selected) Color.White.copy(alpha = 0.30f) else JaasTheme.colors.glassBorder
            )
          } else null,
          tonalElevation = 0.dp,
          shadowElevation = 0.dp,
          modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 6.dp)
          ) {
            Text(
              text = title,
              style = JaasTheme.typography.button,
              color = fgColor,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      }
    }
  }
}

/**
 * Round tonal icon button enforcing >= 48dp touch target.
 */
@Composable
fun ExpressiveRoundTonalIconButton(
  onClick: () -> Unit,
  icon: ImageVector,
  contentDescription: String,
  modifier: Modifier = Modifier,
  containerColor: Color = JaasTheme.colors.surfaceContainerHigh,
  contentColor: Color = MaterialTheme.colorScheme.primary
) {
  val interactionSource = remember { MutableInteractionSource() }
  IconButton(
    onClick = onClick,
    interactionSource = interactionSource,
    modifier = modifier
      .size(48.dp)
      .expressivePressScale(interactionSource, pressedScale = 0.92f)
  ) {
    Box(
      modifier = Modifier
        .size(36.dp)
        .clip(CircleShape)
        .background(containerColor),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = contentColor,
        modifier = Modifier.size(18.dp)
      )
    }
  }
}

/**
 * Tonal squircle icon button enforcing >= 48dp touch target.
 */
@Composable
fun ExpressiveTonalSquircleButton(
  onClick: () -> Unit,
  icon: ImageVector,
  contentDescription: String,
  modifier: Modifier = Modifier,
  containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
  contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
  val interactionSource = remember { MutableInteractionSource() }
  IconButton(
    onClick = onClick,
    interactionSource = interactionSource,
    modifier = modifier
      .size(48.dp)
      .expressivePressScale(interactionSource, pressedScale = 0.92f)
  ) {
    Box(
      modifier = Modifier
        .size(38.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(containerColor),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = contentColor,
        modifier = Modifier.size(19.dp)
      )
    }
  }
}
