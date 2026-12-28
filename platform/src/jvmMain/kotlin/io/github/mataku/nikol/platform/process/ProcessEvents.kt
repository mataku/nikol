package io.github.mataku.nikol.platform.process

enum class ProcessChange { EXIT, EXEC, SIGNAL }

data class ProcessEvent(val pid: Int, val changes: Set<ProcessChange>)

interface ProcessEvents {
  /** False when the process is already gone. On Linux only [ProcessChange.EXIT] is ever reported. */
  fun watch(pid: Int, changes: Set<ProcessChange>): Boolean

  fun forget(pid: Int)

  /** Blocks until at least one watched process changes. */
  fun next(): List<ProcessEvent>
}
