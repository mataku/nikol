package io.github.mataku.nikol.lint.code

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals

class AgentSetupTest {
  private val rule = AgentSetup(TestConfig())

  private fun lines(code: String) = rule.lint(code.trimIndent()).map { it.entity.location.source.line }

  @Test
  fun `reports a string that names an agent's files or variables or a shell's startup file`() {
    val code = """
      val a = home.resolve(".claude/settings.json")
      val b = "${'$'}home/.codex/config.toml"
      val c = "~/.claude"
      val d = "CLAUDE.md"
      val e = mapOf("ANTHROPIC_API_KEY" to key)
      val f = home.resolve(".zshrc")
      val g = ".config/fish/config.fish"
      val h = home.resolve(".claude.json")
      val i = "CLAUDE_CONFIG_DIR"
      val j = "CLAUDE.local.md"
      val k = "ZDOTDIR"
      val l = ".bash_login"
      val m = ".config/fish/conf.d/nikol.fish"
    """
    assertEquals((1..13).toList(), lines(code))
  }

  @Test
  fun `passes the agents' names, Nikol's own files and a comment`() {
    val code = """
      // Reads ~/.claude/sessions.
      val a = listOf("claude", "--resume")
      val b = "claude-code"
      val c = home.resolve(".config/nikol/roles")
      val d = "a.claude.example"
      val e = "user.profile"
      val f = ".claude-plugin/plugin.json"
    """
    assertEquals(emptyList(), lines(code))
  }
}
