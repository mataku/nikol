package io.github.mataku.nikol.settings.core.terminal

const val THEME_LIGHT = "Light"
const val THEME_DARK = "Dark"
const val THEME_SYSTEM = "System"
const val THEME_NEON = "Neon"

val BUILTIN_THEMES = listOf(THEME_LIGHT, THEME_DARK, THEME_SYSTEM, THEME_NEON)

/** The largest theme file nikol reads. */
const val MAX_THEME_BYTES = 256 * 1024L

// A name from settings.json is never taken as a path, so that "../settings.json" or an absolute path cannot be read as a theme.
fun isThemeFileName(name: String): Boolean = name.isNotBlank() && !name.startsWith(".") && '/' !in name && '\u0000' !in name

sealed interface ThemeProblem {
  val name: String

  data class Unreadable(override val name: String) : ThemeProblem

  data class BadLines(override val name: String, val lines: List<Int>) : ThemeProblem
}

data class ResolvedTheme(val theme: Theme, val problem: ThemeProblem? = null)

fun resolveTheme(choice: String?, systemDark: Boolean, readFile: (String) -> String?): ResolvedTheme = when (choice) {
  null -> ResolvedTheme(Theme.DEFAULT)
  THEME_LIGHT -> ResolvedTheme(Theme.LIGHT)
  THEME_DARK -> ResolvedTheme(Theme.DARK)
  THEME_SYSTEM -> ResolvedTheme(if (systemDark) Theme.DARK else Theme.LIGHT)
  THEME_NEON -> ResolvedTheme(Theme.NEON)
  else -> {
    val text = readFile(choice)
    if (text == null) {
      ResolvedTheme(Theme.DEFAULT, ThemeProblem.Unreadable(choice))
    } else {
      val parsed = parseGhosttyTheme(text)
      ResolvedTheme(parsed.theme, parsed.badLines.takeIf { it.isNotEmpty() }?.let { ThemeProblem.BadLines(choice, it) })
    }
  }
}
