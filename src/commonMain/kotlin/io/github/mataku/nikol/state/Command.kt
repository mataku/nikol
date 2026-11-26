package io.github.mataku.nikol.state

import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.ProgramStatus

sealed class Command(val name: String) {
  data class CreateTerminal(val size: GridSize?) : Command("terminal.create")

  data class CloseTerminal(val id: TerminalId) : Command("terminal.close")

  data object Quit : Command("app.quit")

  data object Copy : Command("terminal.copy")

  data object Paste : Command("terminal.paste")

  data object ConfirmPaste : Command("terminal.paste.confirm")

  data object CancelPaste : Command("terminal.paste.cancel")

  internal data class TerminalExited(val id: TerminalId, val code: Int) : Command("terminal.exited")

  internal data class TerminalStatus(val id: TerminalId, val status: ProgramStatus) : Command("terminal.status")

  internal data class TerminalTitle(val id: TerminalId, val title: String) : Command("terminal.title")
}
