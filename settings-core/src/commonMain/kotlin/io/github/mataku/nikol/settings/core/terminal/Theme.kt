package io.github.mataku.nikol.settings.core.terminal

import kotlin.math.pow
import kotlin.math.roundToInt

class Theme(
  val foreground: Int,
  val background: Int,
  val chrome: Int,
  val cursor: Int,
  val cursorText: Int,
  val composing: Int,
  val ansi: List<Int>,
  val agentMarks: AgentMarkColors,
  val extended: Map<Int, Int> = emptyMap(),
  val outline: Int? = null,
  val accent: Int? = null,
  val accentDim: Int? = null,
) {
  init {
    require(ansi.size == 16) { "a theme needs 16 ANSI colors" }
    require(extended.keys.all { it in 16..255 }) { "extended colors are 16 to 255" }
  }

  val isDark: Boolean get() = luminance(background) < 0.5f

  fun palette(): IntArray = IntArray(256) { i ->
    when {
      i < 16 -> ansi[i]

      else -> extended[i] ?: computedColor(i)
    }
  }

  companion object {
    val DEFAULT = Theme(
      foreground = 0xECEEF0,
      background = 0x283137,
      chrome = 0x1E272C,
      cursor = 0xEDEEED,
      cursorText = 0x000000,
      composing = 0xECEEF0,
      ansi = listOf(
        0x596D78, 0xEB5F59, 0x8EEDB3, 0xF8D85E, 0x68C1F9, 0xEB5181, 0x8FF8DB, 0xFEFEFE,
        0xB2BDC4, 0xEF9084, 0xC5F4CD, 0xFAE58D, 0x94D5FA, 0xEE86AA, 0xBAFAEB, 0xFEFEFE,
      ),
      agentMarks = AgentMarkColors(blocked = 0xEB5F59, error = 0xA98BF5, unread = 0x68C1F9, working = 0xF8D85E, idle = 0x8A979F),
    )

    val NEON = Theme(
      foreground = 0xECEEF0,
      background = 0x283137,
      chrome = 0x1E272C,
      cursor = 0xFF2BD6,
      cursorText = 0x000000,
      composing = 0xECEEF0,
      ansi = listOf(
        0x596D78, 0xFF4F6E, 0x3DFFA2, 0xFFE53D, 0x3DC8FF, 0xFF2BD6, 0x00E5FF, 0xFEFEFE,
        0xB2BDC4, 0xFF85A0, 0x8CFFC8, 0xFFF08A, 0x8ADCFF, 0xFF7AE6, 0x7AF2FF, 0xFFFFFF,
      ),
      agentMarks = AgentMarkColors(blocked = 0xFF4F6E, error = 0xB57BFF, unread = 0x00E5FF, working = 0xFFE53D, idle = 0x8A979F),
      outline = 0x00E5FF,
      // The icon's pink, darkened: at full brightness it filled whole rows too loudly and needed black text.
      accent = 0xA3238A,
    )

    // The cursor is the text color rather than GitHub Default's own cursor-color and cursor-text, which draw light blue on blue.
    val LIGHT = Theme(
      foreground = 0x1F2328,
      background = 0xF6F8FA,
      chrome = 0xEAEEF2,
      cursor = 0x1F2328,
      cursorText = 0xF6F8FA,
      composing = 0x1F2328,
      ansi = listOf(
        0x24292F, 0xCF222E, 0x116329, 0x4D2D00, 0x0969DA, 0x8250DF, 0x1B7C83, 0x6E7781,
        0x57606A, 0xA40E26, 0x1A7F37, 0x633C01, 0x218BFF, 0xA475F9, 0x3192AA, 0x8C959F,
      ),
      agentMarks = AgentMarkColors(blocked = 0xD1242F, error = 0x8250DF, unread = 0x0969DA, working = 0x9A6700, idle = 0x656D76),
    )

    val DARK = Theme(
      foreground = 0xE6EDF3,
      background = 0x0D1117,
      chrome = 0x161B22,
      cursor = 0xE6EDF3,
      cursorText = 0x0D1117,
      composing = 0xE6EDF3,
      ansi = listOf(
        0x484F58, 0xFF7B72, 0x3FB950, 0xD29922, 0x58A6FF, 0xBC8CFF, 0x39C5CF, 0xB1BAC4,
        0x6E7681, 0xFFA198, 0x56D364, 0xE3B341, 0x79C0FF, 0xD2A8FF, 0x56D4DD, 0xFFFFFF,
      ),
      agentMarks = AgentMarkColors(blocked = 0xF85149, error = 0xA371F7, unread = 0x58A6FF, working = 0xD29922, idle = 0x848D97),
    )
  }
}

data class AgentMarkColors(val blocked: Int, val error: Int, val unread: Int, val working: Int, val idle: Int)

private fun computedColor(i: Int): Int = if (i < 232) {
  val n = i - 16
  (cubeLevel(n / 36) shl 16) or (cubeLevel(n / 6 % 6) shl 8) or cubeLevel(n % 6)
} else {
  (8 + (i - 232) * 10) * 0x010101
}

private fun cubeLevel(step: Int) = if (step == 0) 0 else 55 + step * 40

fun mix(from: Int, to: Int, amount: Float): Int {
  fun channel(shift: Int): Int {
    val a = (from shr shift) and 0xFF
    val b = (to shr shift) and 0xFF
    return (a + (b - a) * amount).roundToInt().coerceIn(0, 255)
  }
  return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}

// Not a plain average of the channels: MacColors decides dark with Compose's Color.luminance(), and the two must agree on which side of 0.5 a color falls.
private fun luminance(rgb: Int): Float {
  fun linear(shift: Int): Double {
    val c = ((rgb shr shift) and 0xFF) / 255.0
    return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
  }
  return (0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)).toFloat()
}
