package io.github.mataku.nikol.state

import io.github.mataku.nikol.terminal.ProgramStatus
import kotlin.jvm.JvmInline

@JvmInline
value class TerminalId(val value: Int)

data class TerminalInfo(
  val title: String = "",
  val lastStatus: ProgramStatus? = null,
  val exitCode: Int? = null,
) {
  val isRunning: Boolean get() = exitCode == null
}

data class AppState(
  val terminals: Map<TerminalId, TerminalInfo> = emptyMap(),
  val active: TerminalId? = null,
  val quitting: Boolean = false,
  val pendingPaste: PendingPaste? = null,
)

data class PendingPaste(val id: TerminalId, val text: String)
