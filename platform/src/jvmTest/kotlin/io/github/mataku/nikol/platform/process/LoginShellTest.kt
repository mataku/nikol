package io.github.mataku.nikol.platform.process

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class LoginShellTest {
  @Test
  fun isTheShellOfTheAccountAndNotOfTheEnvironment() {
    val user = ProcessBuilder("id", "-un").start().inputReader().readText().trim()
    // Asked of what the system itself keeps its accounts in, not of getpwuid, which loginShell uses.
    val expected = if (File("/usr/bin/dscl").exists()) {
      ProcessBuilder("dscl", ".", "-read", "/Users/$user", "UserShell").start().inputReader().readText().substringAfter("UserShell: ").trim()
    } else {
      ProcessBuilder("getent", "passwd", user).start().inputReader().readText().trim().substringAfterLast(':')
    }
    assertEquals(expected, loginShell())
  }
}
