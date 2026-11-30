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
}
