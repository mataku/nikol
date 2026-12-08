package io.github.mataku.nikol.app.delegation

import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.hasTab

enum class CallCheck { ALLOWED, NOT_A_WORKER, WORKER_STEERS }

// A worker may run with fewer rights than the agent it would start (Codex in its sandbox starting Claude Code in auto mode, which runs most commands unasked), or steer a worker that has more.
// Asking only hands text to the agent that started it, which reads it as it reads the report.
fun callCheck(worker: Boolean, asks: Boolean): CallCheck = when {
  asks && !worker -> CallCheck.NOT_A_WORKER
  worker && !asks -> CallCheck.WORKER_STEERS
  else -> CallCheck.ALLOWED
}

fun AppState.workspaceOfTerminal(terminal: TerminalId): Workspace? = workspaces.firstOrNull { workspace -> workspace.tabs.any { it.terminal == terminal } }

fun AppState.runIn(terminal: TerminalId): AgentRun? = runs.values.firstOrNull { it.terminal == terminal }

// The flag outlives the run: a worker must not become a caller once its run is gone.
fun AppState.isWorker(terminal: TerminalId): Boolean = runIn(terminal) != null || terminals[terminal]?.worker == true

fun AppState.ownRun(caller: TerminalId, id: RunId): AgentRun? {
  val workspace = workspaceOfTerminal(caller)?.id ?: return null
  return runs[id]?.takeIf { it.workspace == workspace }
}

fun AppState.listedRuns(caller: TerminalId): List<AgentRun> {
  val workspace = workspaceOfTerminal(caller)?.id ?: return emptyList()
  return runs.values.filter { it.terminal in terminals && it.workspace == workspace }.sortedBy { it.id.value }
}

// The caller has gone when its tab is closed or its agent has left it; a worker waiting for it would wait forever.
fun AppState.callerPresent(id: RunId): Boolean {
  val run = runs[id] ?: return false
  val terminal = workspaces.firstNotNullOfOrNull { workspace -> workspace.tabs.firstOrNull { it.id == run.caller }?.terminal } ?: return false
  return terminals[terminal]?.foregroundIsShell == false
}

// A closed run's agent may still run until its terminal exits, but nothing shows it any more.
fun AppState.runAgentInFront(run: AgentRun): Boolean = hasTab(run.tab) && terminals[run.terminal]?.foregroundIsShell == false

fun AgentRun.stateName(): String = if (phase == RunPhase.STARTING) "starting" else lastState?.name?.lowercase() ?: "working"
