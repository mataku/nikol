package io.github.mataku.nikol.control

import io.github.mataku.nikol.run.CLI_PROGRAM
import io.github.mataku.nikol.run.shellQuoted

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
// shows the command that links to itself.
fun macLinkCommand(resourcesDir: String?): String? =
  resourcesDir?.takeIf { it.isNotBlank() }?.let { "ln -sf ${shellQuoted("${it.trimEnd('/')}/$CLI_PROGRAM")} ~/.local/bin/$CLI_PROGRAM" }
