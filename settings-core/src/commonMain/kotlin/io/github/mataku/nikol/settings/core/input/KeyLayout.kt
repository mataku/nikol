package io.github.mataku.nikol.settings.core.input

import io.github.mataku.nikol.settings.core.KeyBinding
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

sealed interface KeyAction {
  data class Builtin(val command: String) : KeyAction

  data class Popup(val id: String) : KeyAction

  /** One of the user's actions, by the name of its file or folder. */
  data class Action(val id: String) : KeyAction
}

data class PopupLens(val id: String, val name: String)

/** One of the user's actions as the shortcuts list it: [id] is the name of its file or folder, which a binding names, and [name] what the user reads. */
data class UserAction(val id: String, val name: String)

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

private class Default(val command: String, val description: String, val keys: List<KeyChord>, val fixed: Boolean = false)

private fun chords(vararg texts: String): List<KeyChord> = texts.map { keyChord(it)!! }

// Cmd+1 to Cmd+9 are one shortcut of nine keys, and Cmd+Q stays so that quitting never depends on the menu alone.
private val DEFAULTS = listOf(
  Default("workspace.create", "New workspace", chords("cmd+n")),
  Default("workspace.selectAt", "Go to workspace 1 – 9", (1..9).map { KeyChord("$it", cmd = true) }, fixed = true),
  Default("workspace.next", "Next workspace", chords("cmd+alt+]")),
  Default("workspace.previous", "Previous workspace", chords("cmd+alt+[")),
  Default("tab.create", "New tab", chords("cmd+t")),
  Default("tab.close", "Close pane", chords("cmd+w")),
  Default("tab.group.close", "Close tab", chords("cmd+shift+w")),
  Default("tab.next", "Next tab", chords("cmd+shift+]")),
  Default("tab.previous", "Previous tab", chords("cmd+shift+[")),
  Default("tab.nextWaiting", "Next agent waiting for you", chords("cmd+j")),
  Default("pane.splitRight", "Split right", chords("cmd+d")),
  Default("pane.splitDown", "Split down", chords("cmd+shift+d")),
  Default("pane.focusLeft", "Go to the pane on the left", chords("cmd+alt+left")),
  Default("pane.focusRight", "Go to the pane on the right", chords("cmd+alt+right")),
  Default("pane.focusUp", "Go to the pane above", chords("cmd+alt+up")),
  Default("pane.focusDown", "Go to the pane below", chords("cmd+alt+down")),
  Default("pane.next", "Next pane", chords("cmd+]")),
  Default("pane.previous", "Previous pane", chords("cmd+[")),
  Default("pane.equalize", "Make panes the same size", chords("cmd+ctrl+=")),
  Default("terminal.copy", "Copy", chords("cmd+c")),
  Default("terminal.paste", "Paste", chords("cmd+v")),
  Default("terminal.find", "Find", chords("cmd+f")),
  Default("terminal.findNext", "Find next (older)", chords("cmd+g")),
  Default("terminal.findPrevious", "Find previous (newer)", chords("cmd+shift+g")),
  Default("app.settings.open", "Settings", chords("cmd+,")),
  Default("app.shortcuts.toggle", "Show shortcuts", chords("cmd+/")),
  Default("app.quit", "Quit", chords("cmd+q"), fixed = true),
)

private const val POPUP_COMMAND = "lens.popup.toggle"
private const val ACTION_COMMAND = "action.run"

private fun idOf(binding: KeyBinding): String? = ((binding.args?.get("id") as? JsonPrimitive)?.takeIf { it.isString }?.content)?.ifBlank { null }

internal fun actionOf(binding: KeyBinding): KeyAction? = when (binding.command) {
  POPUP_COMMAND -> idOf(binding)?.let(KeyAction::Popup)
  ACTION_COMMAND -> idOf(binding)?.let(KeyAction::Action)
  else -> DEFAULTS.firstOrNull { it.command == binding.command }?.let { KeyAction.Builtin(it.command) }
}

/** Which keys each action gets from the defaults and [bindings], with a problem for each binding nikol cannot follow. */
class KeyLayout(val rows: List<KeyRow>, val problems: List<String>, val chords: Map<KeyAction, List<KeyChord>>)

