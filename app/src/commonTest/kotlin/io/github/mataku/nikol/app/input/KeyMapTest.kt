package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.settings.core.input.UserAction
import io.github.mataku.nikol.settings.core.KeyBinding
import io.github.mataku.nikol.settings.core.input.KEY_COMMANDS
import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.settings.core.input.keyChord
import io.github.mataku.nikol.settings.core.input.resetKey
import io.github.mataku.nikol.settings.core.input.setKey
import io.github.mataku.nikol.app.state.Command
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeyMapTest {
  private fun chord(text: String) = keyChord(text)!!

  private fun popup(id: String) = JsonObject(mapOf("id" to JsonPrimitive(id)))

  @Test
  fun readsAChordInAnyOrderAndCase() {
    assertEquals(KeyChord("c", cmd = true, shift = true), keyChord("cmd+shift+c"))
    assertEquals(KeyChord("c", cmd = true, shift = true), keyChord(" Shift + CMD + C "))
    assertEquals(KeyChord("f5", ctrl = true, alt = true), keyChord("ctrl+alt+f5"))
    assertEquals(KeyChord("]", cmd = true, alt = true), keyChord("option+command+]"))
    assertEquals("cmd+shift+c", chord("shift+cmd+c").text)
    assertEquals("⌃⌥⇧⌘C", chord("cmd+shift+alt+ctrl+c").label)
    assertEquals("⌘,", chord("cmd+,").label)
    assertEquals("⌘↑", chord("cmd+up").label)
  }

  @Test
  fun refusesChordsItCannotRead() {
    assertNull(keyChord(""))
    assertNull(keyChord("cmd+"))
    assertNull(keyChord("cmd+shift"))
    assertNull(keyChord("cmd+c+d"))
    assertNull(keyChord("hyper+c"))
    assertNull(keyChord("cmd+cmd+c"))
    assertNull(keyChord("cmd+é"))
  }

  @Test
  fun theDefaultsRunTheBuiltInCommands() {
    val keys = keyMap(emptyList())
    assertEquals(Command.CreateTab(), keys.command(chord("cmd+t")))
    assertEquals(Command.CloseTab(), keys.command(chord("cmd+w")))
    assertEquals(Command.SelectWorkspaceAt(0), keys.command(chord("cmd+1")))
    assertEquals(Command.SelectWorkspaceAt(8), keys.command(chord("cmd+9")))
    assertEquals(Command.NextWorkspace, keys.command(chord("cmd+alt+]")))
    assertEquals(Command.Quit, keys.command(chord("cmd+q")))
    assertNull(keys.command(chord("cmd+shift+c")))
    assertTrue(keys.problems.isEmpty())
  }

  @Test
  fun aPopupKeyOpensThePopup() {
    val keys = keyMap(listOf(KeyBinding("cmd+shift+c", "lens.popup.toggle", popup("containers"))), listOf(PopupLens("containers", "Containers")))
    assertEquals(Command.TogglePopup("containers"), keys.command(chord("cmd+shift+c")))
    val row = keys.rows.single { it.action == KeyAction.Popup("containers") }
    assertEquals("Open Containers", row.description)
    assertEquals(listOf(chord("cmd+shift+c")), row.keys)
  }

  @Test
  fun anActionsKeyRunsItAndEveryActionHasARowNamedAfterIt() {
    val keys = keyMap(
      listOf(KeyBinding("cmd+shift+b", "action.run", popup("new-branch")), KeyBinding("cmd+shift+y", "action.run", popup("gone"))),
      actions = listOf(UserAction("new-branch", "New branch"), UserAction("status", "status")),
    )
    assertEquals(Command.RunAction("new-branch"), keys.command(chord("cmd+shift+b")))
    assertEquals(listOf("Run New branch" to "⇧⌘B", "Run status" to "", "Run gone" to "⇧⌘Y"), keys.rows.filter { it.action is KeyAction.Action }.map { it.description to it.label })
    assertEquals(emptyList(), keys.problems)
    assertEquals(listOf("action.run needs the name of the action's file or folder as args.id"), keyMap(listOf(KeyBinding("cmd+shift+b", "action.run"))).problems)
  }

  @Test
  fun everyPopupLensHasARowEvenWithoutAKey() {
    val keys = keyMap(emptyList(), listOf(PopupLens("launcher", "Launcher")))
    assertEquals(emptyList(), keys.rows.single { it.action == KeyAction.Popup("launcher") }.keys)
  }

  @Test
  fun aBuiltInShortcutMovesAndCanBeRemoved() {
    val keys = keyMap(listOf(KeyBinding("cmd+shift+t", "tab.create"), KeyBinding(null, "tab.close")))
    assertEquals(Command.CreateTab(), keys.command(chord("cmd+shift+t")))
    assertNull(keys.command(chord("cmd+t")))
    assertNull(keys.command(chord("cmd+w")))
    val create = keys.rows.single { it.action == KeyAction.Builtin("tab.create") }
    assertTrue(create.changed)
    assertEquals(listOf(chord("cmd+shift+t")), create.keys)
  }

  @Test
  fun aFreedKeyCanBeTakenByAnotherShortcut() {
    val keys = keyMap(listOf(KeyBinding("cmd+shift+t", "tab.create"), KeyBinding("cmd+t", "lens.popup.toggle", popup("c"))))
    assertEquals(Command.TogglePopup("c"), keys.command(chord("cmd+t")))
    assertTrue(keys.problems.isEmpty(), keys.problems.toString())
  }

  @Test
  fun fixedShortcutsCannotBeChanged() {
    val keys = keyMap(listOf(KeyBinding("cmd+shift+q", "app.quit"), KeyBinding(null, "workspace.selectAt")))
    assertEquals(Command.Quit, keys.command(chord("cmd+q")))
    assertNull(keys.command(chord("cmd+shift+q")))
    assertEquals(Command.SelectWorkspaceAt(2), keys.command(chord("cmd+3")))
    assertEquals(2, keys.problems.size)
    assertTrue(keys.rows.single { it.action == KeyAction.Builtin("app.quit") }.fixed)
  }

  @Test
  fun aKeyInUseIsRefusedAndTheShortcutKeepsItsOwnKey() {
    val keys = keyMap(listOf(KeyBinding("cmd+t", "tab.close"), KeyBinding("cmd+q", "lens.popup.toggle", popup("c"))))
    assertEquals(Command.CreateTab(), keys.command(chord("cmd+t")))
    assertEquals(Command.CloseTab(), keys.command(chord("cmd+w")))
    assertEquals(Command.Quit, keys.command(chord("cmd+q")))
    assertEquals(listOf("⌘T is used by New tab", "⌘Q is used by Quit"), keys.problems)
    assertEquals("⌘T is used by New tab", keys.rows.single { it.action == KeyAction.Builtin("tab.close") }.problem)
  }

  @Test
  fun theSecondUseOfAKeyIsRefused() {
    val keys = keyMap(listOf(KeyBinding("cmd+shift+c", "lens.popup.toggle", popup("a")), KeyBinding("cmd+shift+c", "lens.popup.toggle", popup("b"))))
    assertEquals(Command.TogglePopup("a"), keys.command(chord("cmd+shift+c")))
    assertEquals(listOf("⇧⌘C is used by Open a"), keys.problems)
  }

  @Test
  fun refusesKeysAndCommandsItCannotUse() {
    val keys = keyMap(
      listOf(
        KeyBinding("c", "lens.popup.toggle", popup("a")),
        KeyBinding("shift+c", "lens.popup.toggle", popup("b")),
        KeyBinding("cmd+nope", "lens.popup.toggle", popup("c")),
        KeyBinding("cmd+shift+x", "terminal.paste.confirm"),
        KeyBinding("cmd+shift+y", "lens.popup.toggle"),
      ),
    )
    assertEquals(5, keys.problems.size, keys.problems.toString())
    assertNull(keys.command(chord("cmd+shift+x")))
    assertNull(keys.command(chord("cmd+shift+y")))
  }

  @Test
  fun settingAKeyKeepsOnlyWhatDiffersFromTheDefault() {
    val moved = setKey(emptyList(), KeyAction.Builtin("tab.create"), chord("cmd+shift+t"))
    assertEquals(listOf(KeyBinding("cmd+shift+t", "tab.create")), moved)
    assertEquals(emptyList(), setKey(moved, KeyAction.Builtin("tab.create"), chord("cmd+t")))
    assertEquals(listOf(KeyBinding(null, "tab.close")), setKey(emptyList(), KeyAction.Builtin("tab.close"), null))
    val opened = setKey(emptyList(), KeyAction.Popup("c"), chord("cmd+shift+c"))
    assertEquals(listOf(KeyBinding("cmd+shift+c", "lens.popup.toggle", popup("c"))), opened)
    assertEquals(emptyList(), setKey(opened, KeyAction.Popup("c"), null))
    assertEquals(emptyList(), resetKey(moved, KeyAction.Builtin("tab.create")))
  }

  @Test
  fun aKeyInUseIsFoundBeforeItIsSet() {
    val keys = keyMap(emptyList())
    assertEquals("New tab", keys.userOf(chord("cmd+t"), KeyAction.Popup("c"))?.description)
    assertNull(keys.userOf(chord("cmd+t"), KeyAction.Builtin("tab.create")))
    assertNull(keys.userOf(chord("cmd+shift+c"), KeyAction.Popup("c")))
  }
}

