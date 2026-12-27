package io.github.mataku.nikol.lens.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The error of a call to a command that "permissions.exec" does not name. */
const val PERMISSION_DENIED = "permission-denied"

/** The error of a call whose arguments or parameters the command does not take. */
const val INVALID_PARAMS = "invalid-params"

/** The error of a call to a command whose "directory" is not a folder when the program is to start. */
const val NO_DIRECTORY = "no-directory"

/** The longest value a lens may pass for a parameter, the longest path macOS opens. */
const val MAX_PARAM_CHARS = 1024

/** The most characters of parameter values an "exec" event repeats; a value past them comes back as null. */
const val MAX_ECHOED_CHARS = 8 * 1024

/** The most characters a command's arguments may hold in all, half of what macOS passes to a program, leaving the rest to its environment. */
const val MAX_ARGS_CHARS = 512 * 1024

/** What a lens passed for a parameter: one text, or a list of them for a list parameter; null stands for a value that is not text or a number. */
sealed interface ParamValue {
  data class One(val text: String?) : ParamValue

  data class Many(val texts: List<String?>) : ParamValue
}

sealed interface CommandRun {
  /** [directory] is the folder to run in, as the manifest wrote it or the lens passed it; null for the home folder. */
  data class Run(val program: String, val args: List<String>, val directory: String? = null) : CommandRun

  /** [reason] is for the log; the lens hears only [error]. */
  data class Refused(val error: String, val reason: String) : CommandRun
}

