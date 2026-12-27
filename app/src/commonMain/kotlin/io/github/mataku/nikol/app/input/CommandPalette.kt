package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.app.state.Command

/** One command the shortcut list can run, with the key that runs it, or an empty label for a command without one. */
data class PaletteEntry(val description: String, val keyLabel: String, val command: Command)

private const val SELECT_WORKSPACE = "workspace.selectAt"

private val WHITESPACE = Regex("\\s+")

// Go to workspace 1 – 9 is one shortcut of nine keys; as one entry, running it could only ever go to the first workspace.
fun paletteEntries(keys: KeyMap): List<PaletteEntry> = keys.rows.flatMap { row ->
  when (val action = row.action) {
    is KeyAction.Builtin -> if (action.command == SELECT_WORKSPACE) {
      row.keys.mapIndexed { index, chord -> PaletteEntry("Go to workspace ${index + 1}", chord.label, commandOf(action.command, index)) }
    } else {
      listOf(PaletteEntry(row.description, row.label, commandOf(action.command, 0)))
    }
    // A binding can name a popup lens that is gone; opening it would show an empty popup.
    is KeyAction.Popup -> if (action.id in keys.popupIds) listOf(PaletteEntry(row.description, row.label, Command.TogglePopup(action.id))) else emptyList()
    // Likewise an action that is gone: running it would do nothing.
    is KeyAction.Action -> if (action.id in keys.actionIds) listOf(PaletteEntry(row.description, row.label, Command.RunAction(action.id))) else emptyList()
  }
}

/** The entries whose description holds every word of [query], ignoring case, in the list's order. */
fun paletteMatches(entries: List<PaletteEntry>, query: String): List<PaletteEntry> {
  val words = query.trim().split(WHITESPACE).filter { it.isNotEmpty() }
  if (words.isEmpty()) return entries
  return entries.filter { entry -> words.all { entry.description.contains(it, ignoreCase = true) } }
}

/**
 * The entry Return runs: the selected one of the list on screen, filtered by [shown], or the first match of [typed] when the field
 * already holds more than the list was drawn from.
 */
// The list follows the field a frame late, so a Return typed right after a key or a paste would otherwise run a row of the old list.
fun paletteSubmitted(entries: List<PaletteEntry>, shown: String, typed: String, selected: Int): PaletteEntry? =
  if (typed == shown) paletteMatches(entries, shown).getOrNull(selected) else paletteMatches(entries, typed).firstOrNull()

/** The selection after moving it by [delta] among [count] entries, stopping at the ends. */
fun movedSelection(selected: Int, delta: Int, count: Int): Int = if (count == 0) 0 else (selected + delta).coerceIn(0, count - 1)

sealed interface PaletteKey {
  data class Run(val commands: List<Command>) : PaletteKey

  data class Move(val delta: Int) : PaletteKey

  /** Run the selected entry. */
  data object Submit : PaletteKey

  /** Taken by the list and doing nothing, such as Tab, which would move the keyboard out of the field. */
  data object Ignore : PaletteKey

  data object ToField : PaletteKey
}

/** What a key pressed in the shortcut list's filter field does; while an IME composes, every key is the IME's, so Return commits rather than runs. */
fun paletteKey(keys: KeyMap, chord: KeyChord, composing: Boolean): PaletteKey {
  if (composing) return PaletteKey.ToField
  val plain = !chord.hasModifier && !chord.shift
  val command = keys.command(chord)
  return when {
    plain && chord.key == "escape" -> PaletteKey.Run(listOf(Command.HideShortcuts))
    plain && chord.key == "up" -> PaletteKey.Move(-1)
    plain && chord.key == "down" -> PaletteKey.Move(1)
    plain && chord.key == "enter" -> PaletteKey.Submit
    !chord.hasModifier && chord.key == "tab" -> PaletteKey.Ignore
    takenByField(chord, command != null) -> PaletteKey.ToField
    command != null -> PaletteKey.Run(shortcutListCommands(command))
    else -> PaletteKey.ToField
  }
}
