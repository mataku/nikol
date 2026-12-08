package io.github.mataku.nikol.app.terminal

import io.github.mataku.nikol.lens.core.visibleText

// Not used as is: Claude Code puts a spinner glyph before the topic, so a name taken from the title would change with every frame.
// Only symbols followed by a space go, so that a title such as "~/src" keeps its tilde, which is a math symbol too.
fun titleTopic(title: String): String {
  val text = visibleText(title).trimStart()
  val symbols = text.takeWhile { it.category == CharCategory.OTHER_SYMBOL || it.category == CharCategory.MATH_SYMBOL }
  val rest = text.drop(symbols.length)
  return (if (symbols.isNotEmpty() && (rest.isEmpty() || rest.first().isWhitespace())) rest.trimStart() else text).trimEnd()
}
