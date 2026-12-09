package io.github.mataku.nikol.app.input

private const val SHELL_SPECIAL = " \\\"'$`*?!()[]{}<>|;&#~^"

/**
 * What dropping the files at [paths] types into a terminal: each path with a backslash before the characters a shell reads,
 * and a space after each, so that a second drop does not run into the first. Empty without a path.
 */
// Quotes were not used: fish has no $'...', and inside '...' a quote in the name cannot be written in a way zsh and fish share.
// A control character has no escape here: a backslash before a newline makes a shell drop both. The caller types only paths that pass isTypablePath.
fun droppedPathsText(paths: List<String>): String = buildString {
  for (path in paths) {
    if (path.isEmpty()) continue
    for (char in path) {
      if (char in SHELL_SPECIAL) append('\\')
      append(char)
    }
    append(' ')
  }
}

/** Whether a dropped file's [path] can be typed: an absolute path without a control character or half of a surrogate pair. */
// Asking first, as for a paste, was rejected for a control character: libghostty-vt types some of them, Escape among them, as a space,
// so the alert could not show what would be typed, and one line of many paths is cut before the alert reaches the character.
// A relative path is refused since one starting with "-" would be read as an option and "=" at its start is expanded by zsh.
// Half of a surrogate pair becomes "?" when encoded, which a shell reads as a pattern.
fun isTypablePath(path: String): Boolean = path.startsWith('/') && path.none { it.isISOControl() } && !hasLoneSurrogate(path)

private fun hasLoneSurrogate(text: String): Boolean {
  var index = 0
  while (index < text.length) {
    val char = text[index]
    when {
      char.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate() -> index += 2
      char.isSurrogate() -> return true
      else -> index++
    }
  }
  return false
}
