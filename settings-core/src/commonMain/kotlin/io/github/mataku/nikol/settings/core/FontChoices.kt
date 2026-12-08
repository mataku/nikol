package io.github.mataku.nikol.settings.core

fun fontChoices(families: List<String>, query: String): List<String> {
  val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
  return families.filter { family -> words.all { family.contains(it, ignoreCase = true) } }
}
