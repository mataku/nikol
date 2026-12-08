package io.github.mataku.nikol.terminal.protocol

// Deep enough for any real chain of parents; a longer one is refused rather than followed, since a loop would never end.
const val MAX_ANCESTORS = 64

/**
 * Whether a process that connected to the server may act as the app, from its [sandboxed] state (null when it could not be told) and its [ancestors], nearest first.
 * A program in one of the server's terminals ([programs]) could otherwise type into every other terminal, and a sandboxed one could leave its sandbox that way.
 */
fun admits(sandboxed: Boolean?, ancestors: List<Int>, programs: Set<Int>): Boolean =
  sandboxed == false && ancestors.size < MAX_ANCESTORS && ancestors.none { it in programs }
