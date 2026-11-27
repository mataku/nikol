package io.github.mataku.nikol.persist

const val CLAUDE_CONFIG_DIR = "CLAUDE_CONFIG_DIR"

/**
 * The variables of a Claude Code process that move its files. Other variables are never kept: an environment can hold secrets.
 * CLAUDE_CODE_TASK_LIST_ID is left out on purpose: sessions started with the same one share a list, so it is not one session's plan.
 */
val CLAUDE_LOCATION_VARIABLES = setOf(CLAUDE_CONFIG_DIR)

/** Where Claude Code keeps `sessions/` and `tasks/`; a relative directory would depend on where the process started, so it is not used. */
fun claudeConfigDirectory(environment: Map<String, String>, home: String): String? {
  val configured = environment[CLAUDE_CONFIG_DIR]?.ifEmpty { null } ?: return "$home/.claude"
  return configured.trimEnd('/').takeIf { it.startsWith("/") && it.length > 1 }
}

/**
 * Reads the [names] variables from what macOS's `KERN_PROCARGS2` gives for a process: the argument count as a 32-bit
 * little-endian integer, the executable path, padding, the arguments, then the environment, each ending in a zero byte.
 */
fun procArgsVariables(bytes: ByteArray, names: Set<String>): Map<String, String>? {
  if (bytes.size < Int.SIZE_BYTES) return null
  val count = (0 until Int.SIZE_BYTES).sumOf { (bytes[it].toInt() and 0xff) shl (8 * it) }
  if (count < 0) return null
  var at = Int.SIZE_BYTES

  fun skipString() {
    while (at < bytes.size && bytes[at] != 0.toByte()) at++
  }

  fun skipZeros() {
    while (at < bytes.size && bytes[at] == 0.toByte()) at++
  }

  skipString()
  skipZeros()
  repeat(count) {
    skipString()
    at++
  }
  if (at > bytes.size) return null
  val variables = HashMap<String, String>()
  while (at < bytes.size && bytes[at] != 0.toByte()) {
    val start = at
    skipString()
    val entry = bytes.decodeToString(start, at)
    at++
    val name = entry.substringBefore('=', "")
    if (name in names) variables[name] = entry.substringAfter('=')
  }
  return variables
}
