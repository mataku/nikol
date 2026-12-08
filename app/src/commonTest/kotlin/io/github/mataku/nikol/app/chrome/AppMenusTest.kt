package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.settings.core.input.keyChord
import io.github.mataku.nikol.app.input.keyMap
import io.github.mataku.nikol.ui.core.menu.MenuBarModel
import io.github.mataku.nikol.ui.core.menu.MenuEntry
import io.github.mataku.nikol.ui.core.menu.WindowAction
import io.github.mataku.nikol.settings.core.KeyBinding
import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.Command
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppMenusTest {
  private fun menu(model: MenuBarModel<Command>, title: String) = model.menus.single { it.title == title }

  private fun item(model: MenuBarModel<Command>, menu: String, title: String) =
    menu(model, menu).entries.filterIsInstance<MenuEntry.Item<Command>>().single { it.title == title }

  @Test
  fun menusFollowNikolsUnitsWithWindowAndHelpLast() {
    assertEquals(listOf("Workspace", "Edit", "Tab", "Pane", "Window", "Help"), appMenuBar(KeyMap.DEFAULT, emptyList()).menus.map { it.title })
  }

  @Test
  fun itemsLeaveOutTheTargetTheMenuAlreadyNames() {
    val model = appMenuBar(KeyMap.DEFAULT, emptyList())
    assertEquals(Command.CreateWorkspace(), item(model, "Workspace", "New").action)
    assertEquals(Command.CreateTab(), item(model, "Tab", "New").action)
    assertEquals(Command.SplitPane(Axis.HORIZONTAL, null), item(model, "Pane", "Split Right").action)
  }

  @Test
  fun eachItemShowsTheDefaultShortcut() {
    val model = appMenuBar(KeyMap.DEFAULT, emptyList())
    assertEquals(keyChord("cmd+d"), item(model, "Pane", "Split Right").shortcut)
    assertEquals(keyChord("cmd+shift+]"), item(model, "Tab", "Next").shortcut)
    assertEquals(keyChord("cmd+/"), item(model, "Help", "Keyboard Shortcuts").shortcut)
  }

  @Test
  fun aChangedShortcutShowsInTheMenu() {
    val keys = keyMap(listOf(KeyBinding(key = "cmd+alt+d", command = "pane.splitRight")))
    assertEquals(keyChord("cmd+alt+d"), item(appMenuBar(keys, emptyList()), "Pane", "Split Right").shortcut)
  }

  @Test
  fun aRemovedShortcutLeavesTheItemWithoutOne() {
    val keys = keyMap(listOf(KeyBinding(key = null, command = "pane.splitRight")))
    assertNull(item(appMenuBar(keys, emptyList()), "Pane", "Split Right").shortcut)
  }

  @Test
  fun theWorkspaceMenuListsWorkspacesWithTheirNumberKeys() {
    val model = appMenuBar(KeyMap.DEFAULT, listOf("nikol", "dotfiles"))
    val nikol = item(model, "Workspace", "nikol")
    assertEquals(Command.SelectWorkspaceAt(0), nikol.action)
    assertEquals(KeyChord("1", cmd = true), nikol.shortcut)
    assertEquals(KeyChord("2", cmd = true), item(model, "Workspace", "dotfiles").shortcut)
  }

  @Test
  fun workspacesPastTheNinthHaveNoNumberKey() {
    val names = (1..10).map { "w$it" }
    assertNull(item(appMenuBar(KeyMap.DEFAULT, names), "Workspace", "w10").shortcut)
  }

  @Test
  fun theWindowMenuHoldsTheSystemsWindowActions() {
    val window = menu(appMenuBar(KeyMap.DEFAULT, emptyList()), "Window").entries.filterIsInstance<MenuEntry.WindowItem>()
    assertEquals(listOf(WindowAction.MINIMIZE, WindowAction.ZOOM, WindowAction.BRING_ALL_TO_FRONT), window.map { it.action })
    assertEquals(KeyChord("m", cmd = true), window.first().shortcut)
  }

  @Test
  fun everyItemRunsACommandAShortcutCanRun() {
    val names = appMenuBar(KeyMap.DEFAULT, listOf("a")).menus.flatMap { it.entries }.filterIsInstance<MenuEntry.Item<Command>>().map { it.action.name }
    assertTrue(names.isNotEmpty())
    assertTrue(names.all { it in io.github.mataku.nikol.settings.core.input.KEY_COMMANDS }, "$names")
  }
}
