package io.github.mataku.nikol.mod

sealed interface ModResult {
  data class Reply(val json: String) : ModResult

  /** A [stopped] engine is not to be called again: its state after a kill or a trap cannot be trusted. */
  data class Failed(val message: String, val stopped: Boolean) : ModResult
}

interface ModHost {
  fun readTextFile(path: String): String?

  /** A JSON array of `{ name, modified, folder }`, or null when the folder cannot be read. */
  fun listFolder(path: String): String?

  fun watchFolder(path: String)

  fun timerAfter(millis: Long, id: String)

  fun run(name: String, argsJson: String)

  fun exec(argsJson: String) {}

  fun stopExec(id: String) {}

  fun writeExec(id: String, text: String) {}

  /** The user's home folder as an absolute path, which mods get as `nikol.home`. */
  fun home(): String? = null

  /** Where this copy of the mod runs, which mods get as `nikol.place`: `"popup"` or `"side"` for a side mod that also opens as a popup. */
  fun place(): String? = null

  fun readData(path: String): String? = null

  fun writeData(path: String, text: String): Boolean = false

  /** One line the mod printed with `console.log` and its kin. */
  fun log(line: String) {}
}

interface ModEngine : AutoCloseable {
  /** [module] gives the source of a file the mod imports, by its path inside the mod's folder, or null when there is none. */
  fun load(source: String, module: (String) -> String? = { null }): ModResult

  /** [millis] overrides the call limit, for the first call after a load, which runs while the engine is still cold. */
  fun dispatch(message: String, millis: Long? = null): ModResult
}
