package io.github.mataku.nikol.app.delegation

import io.github.mataku.nikol.app.state.TerminalId

private const val MAX_DEPTH = 64

// Matched by ancestry, not by session, process group or terminal: Claude Code runs its Bash tool's commands without a controlling terminal in a group of their own.
fun callerTerminal(pid: Int, parentOf: (Int) -> Int?, shells: Map<Int, TerminalId>): TerminalId? {
  var current = pid
  repeat(MAX_DEPTH) {
    shells[current]?.let { return it }
    current = parentOf(current)?.takeIf { it > 1 && it != current } ?: return null
  }
  return null
}

/** A tab's shell as Nikol first saw it: its start time tells it from a later process given the same id once the shell has exited. */
data class SeenShell(val pid: Int, val startMillis: Long)

/** [known] while it is still the shell of process id [pid], else the shell seen now, or null when its start time cannot be read. */
fun seenShell(known: SeenShell?, pid: Int, startMillis: (Int) -> Long?): SeenShell? =
  known?.takeIf { it.pid == pid } ?: startMillis(pid)?.let { SeenShell(pid, it) }

/** [shell]'s process id while the process with that id is the one first seen, so that a caller is never matched to a tab through an id the system has given to another process. */
fun liveShellId(shell: SeenShell?, startMillis: (Int) -> Long?): Int? = shell?.takeIf { startMillis(it.pid) == it.startMillis }?.pid
