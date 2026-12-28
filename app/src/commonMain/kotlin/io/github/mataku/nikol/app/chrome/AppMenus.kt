package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.input.commandOf
import io.github.mataku.nikol.ui.core.menu.AppMenu
import io.github.mataku.nikol.ui.core.menu.MenuBarModel
import io.github.mataku.nikol.ui.core.menu.MenuEntry
import io.github.mataku.nikol.ui.core.menu.WindowAction
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.app.state.Command

private val MINIMIZE_KEY = KeyChord("m", cmd = true)

/** Whether a menu item acts on the terminal on screen, which it must not do from another window that has text of its own: Paste would type into an agent there. */
fun actsOnTerminalText(command: Command): Boolean = command is Command.Copy || command is Command.Paste || command is Command.OpenFind || command is Command.FindNext || command is Command.FindPrevious

/** What an item chosen in a window other than the main one runs, or null when what it opens, [popupLens], already shows in the main window: behind the other window, closing it would look like nothing happened. */
fun chosenInAnotherWindow(command: Command, popupLens: String?): Command? = command.takeUnless { it is Command.TogglePopup && it.id == popupLens }

/** The projects the menu opens, by id and title, and the one on screen, which it edits. */
data class ProjectMenu(val projects: List<Pair<ProjectId, String>> = emptyList(), val current: ProjectId? = null)

/** nikol's menus, each item named without the target its menu already names and running the command its shortcut runs. */
fun appMenuBar(keys: KeyMap, workspaceNames: List<String>, projects: ProjectMenu = ProjectMenu()): MenuBarModel<Command> {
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
        "Project",
        listOf(MenuEntry.Item("New…", Command.OpenProjectForm(), null)) +
          listOfNotNull(projects.current?.let { MenuEntry.Item("Edit Current…", Command.OpenProjectForm(it), null) }) +
          // The done projects are only in this list, and the sidebar, whose heading opens it too, shows no section of projects once all are done.
          MenuEntry.Item("Show All", Command.TogglePopup("projects"), null) +
          (if (projects.projects.isEmpty()) emptyList() else listOf(separator)) +
          projects.projects.map { (id, title) -> MenuEntry.Item(title, Command.OpenProject(id), null) },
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
