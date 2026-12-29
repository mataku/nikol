package io.github.mataku.nikol.terminal.runtime.engine

enum class KeyAction { RELEASE, PRESS, REPEAT }

/** In the order of GhosttyMouseAction. */
enum class MouseAction { PRESS, RELEASE, MOTION }

enum class MouseButton(val code: Int) {
  LEFT(1),
  RIGHT(2),
  MIDDLE(3),
  WHEEL_UP(4),
  WHEEL_DOWN(5),
}

object KeyMods {
  const val SHIFT = 1
  const val CTRL = 2
  const val ALT = 4
  const val SUPER = 8
}

object GhosttyKey {
  const val UNIDENTIFIED = 0
  const val BACKQUOTE = 1
  const val BACKSLASH = 2
  const val BRACKET_LEFT = 3
  const val BRACKET_RIGHT = 4
  const val COMMA = 5
  const val DIGIT_0 = 6
  const val EQUAL = 16
  const val INTL_RO = 18
  const val INTL_YEN = 19
  const val A = 20
  const val C = 22
  const val MINUS = 46
  const val PERIOD = 47
  const val QUOTE = 48
  const val SEMICOLON = 49
  const val SLASH = 50
  const val BACKSPACE = 53
  const val ENTER = 58
  const val SPACE = 63
  const val TAB = 64
  const val DELETE = 68
  const val END = 69
  const val HELP = 70
  const val HOME = 71
  const val INSERT = 72
  const val PAGE_DOWN = 73
  const val PAGE_UP = 74
  const val ARROW_DOWN = 75
  const val ARROW_LEFT = 76
  const val ARROW_RIGHT = 77
  const val ARROW_UP = 78
  const val NUMPAD_0 = 80
  const val NUMPAD_ADD = 90
  const val NUMPAD_DECIMAL = 95
  const val NUMPAD_DIVIDE = 96
  const val NUMPAD_ENTER = 97
  const val NUMPAD_EQUAL = 98
  const val NUMPAD_MULTIPLY = 104
  const val NUMPAD_SUBTRACT = 107
  const val ESCAPE = 120
  const val F1 = 121
}

data class KeyInput(
  val key: Int,
  val action: KeyAction = KeyAction.PRESS,
  val mods: Int = 0,
  val consumedMods: Int = 0,
  val text: String = "",
  val unshifted: Int = 0,
)
