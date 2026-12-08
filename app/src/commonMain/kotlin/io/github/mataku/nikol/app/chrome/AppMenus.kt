package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.input.commandOf
import io.github.mataku.nikol.ui.core.menu.AppMenu
import io.github.mataku.nikol.ui.core.menu.MenuBarModel
import io.github.mataku.nikol.ui.core.menu.MenuEntry
import io.github.mataku.nikol.ui.core.menu.WindowAction
import io.github.mataku.nikol.app.state.Command

private val MINIMIZE_KEY = KeyChord("m", cmd = true)

/** nikol's menus, each item named without the target its menu already names and running the command its shortcut runs. */
fun appMenuBar(keys: KeyMap, workspaceNames: List<String>): MenuBarModel<Command> {
  fun keysOf(command: String): List<KeyChord> = keys.rows.firstOrNull { it.action == KeyAction.Builtin(command) }?.keys.orEmpty()
  fun item(title: String, command: String) = MenuEntry.Item(title, commandOf(command, 0), keysOf(command).firstOrNull())
  val numbers = keysOf("workspace.selectAt")
  val separator = MenuEntry.Separator
  return MenuBarModel(
    listOf(
      AppMenu(
        "Workspace",
        listOf(item("New", "workspace.create"), separator, item("Next", "workspace.next"), item("Previous", "workspace.previous")) +
          (if (workspaceNames.isEmpty()) emptyList() else listOf(separator)) +
          workspaceNames.mapIndexed { index, name -> MenuEntry.Item(name, Command.SelectWorkspaceAt(index), numbers.getOrNull(index)) },
      ),
      AppMenu(
        "Edit",
        listOf(item("Copy", "terminal.copy"), item("Paste", "terminal.paste"), separator, item("Find", "terminal.find"), item("Find Next", "terminal.findNext"), item("Find Previous", "terminal.findPrevious")),
      ),
      AppMenu(
        "Tab",
        listOf(item("New", "tab.create"), separator, item("Next", "tab.next"), item("Previous", "tab.previous"), item("Next Waiting Agent", "tab.nextWaiting"), separator, item("Close", "tab.group.close")),
      ),
      AppMenu(
        "Pane",
        listOf(
          item("Split Right", "pane.splitRight"),
          item("Split Down", "pane.splitDown"),
          separator,
          item("Next", "pane.next"),
          item("Previous", "pane.previous"),
          item("Equalize Sizes", "pane.equalize"),
          separator,
          item("Close", "tab.close"),
        ),
      ),
      AppMenu(
        "Window",
        listOf(
          MenuEntry.WindowItem("Minimize", WindowAction.MINIMIZE, MINIMIZE_KEY),
          MenuEntry.WindowItem("Zoom", WindowAction.ZOOM, null),
          separator,
          MenuEntry.WindowItem("Bring All to Front", WindowAction.BRING_ALL_TO_FRONT, null),
        ),
      ),
      AppMenu("Help", listOf(item("Keyboard Shortcuts", "app.shortcuts.toggle"))),
    ),
  )
}
