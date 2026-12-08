package io.github.mataku.nikol.ui.core.mac

import io.github.mataku.nikol.ui.core.Corners
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.settings.core.terminal.Theme

class MacColors(
  val background: Color,
  val text: Color,
  val mutedText: Color,
  val border: Color,
  val accent: Color,
  val warning: Color,
  val outline: Color = border,
  val focusOutline: Color = accent,
  accentDim: Color? = null,
) {
  val isDark: Boolean get() = background.luminance() < 0.5f

  /** The fill of a selected row or a lit menu item: the theme's dim accent, or else [accent], darkened when it is bright enough to glare over a whole row. */
  // Not the plain accent when a theme file names no dim one: a bright accent written for the switches would then glare over whole rows.
  val rowFill: Color = accentDim ?: accent.withLuminanceAtMost(ROW_FILL_LUMINANCE_AT_MOST)

  /** The text drawn over [rowFill]. */
  // White on any fill would leave a light one such as a lime or neon cyan unreadable, so the shade follows the fill.
  val onRowFill: Color = readableOn(rowFill)

  /** The text drawn over [accent], such as a prominent button's. */
  val onAccent: Color = readableOn(accent)

  companion object {
    fun from(theme: Theme): MacColors {
      val background = opaque(theme.background)
      val text = opaque(theme.foreground)
      val dark = background.luminance() < 0.5f
      val border = text.copy(alpha = 0.2f)
      val accent = theme.accent?.let(::opaque) ?: if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
      return MacColors(
        background = background,
        text = text,
        mutedText = text.copy(alpha = 0.6f),
        border = border,
        accent = accent,
        warning = opaque(theme.agentMarks.blocked),
        outline = theme.outline?.let(::opaque) ?: border,
        focusOutline = theme.outline?.let(::opaque) ?: accent,
        accentDim = theme.accentDim?.let(::opaque),
      )
    }

    private fun opaque(rgb: Int) = Color(0xFF000000.toInt() or rgb)
  }
}

// Not the shade with the higher contrast ratio, which would turn the text on macOS's blue (luminance 0.24) black, unlike macOS.
private const val ON_FILL_DARK_ABOVE = 0.26f

private fun readableOn(fill: Color): Color = if (fill.luminance() > ON_FILL_DARK_ABOVE) Color.Black else Color.White

// Above macOS's blue (0.24) and Neon's pink, so that they fill rows unchanged, and below a lime such as #C0CA33 (0.54), which glares over a whole row.
private const val ROW_FILL_LUMINANCE_AT_MOST = 0.33f

// Scaled in linear light, where luminance is a weighted sum of the channels, so that the hue stays and the result lands on the limit.
private fun Color.withLuminanceAtMost(limit: Float): Color {
  val current = luminance()
  if (current <= limit) return this
  val linear = convert(ColorSpaces.LinearSrgb)
  val scale = limit / current
  return Color(linear.red * scale, linear.green * scale, linear.blue * scale, alpha, ColorSpaces.LinearSrgb).convert(ColorSpaces.Srgb)
}

val LocalMacColors = staticCompositionLocalOf { MacColors.from(Theme.DEFAULT) }

internal val ControlShape = Corners.controlShape
internal val PopupShape = Corners.surfaceShape
private val LightBorder = Color(0x26000000)

internal fun MacColors.buttonFill(pressed: Boolean): Color = when {
  isDark -> if (pressed) Color(0x1FFFFFFF) else Color(0x2EFFFFFF)
  else -> if (pressed) Color(0xFFE4E4E4) else Color(0xFFFFFFFF)
}

internal fun MacColors.trackFill(): Color = if (isDark) Color(0x1FFFFFFF) else Color(0x14000000)

internal fun MacColors.popupFill(): Color = if (isDark) Color(0xFF2C2C2E) else Color(0xFFECECEC)

internal fun Modifier.buttonSurface(colors: MacColors, fill: Color, shape: Shape = ControlShape): Modifier = if (colors.isDark) {
  background(fill, shape)
} else {
  shadow(1.dp, shape, clip = false).background(fill, shape).border(0.5.dp, LightBorder, shape)
}

internal fun MacColors.accentButtonFill(pressed: Boolean): Color = if (pressed) lerp(accent, Color.Black, 0.15f) else accent
