package io.github.mataku.nikol.app.text

fun directoryName(path: String): String {
  val trimmed = path.trimEnd('/')
  if (trimmed.isEmpty()) return if (path.startsWith("/")) "/" else ""
  return trimmed.substringAfterLast('/')
}
