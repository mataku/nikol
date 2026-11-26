package io.github.mataku.nikol.state

import io.github.mataku.nikol.settings.LoadedSettings
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.settings.normalized
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.PasteResult
import io.github.mataku.nikol.terminal.workingDirectory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** [run] must only be called on one thread; [post] moves terminal events onto it. [saveSettings] runs on that thread and must not block it. */
class AppStore(
  private val host: TerminalHost,
  private val clipboard: Clipboard,
  settings: LoadedSettings = LoadedSettings(Settings(), SettingsLoad.OK),
  private val saveSettings: (Settings) -> Unit = {},
  private val post: (() -> Unit) -> Unit,
) {
  private val mutableState = MutableStateFlow(AppState(settings = settings.settings, settingsLoad = settings.load))
  private var nextTerminal = 1
  private var nextWorkspace = 1
  private var nextReport = 0L

  val state: StateFlow<AppState> = mutableState.asStateFlow()

  fun run(command: Command) {
    when (command) {
      is Command.CreateWorkspace -> createWorkspace(command.size)
      is Command.SelectWorkspace -> select(command.id)
      is Command.SelectWorkspaceAt -> state.value.workspaces.getOrNull(command.index)?.let { select(it.id) }
      is Command.NextWorkspace -> stepped(state.value.workspaces, state.value.activeWorkspace, 1)?.let(::select)
      is Command.PreviousWorkspace -> stepped(state.value.workspaces, state.value.activeWorkspace, -1)?.let(::select)
      is Command.CloseWorkspace -> closeWorkspace(command.id)
      is Command.CloseTerminal -> if (command.id in state.value.terminals) host.close(command.id)
      is Command.Quit -> quit()
      is Command.ToggleShortcuts -> mutableState.update { it.copy(showingShortcuts = !it.showingShortcuts) }
      is Command.HideShortcuts -> mutableState.update { it.copy(showingShortcuts = false) }
      is Command.OpenSettings -> mutableState.update { it.copy(showingSettings = true) }
      is Command.CloseSettings -> mutableState.update { it.copy(showingSettings = false) }
      is Command.SetFontFamily -> changeSettings { it.copy(fontFamily = command.family) }
      is Command.SetFontSize -> changeSettings { it.copy(fontSize = command.size) }
      is Command.SetCopyOnSelect -> changeSettings { it.copy(copyOnSelect = command.on) }
      is Command.Copy -> state.value.active?.let(host::selectedText)?.let(clipboard::write)
      is Command.SelectionFinished -> if (state.value.settings.copyOnSelect) copySelection()
      is Command.Paste -> paste()
      is Command.ConfirmPaste -> state.value.pendingPaste?.let {
        mutableState.update { it.copy(pendingPaste = null) }
        host.paste(it.id, it.text, allowUnsafe = true)
      }
      is Command.CancelPaste -> mutableState.update { it.copy(pendingPaste = null) }
      is Command.TerminalExited -> exited(command.id)
      is Command.TerminalStatus -> change(command.id) { it.copy(agent = it.agent.report(command.status, nextReport++)) }
      is Command.TerminalTitle -> change(command.id) { it.copy(title = command.title) }
      is Command.TerminalDirectory -> change(command.id) { it.copy(directory = workingDirectory(command.reported)) }
      is Command.TerminalPrompt -> change(command.id) { it.copy(agent = it.agent.promptStarted()) }
      is Command.WindowFocus -> mutableState.update { it.copy(windowFocused = command.focused) }
    }
    markActiveSeen()
  }

  private fun markActiveSeen() {
    val state = state.value
    val id = state.active ?: return
    if (state.windowFocused && state.terminals[id]?.agent?.hasUnread == true) change(id) { it.copy(agent = it.agent.seen()) }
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
            is TerminalEvent.DirectoryChanged -> Command.TerminalDirectory(id, event.reported)
            is TerminalEvent.PromptStarted -> Command.TerminalPrompt(id)
          },
        )
      }
    }
  }

  private fun select(id: WorkspaceId) {
    if (state.value.workspaces.any { it.id == id }) mutableState.update { it.copy(activeWorkspace = id) }
  }

  private fun closeWorkspace(id: WorkspaceId) {
    val workspace = state.value.workspaces.firstOrNull { it.id == id } ?: return
    removeWorkspace(workspace)
    run(Command.CloseTerminal(workspace.terminal))
  }

  private fun removeWorkspace(workspace: Workspace) {
    mutableState.update { state ->
      state.copy(workspaces = state.workspaces - workspace, activeWorkspace = activeAfterRemoving(state.workspaces, state.activeWorkspace, workspace))
    }
    if (state.value.workspaces.isEmpty()) quit()
  }

  private fun changeSettings(transform: (Settings) -> Settings) {
    val current = state.value.settings
    val next = transform(current).normalized()
    if (next == current) return
    mutableState.update { it.copy(settings = next) }
    if (state.value.settingsLoad != SettingsLoad.UNREADABLE) saveSettings(next)
  }

  // A blank selection is skipped so that a stray click never wipes what another app put on the clipboard.
  private fun copySelection() {
    state.value.active?.let(host::selectedText)?.takeIf { it.isNotBlank() }?.let(clipboard::write)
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