class KeyRecordingTest {
  private val keys = keyMap(emptyList())
  private val popup = KeyAction.Popup("containers")

  private fun record(text: String) = recordKey(keys, popup, keyChord(text) ?: KeyChord(text))

  @Test
  fun escapeCancelsAndDeleteTakesTheKeyAway() {
    assertEquals(Recorded.Cancel, record("escape"))
    assertEquals(Recorded.Clear, record("backspace"))
    assertEquals(Recorded.Clear, record("delete"))
  }

  @Test
  fun aKeyWithoutCommandOptionOrControlWaitsForAnother() {
    assertEquals(Recorded.Wait("⇧C needs ⌘, ⌥ or ⌃"), record("shift+c"))
    assertEquals(Recorded.Wait("C needs ⌘, ⌥ or ⌃"), record("c"))
  }

  @Test
  fun aKeyInUseIsNamedAndNotSet() {
    assertEquals(Recorded.Wait("⌘T is used by New tab"), record("cmd+t"))
  }

  @Test
  fun aFreeKeyIsSet() {
    assertEquals(Recorded.Set(KeyChord("c", cmd = true, shift = true)), record("cmd+shift+c"))
    assertEquals(Recorded.Set(KeyChord("t", cmd = true)), recordKey(keys, KeyAction.Builtin("tab.create"), KeyChord("t", cmd = true)))
  }

  @Test
  fun everyBuiltInShortcutRunsACommand() {
    assertEquals(KEY_COMMANDS.toSet(), COMMAND_NAMES)
  }
}
