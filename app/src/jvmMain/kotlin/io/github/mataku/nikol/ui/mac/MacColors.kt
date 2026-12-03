package io.github.mataku.nikol.ui.mac

import io.github.mataku.nikol.ui.Corners
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.terminal.Theme

class MacColors(
  val background: Color,
  val text: Color,
  val mutedText: Color,
  val border: Color,
  val accent: Color,
  val warning: Color,
  val outline: Color = border,
  val focusOutline: Color = accent,
) {
  val isDark: Boolean get() = background.luminance() < 0.5f

  /** The text drawn over an [accent] fill. */
  // White on any accent would leave a light fill such as a neon cyan or pink unreadable, so the shade follows the fill.
  val onAccent: Color = if (accent.luminance() > ON_ACCENT_DARK_ABOVE) Color.Black else Color.White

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
      )
    }

    private fun opaque(rgb: Int) = Color(0xFF000000.toInt() or rgb)
  }
}

// Not the shade with the higher contrast ratio, which would turn the text on macOS's blue (luminance 0.24) black, unlike macOS.
private const val ON_ACCENT_DARK_ABOVE = 0.26f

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

internal fun Modifier.buttonSurface(colors: MacColors, fill: Color): Modifier = if (colors.isDark) {
  background(fill, ControlShape)
} else {
  shadow(1.dp, ControlShape, clip = false).background(fill, ControlShape).border(0.5.dp, LightBorder, ControlShape)
}
