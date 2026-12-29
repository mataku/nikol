package io.github.mataku.nikol.app.text

import kotlin.test.Test
import kotlin.test.assertEquals

class DirectoryNameTest {
  @Test
  fun theNameIsTheLastPartOnly() {
    assertEquals("nikol", directoryName("/Users/me/src/nikol"))
    assertEquals("nikol", directoryName("/Users/me/src/nikol/"))
    assertEquals("/", directoryName("/"))
    assertEquals("", directoryName(""))
  }
}
