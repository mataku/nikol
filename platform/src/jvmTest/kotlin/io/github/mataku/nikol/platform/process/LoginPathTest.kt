package io.github.mataku.nikol.platform.process

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LoginPathTest {
  @Test
  fun readsThePathALoginShellSetsUp() {
    val path = loginPath("/bin/sh", inherited = "")
    assertTrue("/usr/bin" in path.split(':'), path)
  }

  @Test
  fun withoutAnAnswerTheInheritedPathGetsTheUsualFolders() {
    val reasons = mutableListOf<String>()
    assertEquals("/usr/bin:/bin:/opt/homebrew/bin:/usr/local/bin", loginPath("/no/such/shell", "/usr/bin:/bin", onFallback = { reasons += it }))
    assertEquals(1, reasons.size)
  }
}
