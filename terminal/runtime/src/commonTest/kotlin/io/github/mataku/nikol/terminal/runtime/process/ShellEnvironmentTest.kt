package io.github.mataku.nikol.terminal.runtime.process

import kotlin.test.Test
import kotlin.test.assertEquals

class ShellEnvironmentTest {
  @Test
  fun replacesTheTerminalIdentityAndKeepsTheRest() {
    val result = shellEnvironment(
      mapOf(
        "PATH" to "/usr/bin",
        "EDITOR" to "vim",
        "SHELL" to "/bin/zsh",
        "TERM" to "xterm-other",
        "TERMINFO" to "/x",
        "TERM_PROGRAM" to "other",
        "TERM_PROGRAM_VERSION" to "1",
      ),
      shell = "/opt/homebrew/bin/fish",
    )
    assertEquals(
      mapOf(
        "PATH" to "/usr/bin",
        "EDITOR" to "vim",
        "SHELL" to "/opt/homebrew/bin/fish",
        "TERM" to "xterm-256color",
        "COLORTERM" to "truecolor",
        "TERM_PROGRAM" to "nikol",
      ),
      result,
    )
  }
}
