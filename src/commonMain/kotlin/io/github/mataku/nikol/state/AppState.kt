package io.github.mataku.nikol.state

import io.github.mataku.nikol.terminal.ProgramStatus
import kotlin.jvm.JvmInline

@JvmInline
value class TerminalId(val value: Int)

@JvmInline
value class WorkspaceId(val value: Int)

data class TerminalInfo(
  val title: String = "",
  val lastStatus: ProgramStatus? = null,
)

data class Workspace(val id: WorkspaceId, val terminal: TerminalId)

data class AppState(
  val terminals: Map<TerminalId, TerminalInfo> = emptyMap(),
  val workspaces: List<Workspace> = emptyList(),
  val activeWorkspace: WorkspaceId? = null,
  val quitting: Boolean = false,
  val pendingPaste: PendingPaste? = null,
  val showingShortcuts: Boolean = false,
) {
  val active: TerminalId? get() = workspaces.firstOrNull { it.id == activeWorkspace }?.terminal
}

data class PendingPaste(val id: TerminalId, val text: String)
