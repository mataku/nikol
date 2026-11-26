package io.github.mataku.nikol.input

import io.github.mataku.nikol.state.Command
import java.awt.event.InputEvent
import java.awt.event.KeyEvent

class Shortcut(
  val keys: String,
  val description: String,
  val modifiers: Int,
  val keyCodes: List<Int>,
  val command: (index: Int) -> Command,
)

private const val CMD = InputEvent.META_DOWN_MASK
private const val SHIFT_CMD = InputEvent.META_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK
private const val OPTION_CMD = InputEvent.META_DOWN_MASK or InputEvent.ALT_DOWN_MASK

val shortcuts: List<Shortcut> = listOf(
  Shortcut("⌘N", "New workspace", CMD, listOf(KeyEvent.VK_N)) { Command.CreateWorkspace() },
  Shortcut("⌘1 – ⌘9", "Go to workspace 1 – 9", CMD, (KeyEvent.VK_1..KeyEvent.VK_9).toList()) { Command.SelectWorkspaceAt(it) },
  Shortcut("⌥⌘]", "Next workspace", OPTION_CMD, listOf(KeyEvent.VK_CLOSE_BRACKET)) { Command.NextWorkspace },
  Shortcut("⌥⌘[", "Previous workspace", OPTION_CMD, listOf(KeyEvent.VK_OPEN_BRACKET)) { Command.PreviousWorkspace },
  Shortcut("⌘T", "New tab", CMD, listOf(KeyEvent.VK_T)) { Command.CreateTab },
  Shortcut("⌘W", "Close tab", CMD, listOf(KeyEvent.VK_W)) { Command.CloseTab() },
  Shortcut("⇧⌘]", "Next tab", SHIFT_CMD, listOf(KeyEvent.VK_CLOSE_BRACKET)) { Command.NextTab },
  Shortcut("⇧⌘[", "Previous tab", SHIFT_CMD, listOf(KeyEvent.VK_OPEN_BRACKET)) { Command.PreviousTab },
  Shortcut("⌘C", "Copy", CMD, listOf(KeyEvent.VK_C)) { Command.Copy },
  Shortcut("⌘V", "Paste", CMD, listOf(KeyEvent.VK_V)) { Command.Paste },
  Shortcut("⌘,", "Settings", CMD, listOf(KeyEvent.VK_COMMA)) { Command.OpenSettings },
  Shortcut("⌘/", "Show shortcuts", CMD, listOf(KeyEvent.VK_SLASH)) { Command.ToggleShortcuts },
  Shortcut("⌘Q", "Quit", CMD, listOf(KeyEvent.VK_Q)) { Command.Quit },
)

private const val MODIFIERS = InputEvent.META_DOWN_MASK or InputEvent.CTRL_DOWN_MASK or InputEvent.ALT_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK

fun shortcut(event: KeyEvent): Command? {
  if (event.id != KeyEvent.KEY_PRESSED) return null
  val modifiers = event.modifiersEx and MODIFIERS
  return shortcuts.firstNotNullOfOrNull { shortcut ->
    shortcut.keyCodes.indexOf(event.keyCode).takeIf { it >= 0 && modifiers == shortcut.modifiers }?.let(shortcut.command)
  }
}