/** The names of the built-in commands a shortcut can run. */
val KEY_COMMANDS: List<String> = DEFAULTS.map { it.command }

fun keyLayout(bindings: List<KeyBinding>, popups: List<PopupLens> = emptyList(), actions: List<UserAction> = emptyList()): KeyLayout {
  val problems = mutableListOf<String>()
  val overrides = overridesOf(bindings, problems)
  val names = popups.associate { it.id to it.name }
  val actionNames = actions.associate { it.id to it.name }
  val describe = { action: KeyAction -> descriptionOf(action, names, actionNames) }
  val assignment = assign(overrides, describe, problems)
  val popupActions = (popups.map { KeyAction.Popup(it.id) } + overrides.keys.filterIsInstance<KeyAction.Popup>()).distinct()
  val userActions = (actions.map { KeyAction.Action(it.id) } + overrides.keys.filterIsInstance<KeyAction.Action>()).distinct()
  return KeyLayout(rowsOf(assignment, popupActions + userActions, describe), problems, assignment.chords)
}

private fun defaultOf(command: String): Default = DEFAULTS.first { it.command == command }

private fun descriptionOf(action: KeyAction, popupNames: Map<String, String>, actionNames: Map<String, String>): String = when (action) {
  is KeyAction.Builtin -> defaultOf(action.command).description
  is KeyAction.Popup -> "Open ${popupNames[action.id] ?: action.id}"
  is KeyAction.Action -> "Run ${actionNames[action.id] ?: action.id}"
}

private fun overridesOf(bindings: List<KeyBinding>, problems: MutableList<String>): Map<KeyAction, KeyChord?> {
  val overrides = linkedMapOf<KeyAction, KeyChord?>()
  for (binding in bindings) {
    val action = actionOf(binding)
    val default = (action as? KeyAction.Builtin)?.let { defaultOf(it.command) }
    when {
      action == null && binding.command == POPUP_COMMAND -> problems += "$POPUP_COMMAND needs the popup lens's folder name as args.id"
      action == null && binding.command == ACTION_COMMAND -> problems += "$ACTION_COMMAND needs the name of the action's file or folder as args.id"
      action == null -> problems += "${binding.command.ifBlank { "(no command)" }} cannot have a shortcut"
      default?.fixed == true -> problems += "${default.description} cannot be changed"
      else -> {
        val chord = binding.key?.let { text -> keyChord(text) ?: null.also { problems += "\"$text\" is not a key Nikol can read" } }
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

private fun rowsOf(assignment: Assignment, popupActions: List<KeyAction>, describe: (KeyAction) -> String): List<KeyRow> =
  DEFAULTS.map { default ->
    val action = KeyAction.Builtin(default.command)
    val keys = assignment.chords[action].orEmpty()
    KeyRow(action, default.description, keys, changed = keys != default.keys, fixed = default.fixed, problem = assignment.problems[action])
  } + popupActions.map { action ->
    val keys = assignment.chords[action].orEmpty()
    KeyRow(action, describe(action), keys, changed = keys.isNotEmpty(), fixed = false, problem = assignment.problems[action])
  }

fun setKey(bindings: List<KeyBinding>, action: KeyAction, chord: KeyChord?): List<KeyBinding> {
  val kept = resetKey(bindings, action)
  return when (action) {
    is KeyAction.Builtin -> {
      val default = DEFAULTS.firstOrNull { it.command == action.command } ?: return bindings
      if (default.fixed || listOfNotNull(chord) == default.keys) kept else kept + KeyBinding(chord?.text, action.command)
    }
    is KeyAction.Popup -> if (chord == null) kept else kept + KeyBinding(chord.text, POPUP_COMMAND, JsonObject(mapOf("id" to JsonPrimitive(action.id))))
    is KeyAction.Action -> if (chord == null) kept else kept + KeyBinding(chord.text, ACTION_COMMAND, JsonObject(mapOf("id" to JsonPrimitive(action.id))))
  }
}

fun resetKey(bindings: List<KeyBinding>, action: KeyAction): List<KeyBinding> = bindings.filter { actionOf(it) != action }
