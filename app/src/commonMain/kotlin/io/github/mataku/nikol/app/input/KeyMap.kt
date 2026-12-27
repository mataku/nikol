package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.settings.core.KeyBinding
import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.settings.core.input.KeyRow
import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.settings.core.input.UserAction
import io.github.mataku.nikol.settings.core.input.keyLayout
import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.Direction

// Kept apart from KEY_COMMANDS in settings-core, which the nikol command checks shortcuts with and which cannot see Command.
private val COMMANDS: Map<String, (Int) -> Command> = mapOf(
  "workspace.create" to { _ -> Command.CreateWorkspace() },
  "workspace.selectAt" to { index -> Command.SelectWorkspaceAt(index) },
  "workspace.next" to { _ -> Command.NextWorkspace },
  "workspace.previous" to { _ -> Command.PreviousWorkspace },
  "tab.create" to { _ -> Command.CreateTab() },
  "tab.close" to { _ -> Command.CloseTab() },
  "tab.next" to { _ -> Command.NextTab },
  "tab.previous" to { _ -> Command.PreviousTab },
  "tab.nextWaiting" to { _ -> Command.NextWaitingTab },
  "tab.group.close" to { _ -> Command.CloseTabGroup() },
  // The view that takes the key fills in its own size, which the key map cannot know.
  "pane.splitRight" to { _ -> Command.SplitPane(Axis.HORIZONTAL, null) },
  "pane.splitDown" to { _ -> Command.SplitPane(Axis.VERTICAL, null) },
  "pane.focusLeft" to { _ -> Command.FocusPane(Direction.LEFT) },
  "pane.focusRight" to { _ -> Command.FocusPane(Direction.RIGHT) },
  "pane.focusUp" to { _ -> Command.FocusPane(Direction.UP) },
  "pane.focusDown" to { _ -> Command.FocusPane(Direction.DOWN) },
  "pane.next" to { _ -> Command.NextPane },
  "pane.previous" to { _ -> Command.PreviousPane },
  "pane.equalize" to { _ -> Command.EqualizePanes },
  "terminal.copy" to { _ -> Command.Copy },
  "terminal.paste" to { _ -> Command.Paste },
  "terminal.find" to { _ -> Command.OpenFind },
  "terminal.findNext" to { _ -> Command.FindNext },
  "terminal.findPrevious" to { _ -> Command.FindPrevious },
  "app.settings.open" to { _ -> Command.OpenSettings() },
  "app.shortcuts.toggle" to { _ -> Command.ToggleShortcuts },
  "app.quit" to { _ -> Command.Quit },
)

/** The command each built-in name runs; the index is the key's place among the shortcut's keys, as in Cmd+1 to Cmd+9. */
internal fun commandOf(name: String, index: Int): Command = COMMANDS.getValue(name)(index)

internal val COMMAND_NAMES: Set<String> get() = COMMANDS.keys

class KeyMap internal constructor(
  val rows: List<KeyRow>,
  val problems: List<String>,
  private val bindings: Map<KeyChord, Command>,
  internal val popupIds: Set<String> = emptySet(),
  internal val actionIds: Set<String> = emptySet(),
) {
  fun command(chord: KeyChord): Command? = bindings[chord]

  fun userOf(chord: KeyChord, except: KeyAction): KeyRow? = rows.firstOrNull { it.action != except && chord in it.keys }

  companion object {
    val DEFAULT: KeyMap = keyMap(emptyList())
  }
}

fun keyMap(bindings: List<KeyBinding>, popups: List<PopupLens> = emptyList(), actions: List<UserAction> = emptyList()): KeyMap {
  val layout = keyLayout(bindings, popups, actions)
  return KeyMap(layout.rows, layout.problems, commandsOf(layout.chords), popups.mapTo(HashSet()) { it.id }, actions.mapTo(HashSet()) { it.id })
}

private fun commandsOf(assigned: Map<KeyAction, List<KeyChord>>): Map<KeyChord, Command> = buildMap {
  for ((action, chords) in assigned) {
    chords.forEachIndexed { index, chord ->
      put(
        chord,
        when (action) {
          is KeyAction.Builtin -> commandOf(action.command, index)
          is KeyAction.Popup -> Command.TogglePopup(action.id)
          is KeyAction.Action -> Command.RunAction(action.id)
        },
      )
    }
  }
}
