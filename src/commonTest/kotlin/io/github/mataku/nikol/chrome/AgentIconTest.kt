package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.persist.AgentApp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class AgentIconTest {
  @Test
  fun claudeCodeReadsCcAndCodexCx() {
    assertEquals("Cc", agentIcon(AgentApp.CLAUDE_CODE.id)?.label)
    assertEquals("Cx", agentIcon(AgentApp.CODEX.id)?.label)
  }

  @Test
  fun theTwoAgentsDifferInColor() {
    assertNotEquals(agentIcon(AgentApp.CLAUDE_CODE.id)?.fill, agentIcon(AgentApp.CODEX.id)?.fill)
  }

  @Test
  fun otherProgramsHaveNoIcon() {
    assertNull(agentIcon("cargo"))
  }

  @Test
  fun aFileForTheThemeComesBeforeTheFileForBoth() {
    val files = mapOf("codex.svg" to "both", "codex-dark.svg" to "dark")
    assertEquals(mapOf("codex" to "dark"), agentIconSvgs(files, onDark = true))
    assertEquals(mapOf("codex" to "both"), agentIconSvgs(files, onDark = false))
  }

  @Test
  fun onlyTheFilesOfKnownAgentsAreRead() {
    assertEquals(
      listOf("claude-code.svg", "claude-code-dark.svg", "claude-code-light.svg", "codex.svg", "codex-dark.svg", "codex-light.svg"),
      AGENT_ICON_FILE_NAMES,
    )
    assertEquals(emptyMap(), agentIconSvgs(mapOf("cargo.svg" to "x"), onDark = true))
  }
}
