package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LENS_BOOTSTRAP
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** examples/lenses/nikol-node.js runs lenses in node for their tests, so it must carry the bootstrap Nikol runs them with. */
class NodeStandInTest {
  private val file = File("examples/lenses/nikol-node.js")
  private val start = "  // nikol:bootstrap, copied from Nikol and checked against it by NodeStandInTest: do not edit down to nikol:bootstrap:end\n"
  private val end = "  // nikol:bootstrap:end\n"

  @Test
  fun theStandInCarriesTheBootstrap() {
    val text = file.readText()
    val expected = text.substringBefore(start) + start + LENS_BOOTSTRAP.trim('\n') + "\n" + end + text.substringAfter(end)
    if (text != expected) File("lens/runtime/build/nikol-node.js").apply { parentFile.mkdirs() }.writeText(expected)
    assertEquals(expected, text, "examples/lenses/nikol-node.js is out of date; copy lens/runtime/build/nikol-node.js over it")
  }
}
