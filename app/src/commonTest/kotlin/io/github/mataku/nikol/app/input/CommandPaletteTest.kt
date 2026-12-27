package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.settings.core.input.UserAction
import io.github.mataku.nikol.settings.core.KeyBinding
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.settings.core.input.keyChord
import io.github.mataku.nikol.app.state.Command
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommandPaletteTest {
  private fun popup(id: String) = JsonObject(mapOf("id" to JsonPrimitive(id)))

  @Test
  fun aCommandWithoutAKeyIsListedWithAnEmptyLabel() {
    val entries = paletteEntries(keyMap(listOf(KeyBinding(null, "tab.create"))))
    assertEquals(PaletteEntry("New tab", "", Command.CreateTab()), entries.single { it.description == "New tab" })
  }

  @Test
  fun aCommandIsListedWithItsKey() {
    val entries = paletteEntries(KeyMap.DEFAULT)
    assertEquals(PaletteEntry("Split right", "⌘D", Command.SplitPane(io.github.mataku.nikol.app.state.Axis.HORIZONTAL, null)), entries.single { it.description == "Split right" })
  }

  @Test
  fun eachWorkspaceKeyIsAnEntryOfItsOwn() {
    val workspaces = paletteEntries(KeyMap.DEFAULT).filter { it.command is Command.SelectWorkspaceAt }
    assertEquals((1..9).map { "Go to workspace $it" }, workspaces.map { it.description })
    assertEquals((0..8).map { Command.SelectWorkspaceAt(it) }, workspaces.map { it.command })
    assertEquals("⌘3", workspaces[2].keyLabel)
  }

  @Test
  fun aPopupLensWithoutAKeyIsListed() {
    val entries = paletteEntries(keyMap(emptyList(), listOf(PopupLens("containers", "Containers"))))
    assertEquals(PaletteEntry("Open Containers", "", Command.TogglePopup("containers")), entries.single { it.command is Command.TogglePopup })
  }

  @Test
  fun anActionIsListedWithOrWithoutAKeyUnlessItIsGone() {
    val keys = keyMap(
      listOf(KeyBinding("cmd+shift+b", "action.run", popup("new-branch")), KeyBinding("cmd+shift+g", "action.run", popup("gone"))),
      actions = listOf(UserAction("new-branch", "New branch"), UserAction("status", "status")),
    )
    assertEquals(
      listOf(PaletteEntry("Run New branch", "⇧⌘B", Command.RunAction("new-branch")), PaletteEntry("Run status", "", Command.RunAction("status"))),
      paletteEntries(keys).filter { it.command is Command.RunAction },
    )
  }

  @Test
  fun aKeyForAPopupLensThatIsGoneIsNotListed() {
    val entries = paletteEntries(keyMap(listOf(KeyBinding("cmd+shift+c", "lens.popup.toggle", popup("gone")))))
    assertTrue(entries.none { it.command is Command.TogglePopup })
  }

  @Test
  fun everyWordOfTheQueryMustBeInTheDescriptionIgnoringCase() {
    val entries = paletteEntries(KeyMap.DEFAULT)
    assertEquals(listOf("Split right", "Split down"), paletteMatches(entries, "split").map { it.description })
    assertEquals(listOf("Go to the pane on the left"), paletteMatches(entries, " PANE  left ").map { it.description })
    assertEquals(listOf("Go to workspace 3"), paletteMatches(entries, "workspace 3").map { it.description })
  }

  @Test
  fun anEmptyQueryListsEverything() {
    val entries = paletteEntries(KeyMap.DEFAULT)
    assertEquals(entries, paletteMatches(entries, "  "))
  }

  @Test
  fun theSelectionStopsAtTheEnds() {
    assertEquals(0, movedSelection(0, -1, 3))
    assertEquals(2, movedSelection(2, 1, 3))
    assertEquals(1, movedSelection(0, 1, 3))
    assertEquals(0, movedSelection(0, 1, 0))
  }

  private fun press(text: String, keys: KeyMap = KeyMap.DEFAULT, composing: Boolean = false) = paletteKey(keys, keyChord(text) ?: KeyChord(text), composing)

  @Test
  fun escapeClosesTheList() = assertEquals(PaletteKey.Run(listOf(Command.HideShortcuts)), press("escape"))

  @Test
  fun arrowsMoveTheSelectionAndReturnRunsIt() {
    assertEquals(PaletteKey.Move(-1), press("up"))
    assertEquals(PaletteKey.Move(1), press("down"))
    assertEquals(PaletteKey.Submit, press("enter"))
  }

  @Test
  fun tabStaysInTheField() {
    assertEquals(PaletteKey.Ignore, press("tab"))
    assertEquals(PaletteKey.Ignore, press("shift+tab"))
  }

  @Test
  fun whileTheImeComposesEveryKeyGoesToIt() {
    listOf("enter", "escape", "up", "down", "tab", "cmd+t").forEach { assertEquals(PaletteKey.ToField, press(it, composing = true), it) }
  }

  @Test
  fun typingAndEditingGoToTheField() {
    listOf("a", "shift+a", "space", "backspace", "cmd+v", "cmd+c", "cmd+a", "cmd+z", "left").forEach { assertEquals(PaletteKey.ToField, press(it), it) }
  }

  @Test
  fun aShortcutClosesTheListBeforeItRuns() = assertEquals(PaletteKey.Run(listOf(Command.HideShortcuts, Command.CreateTab())), press("cmd+t"))

  @Test
  fun theListsOwnShortcutClosesIt() = assertEquals(PaletteKey.Run(listOf(Command.HideShortcuts)), press("cmd+/"))

  @Test
  fun returnRunsTheSelectedEntryOfTheListOnScreen() {
    val entries = paletteEntries(KeyMap.DEFAULT)
    assertEquals("Split down", paletteSubmitted(entries, shown = "split", typed = "split", selected = 1)?.description)
  }

  @Test
  fun returnPressedBeforeTheListCaughtUpWithTheFieldRunsTheFirstMatchOfWhatIsTyped() {
    val entries = paletteEntries(KeyMap.DEFAULT)
    assertEquals("Close tab", paletteSubmitted(entries, shown = "close", typed = "close t", selected = 0)?.description)
  }

  @Test
  fun returnWithoutAMatchRunsNothing() = assertEquals(null, paletteSubmitted(paletteEntries(KeyMap.DEFAULT), "zzz", "zzz", 0))
}
