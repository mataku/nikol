package io.github.mataku.nikol.settings.core

fun fontChoices(families: List<String>, query: String): List<String> {
  val words = query.trim().split(SPACES).filter { it.isNotEmpty() }
  return families.filter { family -> words.all { family.contains(it, ignoreCase = true) } }
}

private val SPACES = Regex("\\s+")
