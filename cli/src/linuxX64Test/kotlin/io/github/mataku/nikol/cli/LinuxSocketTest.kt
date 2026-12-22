package io.github.mataku.nikol.cli

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LinuxSocketTest {
  private fun run(vararg args: String): Triple<Int, List<String>, List<String>> {
    val out = ArrayList<String>()
    val err = ArrayList<String>()
    return Triple(run(args.toList(), PosixPlatform, out::add, err::add), out, err)
  }

  @Test
  fun anAgentCommandSaysThatNikolRunsOnMacOsOnly() {
    val (code, out, err) = run("agent", "list")
    assertEquals(1, code)
    assertEquals(emptyList(), out)
    assertTrue(err.single().contains("macOS only"), err.toString())
  }

  @Test
  fun theGuideStillPrintsItsFixedText() {
    val (code, out, _) = run("agent-guide")
    assertEquals(0, code)
    assertTrue(out.isNotEmpty())
  }
}
