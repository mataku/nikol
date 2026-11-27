package io.github.mataku.nikol.terminal

class Theme(
  val foreground: Int,
  val background: Int,
  val chrome: Int,
  val cursor: Int,
  val cursorText: Int,
  val composing: Int,
  val ansi: List<Int>,
  val agentMarks: AgentMarkColors,
  val timeline: TimelineColors,
) {
  init {
    require(ansi.size == 16) { "a theme needs 16 ANSI colors" }
  }

  fun palette(): IntArray = IntArray(256) { i ->
    when {
      i < 16 -> ansi[i]

      i < 232 -> {
        val n = i - 16
        (cubeLevel(n / 36) shl 16) or (cubeLevel(n / 6 % 6) shl 8) or cubeLevel(n % 6)
      }

      else -> (8 + (i - 232) * 10) * 0x010101
    }
  }

  private fun cubeLevel(step: Int) = if (step == 0) 0 else 55 + step * 40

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
      timeline = TimelineColors(pending = 0x8A979F, inProgress = 0xF8D85E, blocked = 0xEB5F59, done = 0x68C1F9),
    )
  }
}

class AgentMarkColors(val blocked: Int, val error: Int, val unread: Int, val working: Int, val idle: Int)

class TimelineColors(val pending: Int, val inProgress: Int, val blocked: Int, val done: Int)
