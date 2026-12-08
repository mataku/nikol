package io.github.mataku.nikol.settings.core.delegation

/** How a worker of a default agent may act without asking; the first of each agent is its default, and [narrowest] is used for an id nikol does not know. */
enum class WorkerPermission(val id: String, val agent: String, val label: String, val args: List<String>, val note: String) {
  CLAUDE_AUTO("auto", "claude", "Auto", listOf("--permission-mode", "auto"), "Claude Code decides which actions need your answer"),
  CLAUDE_ASK("manual", "claude", "Ask every time", listOf("--permission-mode", "manual"), "The worker waits in its tab for your answer to each action"),
  CLAUDE_BYPASS(
    "bypass",
    "claude",
    "Bypass permissions",
    listOf("--dangerously-skip-permissions"),
    "Runs every action without asking; until you accept its warning once in Claude Code yourself, each worker stops at it",
  ),
  CODEX_WORKSPACE(
    "workspace-write",
    "codex",
    "Workspace write with network",
    listOf("-s", "workspace-write", "-a", "never", "-c", "sandbox_workspace_write.network_access=true"),
    "Writes in the project and the run folder, never asks",
  ),
  CODEX_FULL("full-access", "codex", "Full access", listOf("-s", "danger-full-access", "-a", "never"), "No sandbox, never asks"),
  ;

  companion object {
    fun of(agent: String): List<WorkerPermission> = entries.filter { it.agent == agent }

    // An id written by hand that nikol does not know, such as "ask", was meant as some other choice; the default could give more than that one.
    fun narrowest(agent: String): WorkerPermission? = when (agent) {
      "claude" -> CLAUDE_ASK
      "codex" -> CODEX_WORKSPACE
      else -> null
    }
  }
}
