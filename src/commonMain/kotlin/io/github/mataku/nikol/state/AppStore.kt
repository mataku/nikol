package io.github.mataku.nikol.state

import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.PasteResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** [run] must only be called on one thread; [post] moves terminal events onto it. */
class AppStore(
  private val host: TerminalHost,
  private val clipboard: Clipboard,
  private val post: (() -> Unit) -> Unit,
) {
  private val mutableState = MutableStateFlow(AppState())
  private var nextId = 1

  val state: StateFlow<AppState> = mutableState.asStateFlow()

  fun run(command: Command) {
    when (command) {
      is Command.CreateTerminal -> create(command.size ?: GridSize.DEFAULT)
      is Command.CloseTerminal -> if (state.value.terminals[command.id]?.isRunning == true) host.close(command.id)
      is Command.Quit -> quit()
      is Command.Copy -> state.value.active?.let(host::selectedText)?.let(clipboard::write)
      is Command.Paste -> paste()
      is Command.ConfirmPaste -> state.value.pendingPaste?.let {
        mutableState.update { it.copy(pendingPaste = null) }
        host.paste(it.id, it.text, allowUnsafe = true)
      }
      is Command.CancelPaste -> mutableState.update { it.copy(pendingPaste = null) }
      is Command.TerminalExited -> exited(command.id, command.code)
      is Command.TerminalStatus -> change(command.id) { it.copy(lastStatus = command.status) }
      is Command.TerminalTitle -> change(command.id) { it.copy(title = command.title) }
    }
  }

  private fun create(size: GridSize) {
    val id = TerminalId(nextId++)
    mutableState.update { it.copy(terminals = it.terminals + (id to TerminalInfo()), active = id) }
    host.create(id, size) { event ->
      post {
        run(
          when (event) {
            is TerminalEvent.Exited -> Command.TerminalExited(id, event.code)
            is TerminalEvent.StatusReported -> Command.TerminalStatus(id, event.status)
            is TerminalEvent.TitleChanged -> Command.TerminalTitle(id, event.title)
          },
        )
      }
    }
  }

  private fun paste() {
    val id = state.value.active ?: return
    val text = clipboard.read()?.takeIf { it.isNotEmpty() } ?: return
    if (host.paste(id, text, allowUnsafe = false) == PasteResult.REJECTED) {
      mutableState.update { it.copy(pendingPaste = PendingPaste(id, text)) }
    }
  }

  private fun exited(id: TerminalId, code: Int) {
    change(id) { it.copy(exitCode = code) }
    if (state.value.terminals.values.none { it.isRunning }) quit()
  }

  private fun quit() {
    if (state.value.quitting) return
    mutableState.update { it.copy(quitting = true) }
    state.value.terminals.filterValues { it.isRunning }.keys.forEach(host::close)
  }

  private fun change(id: TerminalId, transform: (TerminalInfo) -> TerminalInfo) {
    mutableState.update { state ->
      val info = state.terminals[id] ?: return@update state
      state.copy(terminals = state.terminals + (id to transform(info)))
    }
  }
}
