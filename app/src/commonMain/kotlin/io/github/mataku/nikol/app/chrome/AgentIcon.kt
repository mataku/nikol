package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.app.persist.AgentApp

data class AgentIcon(val label: String, val fill: Int, val text: Int = WHITE)

private const val WHITE = 0xFFFFFFFF.toInt()

// Letters on a plain square rather than the agents' logos or anything drawn after them: Anthropic's and OpenAI's trademark guidelines allow neither without written permission, and the repository is public.
// Two letters, since both names start with C.
private val icons = mapOf(
  AgentApp.CLAUDE_CODE.id to AgentIcon("Cc", fill = 0xFFD9663A.toInt()),
  AgentApp.CODEX.id to AgentIcon("Cx", fill = 0xFF2F6FEB.toInt()),
)

fun agentIcon(app: String): AgentIcon? = icons[app]

val AGENT_ICON_FILE_NAMES: List<String> = AgentApp.entries.flatMap { listOf("${it.id}.svg", "${it.id}-dark.svg", "${it.id}-light.svg") }

fun agentIconSvgs(files: Map<String, String>, onDark: Boolean): Map<String, String> {
  val theme = if (onDark) "dark" else "light"
  return AgentApp.entries.mapNotNull { app -> (files["${app.id}-$theme.svg"] ?: files["${app.id}.svg"])?.let { app.id to it } }.toMap()
}
