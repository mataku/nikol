package io.github.mataku.nikol.state

import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.ProgramStatus

sealed class Command(val name: String) {
  data class CreateTerminal(val size: GridSize?) : Command("terminal.create")

  data class CloseTerminal(val id: TerminalId) : Command("terminal.close")

  data object Quit : Command("app.quit")

  internal data class TerminalExited(val id: TerminalId, val code: Int) : Command("terminal.exited")

  internal data class TerminalStatus(val id: TerminalId, val status: ProgramStatus) : Command("terminal.status")

  internal data class TerminalTitle(val id: TerminalId, val title: String) : Command("terminal.title")
}
