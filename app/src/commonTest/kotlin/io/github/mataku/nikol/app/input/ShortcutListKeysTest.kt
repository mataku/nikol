package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.app.state.Command
import kotlin.test.Test
import kotlin.test.assertEquals

class ShortcutListKeysTest {
  @Test
  fun aShortcutClosesTheListBeforeItRuns() {
    assertEquals(listOf(Command.HideShortcuts, Command.OpenFind), shortcutListCommands(Command.OpenFind))
  }

  @Test
  fun theListsOwnShortcutOnlyClosesIt() {
    assertEquals(listOf<Command>(Command.HideShortcuts), shortcutListCommands(Command.ToggleShortcuts))
  }

  @Test
  fun aPopupOrTheNewTabMenuTakesTheListsPlaceWithoutClosingItFirst() {
    assertEquals(listOf<Command>(Command.TogglePopup("containers")), shortcutListCommands(Command.TogglePopup("containers")))
    assertEquals(listOf<Command>(Command.OpenNewTabMenu), shortcutListCommands(Command.OpenNewTabMenu))
  }
}