/** What to run for a call to exec as the bootstrap script sends it: "command", and "args" as a list or "params" as an object, null when the lens passed something else. */
fun commandRun(permissions: LensPermissions, call: JsonObject, ttys: Set<String>): CommandRun {
  val name = (call["command"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
  val args = (call["args"] as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { arg -> arg.isString }?.content.orEmpty() }
  val params = when (val given = call["params"]) {
    null -> null
    // One past the most a list may hold is enough to refuse it, without reading the rest of a long one.
    is JsonObject -> given.mapValues { (_, value) -> if (value is JsonArray) ParamValue.Many(value.take(MAX_LIST_VALUES + 1).map(::text)) else ParamValue.One(text(value)) }
    else -> return if (name in permissions.commands) CommandRun.Refused(INVALID_PARAMS, "takes parameters as an object") else commandRun(permissions, name, null, null, ttys)
  }
  return commandRun(permissions, name, args, params, ttys)
}

private fun text(value: JsonElement): String? = (value as? JsonPrimitive)?.takeIf { it.isString }?.content

/**
 * What to run for a lens's call to the command [name]: [args] when the lens passed a list, [params] when it passed an object.
 * A command that takes any arguments gets no checks, since its program may already run anything; the checks on parameters keep a command written with fixed arguments to what its author wrote.
 * [ttys] are the terminals the lens's tree holds now.
 */
fun commandRun(permissions: LensPermissions, name: String, args: List<String>?, params: Map<String, ParamValue>?, ttys: Set<String>): CommandRun {
  val command = permissions.commands[name] ?: return CommandRun.Refused(PERMISSION_DENIED, "is not in \"permissions.exec\" of manifest.json")
  val fixed = command.args ?: run {
    if (params != null) return CommandRun.Refused(INVALID_PARAMS, "takes a list of arguments, not parameters")
    return CommandRun.Run(command.program, args.orEmpty(), command.directory)
  }
  if (args != null) return CommandRun.Refused(INVALID_PARAMS, "takes parameters by name, not a list of arguments")
  val given = params.orEmpty()
  val wanted = command.params
  (wanted - given.keys).firstOrNull()?.let { return CommandRun.Refused(INVALID_PARAMS, "needs the parameter \"$it\"") }
  (given.keys - wanted).firstOrNull()?.let { return CommandRun.Refused(INVALID_PARAMS, "has no parameter \"${it.take(MAX_COMMAND_NAME)}\"") }
  val values = HashMap<String, List<String>>()
  for (param in wanted) {
    valuesProblem(values, command, param, given.getValue(param), ttys)?.let { return CommandRun.Refused(INVALID_PARAMS, it) }
  }
  val run = fixed.flatMap { arg -> PARAM.matchEntire(arg)?.let { values.getValue(it.groupValues[1]) } ?: listOf(arg) }
  // Past the system's limit the program would fail to start with no word of why.
  if (run.sumOf { it.length + 1 } > MAX_ARGS_CHARS) return CommandRun.Refused(INVALID_PARAMS, "has arguments longer than $MAX_ARGS_CHARS characters in all")
  val param = command.directoryParam ?: return CommandRun.Run(command.program, run, command.directory)
  return folderRun(command.program, run, param, values.getValue(param).single())
}

// A relative path would be read against the home folder, and "~" is the shell's, which no shell reads here.
private fun folderRun(program: String, args: List<String>, param: String, folder: String): CommandRun =
  if (folder.startsWith('/')) CommandRun.Run(program, args, folder) else CommandRun.Refused(INVALID_PARAMS, "takes an absolute path for \"$param\", the folder it runs in")

/** Puts the arguments [value] becomes for [param] into [values], or says why Nikol refuses it. */
private fun valuesProblem(values: MutableMap<String, List<String>>, command: LensCommand, param: String, value: ParamValue, ttys: Set<String>): String? {
  val texts = when (value) {
    is ParamValue.One -> if (param in command.lists) return "takes a list for \"$param\"" else listOf(value.text)
    is ParamValue.Many -> when {
      param !in command.lists -> return "takes one value for \"$param\", not a list"
      value.texts.size > MAX_LIST_VALUES -> return "takes at most $MAX_LIST_VALUES values for \"$param\""
      else -> value.texts
    }
  }
  values[param] = texts.map { text ->
    text ?: return "takes text or a number for \"$param\""
    paramProblem(text, ttys)?.let { return "refused the value of \"$param\": $it" }
    text
  }
  return null
}

private fun paramProblem(value: String, ttys: Set<String>): String? = when {
  value.length > MAX_PARAM_CHARS -> "it is longer than $MAX_PARAM_CHARS characters"
  value.any { it.isISOControl() } -> "it holds a control character"
  // Before a `--` the program would read it as an option, such as git's `--upload-pack=<command>`.
  value.startsWith('-') -> "it starts with -, which the program could read as an option"
  // Read against home alone it would pass, but another parameter may move the program to another folder, such as git's `-C /`.
  !value.startsWith('/') && mayReachDevices(value) -> "it is a relative path that starts at dev or goes up with .."
  // Another tab's terminal would give the program the keys typed there, such as a password.
  // Compared without case, since the startup disk ignores it and /DEV/ttys001 opens the same terminal.
  devicePath(value)?.let { device -> ttys.none { it.equals(device, ignoreCase = true) } } == true -> "it is a device other than a terminal of this lens"
  else -> null
}

private fun mayReachDevices(value: String): Boolean {
  if ('/' !in value) return false
  val parts = value.split('/').filter { it.isNotEmpty() && it != "." }
  return ".." in parts || parts.firstOrNull()?.equals("dev", ignoreCase = true) == true
}

// Normalized as text rather than resolved on disk, since the check runs on the lens's call; where links lead is looked at off it, right before the program starts.
private fun devicePath(value: String): String? {
  if (!value.startsWith('/')) return null
  val parts = ArrayList<String>()
  for (part in value.split('/')) {
    when (part) {
      "", "." -> Unit
      ".." -> parts.removeLastOrNull()
      else -> parts += part
    }
  }
  return if (parts.firstOrNull()?.equals("dev", ignoreCase = true) == true) parts.joinToString("/", prefix = "/") else null
}

/** The texts a lens passed for the parameters of the command [name], which [commandRun] let through; none for a command that takes any arguments. */
fun passedTexts(permissions: LensPermissions, name: String, params: JsonElement?): List<String> {
  val command = permissions.commands[name]?.takeIf { it.args != null } ?: return emptyList()
  val given = params as? JsonObject ?: return emptyList()
  return command.params.flatMap { param ->
    when (val value = given[param]) {
      is JsonArray -> value.mapNotNull(::text)
      null -> emptyList()
      else -> listOfNotNull(text(value))
    }
  }
}

/**
 * What the "exec" event repeats of a call to [name], so that a lens tells its calls apart by what it ran: the command's name, and the values passed for the parameters the command takes, or null for a command the manifest does not name or a call without an object.
 * Keys the command does not take are left out, since a lens may pass any number of them.
 */
fun execCall(permissions: LensPermissions, name: String, params: JsonElement?): Map<String, JsonElement> {
  val command = permissions.commands[name]
  val wanted = command?.params
  val values = (params as? JsonObject)?.takeIf { wanted != null }?.let { given ->
    // A call refused as busy keeps what it repeats until its event is sent, and a lens may make a thousand such calls in one go.
    var left = MAX_ECHOED_CHARS
    // Each value counts at least one, so that a list of nulls is bounded too.
    fun echo(value: JsonElement): JsonElement {
      val text = text(value)?.take(MAX_PARAM_CHARS)?.takeIf { it.length <= left }
      left -= maxOf(text?.length ?: 0, 1)
      return text?.let(::JsonPrimitive) ?: JsonNull
    }
    JsonObject(
      given.filterKeys { it in wanted.orEmpty() }.mapValues { (key, value) ->
        when {
          value !is JsonArray -> echo(value)
          key in command?.lists.orEmpty() -> JsonArray(value.asSequence().take(MAX_LIST_VALUES).takeWhile { left > 0 }.map(::echo).toList())
          else -> JsonNull
        }
      },
    )
  }
  return mapOf("command" to JsonPrimitive(name.take(MAX_COMMAND_NAME)), "params" to (values ?: JsonNull))
}
