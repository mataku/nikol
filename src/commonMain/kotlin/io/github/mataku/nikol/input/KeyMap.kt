package io.github.mataku.nikol.input

import io.github.mataku.nikol.settings.KeyBinding
import io.github.mataku.nikol.state.Command
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

sealed interface KeyAction {
  data class Builtin(val command: String) : KeyAction

  data class Popup(val id: String) : KeyAction
}

data class PopupMod(val id: String, val name: String)

data class KeyRow(
  val action: KeyAction,
  val description: String,
  val keys: List<KeyChord>,
  val changed: Boolean,
  val fixed: Boolean,
  val problem: String? = null,
) {
  val label: String get() = if (keys.size > 1) "${keys.first().label} – ${keys.last().label}" else keys.firstOrNull()?.label.orEmpty()
}

private class Default(val command: String, val description: String, val keys: List<KeyChord>, val fixed: Boolean = false, val make: (Int) -> Command)

private fun chords(vararg texts: String): List<KeyChord> = texts.map { keyChord(it)!! }

// Cmd+1 to Cmd+9 are one shortcut of nine keys, and Cmd+Q stays so that quitting never depends on the menu alone.
private val DEFAULTS = listOf(
  Default("workspace.create", "New workspace", chords("cmd+n")) { Command.CreateWorkspace() },
  Default("workspace.selectAt", "Go to workspace 1 – 9", (1..9).map { KeyChord("$it", cmd = true) }, fixed = true) { Command.SelectWorkspaceAt(it) },
  Default("workspace.next", "Next workspace", chords("cmd+alt+]")) { Command.NextWorkspace },
  Default("workspace.previous", "Previous workspace", chords("cmd+alt+[")) { Command.PreviousWorkspace },
  Default("tab.create", "New tab", chords("cmd+t")) { Command.CreateTab() },
  Default("tab.close", "Close tab", chords("cmd+w")) { Command.CloseTab() },
  Default("tab.next", "Next tab", chords("cmd+shift+]")) { Command.NextTab },
  Default("tab.previous", "Previous tab", chords("cmd+shift+[")) { Command.PreviousTab },
  Default("terminal.copy", "Copy", chords("cmd+c")) { Command.Copy },
  Default("terminal.paste", "Paste", chords("cmd+v")) { Command.Paste },
  Default("app.settings.open", "Settings", chords("cmd+,")) { Command.OpenSettings() },
  Default("app.shortcuts.toggle", "Show shortcuts", chords("cmd+/")) { Command.ToggleShortcuts },
  Default("app.quit", "Quit", chords("cmd+q"), fixed = true) { Command.Quit },
)

private const val POPUP_COMMAND = "mod.popup.toggle"

class KeyMap internal constructor(val rows: List<KeyRow>, val problems: List<String>, private val bindings: Map<KeyChord, Command>) {
  fun command(chord: KeyChord): Command? = bindings[chord]

  fun userOf(chord: KeyChord, except: KeyAction): KeyRow? = rows.firstOrNull { it.action != except && chord in it.keys }

  companion object {
    val DEFAULT: KeyMap = keyMap(emptyList())
  }
}

private fun actionOf(binding: KeyBinding): KeyAction? = when (binding.command) {
  POPUP_COMMAND -> ((binding.args?.get("id") as? JsonPrimitive)?.takeIf { it.isString }?.content)?.ifBlank { null }?.let(KeyAction::Popup)
  else -> DEFAULTS.firstOrNull { it.command == binding.command }?.let { KeyAction.Builtin(it.command) }
}

fun keyMap(bindings: List<KeyBinding>, popups: List<PopupMod> = emptyList()): KeyMap {
  val problems = mutableListOf<String>()
  val overrides = overridesOf(bindings, problems)
  val names = popups.associate { it.id to it.name }
  val describe = { action: KeyAction -> descriptionOf(action, names) }
  val assignment = assign(overrides, describe, problems)
  val popupActions = (popups.map { KeyAction.Popup(it.id) } + overrides.keys.filterIsInstance<KeyAction.Popup>()).distinct()
  return KeyMap(rowsOf(assignment, popupActions, describe), problems, commandsOf(assignment.chords))
}

private fun defaultOf(command: String): Default = DEFAULTS.first { it.command == command }

private fun descriptionOf(action: KeyAction, popupNames: Map<String, String>): String = when (action) {
  is KeyAction.Builtin -> defaultOf(action.command).description
  is KeyAction.Popup -> "Open ${popupNames[action.id] ?: action.id}"
}

