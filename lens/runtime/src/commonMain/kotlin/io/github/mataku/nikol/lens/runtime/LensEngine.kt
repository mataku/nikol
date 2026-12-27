package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits

sealed interface LensResult {
  data class Reply(val json: String) : LensResult

  /**
   * A [stopped] engine is not to be called again: its state after a kill or a trap cannot be trusted.
   * [serverEnded] marks a lens that failed only because the lens server it ran in ended, which the lens itself may not have caused.
   */
  data class Failed(val message: String, val stopped: Boolean, val serverEnded: Boolean = false) : LensResult
}

interface LensHost {
  fun readTextFile(path: String): String?

  /** A JSON array of `{ name, modified, folder }`, or null when the folder cannot be read. */
  fun listFolder(path: String): String?

  fun watchFolder(path: String)

  fun unwatchFolder(path: String) {}

  fun timerAfter(millis: Long, id: String)

  fun run(name: String, argsJson: String)

  fun exec(argsJson: String) {}

  fun stopExec(id: String) {}

  fun writeExec(id: String, text: String) {}

  /** The user's home folder as an absolute path, which lenses get as `nikol.home`. */
  fun home(): String? = null

  /** Where this copy of the lens runs, which lenses get as `nikol.place`: `"popup"` or `"side"` for a side lens that also opens as a popup. */
  fun place(): String? = null

  fun readData(path: String): String? = null

  fun writeData(path: String, text: String): Boolean = false

  /** One line the lens printed with `console.log` and its kin. */
  fun log(line: String) {}
}

interface LensEngine : AutoCloseable {
  /** Whether the engine was stopped, by a failure that stops it or by [close]: a stopped engine answers nothing again. */
  val isStopped: Boolean

  /** [module] gives the source of a file the lens imports, by its path inside the lens's folder, or null when there is none. */
  fun load(source: String, module: (String) -> String? = { null }): LensResult

  /** [millis] overrides the call limit, for the first call after a load, which runs while the engine is still cold. */
  fun dispatch(message: String, millis: Long? = null): LensResult
}

/**
 * Makes the engine a lens runs in. [bundled] marks a lens Nikol ships; [onServerEnded] runs if the process the engine runs in ends while the engine is open.
 * [ownServer] is null for a lens without permissions, which runs with every other such lens, and otherwise names the lens server it runs in alone.
 */
/** Starts the name of a lens server made for one run of an action, which is forgotten once its engine is released: no later run has the same name. */
const val ONE_RUN_SERVER = "run\u0000"

fun interface LensEngines {
  fun create(host: LensHost, limits: LensLimits, bundled: Boolean, ownServer: String?, onServerEnded: () -> Unit): LensEngine
}
