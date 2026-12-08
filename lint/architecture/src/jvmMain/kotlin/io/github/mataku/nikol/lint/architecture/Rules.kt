package io.github.mataku.nikol.lint.architecture

// What the rules hold the code to, in one place: ArchitectureTest reads these, and a failure repeats the reason.

const val BASE_PACKAGE = "io.github.mataku.nikol"

/** The package a module's files are in: the base package followed by the module's path, with `/` and `-` read as `.`, so that `lens/core` holds `...lens.core` and `settings-core` `...settings.core`. */
fun modulePackage(module: String): String = "$BASE_PACKAGE.${module.replace('/', '.').replace('-', '.')}"

// A composable given all of AppState runs again on every change of it, several times a second while agents work (AGENTS.md).
// Also collections that change in place: config/compose-stability.conf declares collections stable, so Compose would treat a changed one as the same value and skip.
private const val READ_ONLY = "pass a read-only copy; Compose takes a collection as unchanged while it is the same instance."

val COMPOSABLE_PARAMETER_TYPES = mapOf(
  "io.github.mataku.nikol.app.state.AppState" to "pass the values it shows instead, built from AppState outside the composable.",
  "kotlin.collections.MutableList" to READ_ONLY,
  "kotlin.collections.MutableSet" to READ_ONLY,
  "kotlin.collections.MutableMap" to READ_ONLY,
  "kotlin.collections.MutableCollection" to READ_ONLY,
  // Kotlin's own names for the java.util collections, which is what a file that imports neither writes; Konsist does not follow these aliases.
  "kotlin.collections.ArrayList" to READ_ONLY,
  "kotlin.collections.HashMap" to READ_ONLY,
  "kotlin.collections.HashSet" to READ_ONLY,
  "kotlin.collections.LinkedHashMap" to READ_ONLY,
  "kotlin.collections.LinkedHashSet" to READ_ONLY,
  "java.util.ArrayList" to READ_ONLY,
  "java.util.HashMap" to READ_ONLY,
  "java.util.HashSet" to READ_ONLY,
  "java.util.LinkedHashMap" to READ_ONLY,
  "java.util.LinkedHashSet" to READ_ONLY,
)
