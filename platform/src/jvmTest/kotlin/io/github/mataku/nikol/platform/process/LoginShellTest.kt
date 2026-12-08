package io.github.mataku.nikol.platform.process

import kotlin.test.Test
import kotlin.test.assertEquals

class LoginShellTest {
  @Test
  fun isTheShellOfTheAccountAndNotOfTheEnvironment() {
    val user = ProcessBuilder("id", "-un").start().inputReader().readText().trim()
    val expected = ProcessBuilder("dscl", ".", "-read", "/Users/$user", "UserShell").start()
      .inputReader().readText().substringAfter("UserShell: ").trim()
    assertEquals(expected, loginShell())
  }
}
