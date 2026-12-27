package io.github.mataku.nikol.app.process

import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LensServerLogTest {
  private fun logged(text: String): List<String> {
    val stream = ByteArrayInputStream(text.toByteArray())
    val lines = mutableListOf<String>()
    logLines(stream) { lines += it }
    assertEquals(0, stream.available())
    return lines
  }

  @Test
  fun eachLineIsLogged() = assertEquals(listOf("one", "two"), logged("one\n\ntwo"))

  @Test
  fun aServerThatPrintsWithoutEndIsReadButNotAllLogged() {
    assertEquals(1000, logged("x".repeat(100_000)).single().length)
    val lines = logged("line\n".repeat(10_000))
    assertTrue(lines.size < 1000, "${lines.size}")
    assertTrue("left out" in lines.last())
  }
}
