package io.github.mataku.nikol.delegation

import io.github.mataku.nikol.state.TerminalId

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