private fun overridesOf(bindings: List<KeyBinding>, problems: MutableList<String>): Map<KeyAction, KeyChord?> {
  val overrides = linkedMapOf<KeyAction, KeyChord?>()
  for (binding in bindings) {
    val action = actionOf(binding)
    val default = (action as? KeyAction.Builtin)?.let { defaultOf(it.command) }
    when {
      action == null && binding.command == POPUP_COMMAND -> problems += "$POPUP_COMMAND needs the popup mod's folder name as args.id"
      action == null -> problems += "${binding.command.ifBlank { "(no command)" }} cannot have a shortcut"
      default?.fixed == true -> problems += "${default.description} cannot be changed"
      else -> {
        val chord = binding.key?.let { text -> keyChord(text) ?: null.also { problems += "\"$text\" is not a key nikol can read" } }
        when {
          binding.key != null && chord == null -> Unit
          chord != null && !chord.hasModifier -> problems += "${chord.label} needs ⌘, ⌥ or ⌃"
          else -> {
            overrides.remove(action)
            overrides[action] = chord
          }
        }
      }
    }
  }
  return overrides
}

private class Assignment(val chords: Map<KeyAction, List<KeyChord>>, val problems: Map<KeyAction, String>)

private fun assign(overrides: Map<KeyAction, KeyChord?>, describe: (KeyAction) -> String, problems: MutableList<String>): Assignment {
  val claimed = mutableMapOf<KeyChord, String>()
  val assigned = mutableMapOf<KeyAction, List<KeyChord>>()
  val rowProblems = mutableMapOf<KeyAction, String>()
  fun claim(action: KeyAction, chords: List<KeyChord>): Boolean {
    if (chords.any { it in claimed }) return false
    chords.forEach { claimed[it] = describe(action) }
    assigned[action] = chords
    return true
  }
  DEFAULTS.filter { it.fixed }.forEach { claim(KeyAction.Builtin(it.command), it.keys) }
  DEFAULTS.filter { !it.fixed && KeyAction.Builtin(it.command) !in overrides }.forEach { claim(KeyAction.Builtin(it.command), it.keys) }
  for ((action, chord) in overrides) {
    if (chord == null) {
      assigned[action] = emptyList()
      continue
    }
    if (claim(action, listOf(chord))) continue
    val problem = "${chord.label} is used by ${claimed.getValue(chord)}"
    problems += problem
    rowProblems[action] = problem
    val fallback = (action as? KeyAction.Builtin)?.let { defaultOf(it.command).keys }.orEmpty()
    if (!claim(action, fallback)) assigned[action] = emptyList()
  }
  return Assignment(assigned, rowProblems)
}

private fun rowsOf(assignment: Assignment, popupActions: List<KeyAction.Popup>, describe: (KeyAction) -> String): List<KeyRow> =
  DEFAULTS.map { default ->
    val action = KeyAction.Builtin(default.command)
    val keys = assignment.chords[action].orEmpty()
    KeyRow(action, default.description, keys, changed = keys != default.keys, fixed = default.fixed, problem = assignment.problems[action])
  } + popupActions.map { action ->
    val keys = assignment.chords[action].orEmpty()
    KeyRow(action, describe(action), keys, changed = keys.isNotEmpty(), fixed = false, problem = assignment.problems[action])
  }

private fun commandsOf(assigned: Map<KeyAction, List<KeyChord>>): Map<KeyChord, Command> = buildMap {
  for ((action, chords) in assigned) {
    chords.forEachIndexed { index, chord ->
      put(
        chord,
        when (action) {
          is KeyAction.Builtin -> defaultOf(action.command).make(index)
          is KeyAction.Popup -> Command.TogglePopup(action.id)
        },
      )
    }
  }
}

fun setKey(bindings: List<KeyBinding>, action: KeyAction, chord: KeyChord?): List<KeyBinding> {
  val kept = resetKey(bindings, action)
  return when (action) {
    is KeyAction.Builtin -> {
      val default = DEFAULTS.firstOrNull { it.command == action.command } ?: return bindings
      if (default.fixed || listOfNotNull(chord) == default.keys) kept else kept + KeyBinding(chord?.text, action.command)
    }
    is KeyAction.Popup -> if (chord == null) kept else kept + KeyBinding(chord.text, POPUP_COMMAND, JsonObject(mapOf("id" to JsonPrimitive(action.id))))
  }
}

fun resetKey(bindings: List<KeyBinding>, action: KeyAction): List<KeyBinding> = bindings.filter { actionOf(it) != action }
