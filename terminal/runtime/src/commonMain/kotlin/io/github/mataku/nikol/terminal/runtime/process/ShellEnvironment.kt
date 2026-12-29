package io.github.mataku.nikol.terminal.runtime.process

// These describe the terminal nikol was started from and would contradict the values set below.
private val staleNames = setOf("TERMINFO", "TERM_PROGRAM_VERSION")

fun shellEnvironment(inherited: Map<String, String>, shell: String): Map<String, String> =
  inherited - staleNames +
    mapOf("SHELL" to shell, "TERM" to "xterm-256color", "COLORTERM" to "truecolor", "TERM_PROGRAM" to "nikol")
