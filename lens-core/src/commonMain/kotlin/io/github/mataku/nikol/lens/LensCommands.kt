package io.github.mataku.nikol.lens

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The error of a call to a command that "permissions.exec" does not name. */
const val PERMISSION_DENIED = "permission-denied"

/** The error of a call whose arguments or parameters the command does not take. */
const val INVALID_PARAMS = "invalid-params"

/** The longest value a lens may pass for a parameter, the longest path macOS opens. */
const val MAX_PARAM_CHARS = 1024

/** The most characters of parameter values an "exec" event repeats; a value past them comes back as null. */
const val MAX_ECHOED_CHARS = 8 * 1024

sealed interface CommandRun {
  data class Run(val program: String, val args: List<String>) : CommandRun

  /** [reason] is for the log; the lens hears only [error]. */
  data class Refused(val error: String, val reason: String) : CommandRun
}

/** What to run for a call to exec as the bootstrap script sends it: "command", and "args" as a list or "params" as an object, null when the lens passed something else. */
fun commandRun(permissions: LensPermissions, call: JsonObject, ttys: Set<String>): CommandRun {
  val name = (call["command"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
  val args = (call["args"] as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { arg -> arg.isString }?.content.orEmpty() }
  val params = when (val given = call["params"]) {
    null -> null
    is JsonObject -> given.mapValues { (_, value) -> (value as? JsonPrimitive)?.takeIf { it.isString }?.content }
    else -> return if (name in permissions.commands) CommandRun.Refused(INVALID_PARAMS, "takes parameters as an object") else commandRun(permissions, name, null, null, ttys)
  }
  return commandRun(permissions, name, args, params, ttys)
}

/**
 * What to run for a lens's call to the command [name]: [args] when the lens passed a list, [params] when it passed an object, whose values that are not text are null.
 * A command that takes any arguments gets no checks, since its program may already run anything; the checks on parameters keep a command written with fixed arguments to what its author wrote.
 * [ttys] are the terminals the lens's tree holds now.
 */
fun commandRun(permissions: LensPermissions, name: String, args: List<String>?, params: Map<String, String?>?, ttys: Set<String>): CommandRun {
  val command = permissions.commands[name] ?: return CommandRun.Refused(PERMISSION_DENIED, "is not in \"permissions.exec\" of manifest.json")
  val fixed = command.args ?: run {
    if (params != null) return CommandRun.Refused(INVALID_PARAMS, "takes a list of arguments, not parameters")
    return CommandRun.Run(command.program, args.orEmpty())
  }
  if (args != null) return CommandRun.Refused(INVALID_PARAMS, "takes parameters by name, not a list of arguments")
  val given = params.orEmpty()
  val wanted = command.params
  (wanted - given.keys).firstOrNull()?.let { return CommandRun.Refused(INVALID_PARAMS, "needs the parameter \"$it\"") }
  (given.keys - wanted).firstOrNull()?.let { return CommandRun.Refused(INVALID_PARAMS, "has no parameter \"${it.take(MAX_COMMAND_NAME)}\"") }
  for (param in wanted) {
    val value = given[param] ?: return CommandRun.Refused(INVALID_PARAMS, "takes text or a number for \"$param\"")
    paramProblem(value, ttys)?.let { return CommandRun.Refused(INVALID_PARAMS, "refused the value of \"$param\": $it") }
  }
  return CommandRun.Run(command.program, fixed.map { arg -> PARAM.matchEntire(arg)?.let { given.getValue(it.groupValues[1]) } ?: arg })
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

// Normalized as text rather than resolved on disk: the check runs on the lens's call, and a link that leads to a device is not one a lens can make.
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

/**
 * What the "exec" event repeats of a call to [name], so that a lens tells its calls apart by what it ran: the command's name, and the values passed for the parameters the command takes, or null for a command the manifest does not name or a call without an object.
 * Keys the command does not take are left out, since a lens may pass any number of them.
 */
fun execCall(permissions: LensPermissions, name: String, params: JsonElement?): Map<String, JsonElement> {
  val wanted = permissions.commands[name]?.params
  val values = (params as? JsonObject)?.takeIf { wanted != null }?.let { given ->
    // A call refused as busy keeps what it repeats until its event is sent, and a lens may make a thousand such calls in one go.
    var left = MAX_ECHOED_CHARS
    JsonObject(
      given.filterKeys { it in wanted.orEmpty() }.mapValues { (_, value) ->
        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.take(MAX_PARAM_CHARS)?.takeIf { it.length <= left }
        if (text == null) JsonNull else JsonPrimitive(text).also { left -= text.length }
      },
    )
  }
  return mapOf("command" to JsonPrimitive(name.take(MAX_COMMAND_NAME)), "params" to (values ?: JsonNull))
}
