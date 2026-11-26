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
  private var nextTerminal = 1
  private var nextWorkspace = 1

  val state: StateFlow<AppState> = mutableState.asStateFlow()

  fun run(command: Command) {
    when (command) {
      is Command.CreateWorkspace -> createWorkspace(command.size)
      is Command.SelectWorkspace -> select(command.id)
      is Command.SelectWorkspaceAt -> state.value.workspaces.getOrNull(command.index)?.let { select(it.id) }
      is Command.NextWorkspace -> step(1)
      is Command.PreviousWorkspace -> step(-1)
      is Command.CloseWorkspace -> closeWorkspace(command.id)
      is Command.CloseTerminal -> if (command.id in state.value.terminals) host.close(command.id)
      is Command.Quit -> quit()
      is Command.ToggleShortcuts -> mutableState.update { it.copy(showingShortcuts = !it.showingShortcuts) }
      is Command.HideShortcuts -> mutableState.update { it.copy(showingShortcuts = false) }
      is Command.Copy -> state.value.active?.let(host::selectedText)?.let(clipboard::write)
      is Command.Paste -> paste()
      is Command.ConfirmPaste -> state.value.pendingPaste?.let {
        mutableState.update { it.copy(pendingPaste = null) }
        host.paste(it.id, it.text, allowUnsafe = true)
      }
      is Command.CancelPaste -> mutableState.update { it.copy(pendingPaste = null) }
      is Command.TerminalExited -> exited(command.id)
      is Command.TerminalStatus -> change(command.id) { it.copy(lastStatus = command.status) }
      is Command.TerminalTitle -> change(command.id) { it.copy(title = command.title) }
    }
  }

  private fun createWorkspace(size: GridSize?) {
    val id = TerminalId(nextTerminal++)
    val workspace = Workspace(WorkspaceId(nextWorkspace++), id)
    mutableState.update {
      it.copy(terminals = it.terminals + (id to TerminalInfo()), workspaces = it.workspaces + workspace, activeWorkspace = workspace.id)
    }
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

  private fun select(id: WorkspaceId) {
    if (state.value.workspaces.any { it.id == id }) mutableState.update { it.copy(activeWorkspace = id) }
  }

  private fun step(by: Int) {
    val workspaces = state.value.workspaces
    if (workspaces.isEmpty()) return
    val at = workspaces.indexOfFirst { it.id == state.value.activeWorkspace }
    select(workspaces[(at + by).mod(workspaces.size)].id)
  }

  private fun closeWorkspace(id: WorkspaceId) {
    val workspace = state.value.workspaces.firstOrNull { it.id == id } ?: return
    removeWorkspace(workspace)
    run(Command.CloseTerminal(workspace.terminal))
  }

  private fun removeWorkspace(workspace: Workspace) {
    mutableState.update { state ->
      val at = state.workspaces.indexOf(workspace)
      val rest = state.workspaces - workspace
      val active = if (state.activeWorkspace != workspace.id) state.activeWorkspace else rest.getOrNull(at.coerceAtMost(rest.size - 1))?.id
      state.copy(workspaces = rest, activeWorkspace = active)
    }
    if (state.value.workspaces.isEmpty()) quit()
  }

  private fun paste() {
    val id = state.value.active ?: return
    val text = clipboard.read()?.takeIf { it.isNotEmpty() } ?: return
    if (host.paste(id, text, allowUnsafe = false) == PasteResult.REJECTED) {
      mutableState.update { it.copy(pendingPaste = PendingPaste(id, text)) }
    }
  }

  private fun exited(id: TerminalId) {
    if (id !in state.value.terminals) return
    mutableState.update { state ->
      state.copy(terminals = state.terminals - id, pendingPaste = state.pendingPaste?.takeIf { it.id != id })
    }
    state.value.workspaces.firstOrNull { it.terminal == id }?.let(::removeWorkspace)
    host.release(id)
  }

  private fun quit() {
    if (state.value.quitting) return
    mutableState.update { it.copy(quitting = true) }
    state.value.terminals.keys.forEach(host::close)
  }

  private fun change(id: TerminalId, transform: (TerminalInfo) -> TerminalInfo) {
    mutableState.update { state ->
      val info = state.terminals[id] ?: return@update state
      state.copy(terminals = state.terminals + (id to transform(info)))
    }
  }
}
