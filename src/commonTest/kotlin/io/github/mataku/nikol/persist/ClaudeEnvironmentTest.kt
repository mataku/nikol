package io.github.mataku.nikol.persist

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ClaudeEnvironmentTest {
  private fun procArgs(arguments: List<String>, environment: List<String>, padding: Int = 3): ByteArray {
    val count = arguments.size - 1
    val header = byteArrayOf(count.toByte(), (count shr 8).toByte(), 0, 0)
    val path = arguments.first().encodeToByteArray() + 0 + ByteArray(padding)
    val strings = (arguments.drop(1) + environment).flatMap { (it.encodeToByteArray() + 0).toList() }
    return header + path + strings.toByteArray() + 0
  }

  @Test
  fun onlyTheNamedVariablesAreRead() {
    val bytes = procArgs(
      listOf("/usr/local/bin/claude", "claude", "--resume"),
      listOf("HOME=/Users/me", "CLAUDE_CONFIG_DIR=/Users/me/work-claude", "CLAUDE_CODE_TASK_LIST_ID=shared", "ANTHROPIC_API_KEY=secret"),
    )
    assertEquals(mapOf(CLAUDE_CONFIG_DIR to "/Users/me/work-claude"), procArgsVariables(bytes, CLAUDE_LOCATION_VARIABLES))
  }

  @Test
  fun anArgumentThatLooksLikeAVariableIsNotOne() {
    val bytes = procArgs(listOf("/usr/local/bin/claude", "claude", "CLAUDE_CONFIG_DIR=/tmp/evil"), listOf("HOME=/Users/me"))
    assertEquals(emptyMap(), procArgsVariables(bytes, CLAUDE_LOCATION_VARIABLES))
  }

  @Test
  fun aValueMayHoldAnEqualsSignAndBeEmpty() {
    val names = setOf("A", "B")
    val bytes = procArgs(listOf("/bin/claude", "claude"), listOf("A=x=y", "B="), padding = 0)
    assertEquals(mapOf("A" to "x=y", "B" to ""), procArgsVariables(bytes, names))
  }

  @Test
  fun aCutBufferGivesWhatItHolds() {
    assertNull(procArgsVariables(byteArrayOf(1, 0), CLAUDE_LOCATION_VARIABLES))
    assertNull(procArgsVariables(byteArrayOf(9, 0, 0, 0) + "/bin/claude".encodeToByteArray() + 0, CLAUDE_LOCATION_VARIABLES))
    val bytes = procArgs(listOf("/bin/claude", "claude"), listOf("CLAUDE_CONFIG_DIR=/Users/me/c"))
    assertEquals(mapOf(CLAUDE_CONFIG_DIR to "/Users/me/c"), procArgsVariables(bytes.copyOf(bytes.size - 1), CLAUDE_LOCATION_VARIABLES))
  }

  @Test
  fun theConfigDirectoryIsTheVariableOrTheDefault() {
    assertEquals("/Users/me/.claude", claudeConfigDirectory(emptyMap(), "/Users/me"))
    assertEquals("/Users/me/.claude", claudeConfigDirectory(mapOf(CLAUDE_CONFIG_DIR to ""), "/Users/me"))
    assertEquals("/Users/me/work-claude", claudeConfigDirectory(mapOf(CLAUDE_CONFIG_DIR to "/Users/me/work-claude/"), "/Users/me"))
  }

  @Test
  fun aRelativeConfigDirectoryIsNotGuessed() {
    assertNull(claudeConfigDirectory(mapOf(CLAUDE_CONFIG_DIR to "work-claude"), "/Users/me"))
    assertNull(claudeConfigDirectory(mapOf(CLAUDE_CONFIG_DIR to "/"), "/Users/me"))
  }
}
