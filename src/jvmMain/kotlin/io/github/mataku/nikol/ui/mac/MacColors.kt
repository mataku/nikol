package io.github.mataku.nikol.ui.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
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
) {
  val isDark: Boolean get() = background.luminance() < 0.5f

  companion object {
    fun from(theme: Theme): MacColors {
      val background = Color(0xFF000000.toInt() or theme.background)
      val text = Color(0xFF000000.toInt() or theme.foreground)
      val dark = background.luminance() < 0.5f
      return MacColors(
        background = background,
        text = text,
        mutedText = text.copy(alpha = 0.6f),
        border = text.copy(alpha = 0.2f),
        accent = if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF),
        warning = Color(0xFF000000.toInt() or theme.agentMarks.blocked),
      )
    }
  }
}

val LocalMacColors = staticCompositionLocalOf { MacColors.from(Theme.DEFAULT) }

internal val ControlShape = RoundedCornerShape(6.dp)
internal val PopupShape = RoundedCornerShape(8.dp)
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
