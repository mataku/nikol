package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.delegation.CLI_PROGRAM
import io.github.mataku.nikol.app.delegation.shellQuoted
import io.github.mataku.nikol.app.delegation.typesQuoted

/** How the user links the nikol command that comes with this app into their PATH; it differs by OS, as the app's layout does. */
fun interface CliLink {
  /** The command to type, or null when this nikol was not started from a packaged app and has no command beside it. */
  fun command(): String?

  companion object {
    val current: CliLink by lazy {
      if (System.getProperty("os.name").orEmpty().startsWith("Mac")) {
        CliLink { macLinkCommand(System.getProperty("compose.application.resources.dir")) }
      } else {
        CliLink { null }
      }
    }
  }
}

// From the running app's own resources folder rather than /Applications, so that an app opened from elsewhere, such as a build folder,
// shows the command that links to itself. None for an app macOS runs from a random copy (App Translocation, for an app opened from
// Downloads), whose link would break, nor for a path with a backslash or a control character, which fish reads inside single quotes.
fun macLinkCommand(resourcesDir: String?): String? {
  val folder = resourcesDir?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return null
  if ("/AppTranslocation/" in folder || !typesQuoted(folder)) return null
  return "ln -sfn ${shellQuoted("$folder/$CLI_PROGRAM")} ~/.local/bin/$CLI_PROGRAM"
}
