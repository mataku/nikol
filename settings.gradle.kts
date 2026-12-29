rootProject.name = "nikol"

pluginManagement {
  includeBuild("build-logic")
  repositories {
    exclusiveContent {
      forRepository { gradlePluginPortal() }
      filter { includeGroupAndSubgroups("org.gradle.toolchains") }
    }
    mavenCentral()
  }
}

plugins {
  id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
  repositories {
    exclusiveContent {
      forRepository { google() }
      filter { includeGroupAndSubgroups("androidx") }
    }
    mavenCentral()
  }
}

// What each module holds, in a line; where code goes is decided in docs/development/modules.md.

// The window, the UI, the state and its commands, sessions and agents, and what ties the modules below together.
include(":app")
// The shapes of the `nikol agent` socket, shared by the app and the command.
include(":agent-protocol")
// The calls into the OS, behind interfaces where they differ by OS.
include(":platform")
// The settings, themes, sounds and shortcut rules, and the checks of `nikol settings lint`.
include(":settings-core")
// The components, spacing, colors and interface font the UI shares.
include(":ui-core")
// The site GitHub Pages serves, with the lens component catalog; not part of the app.
include(":site")
// The `nikol` command (Kotlin/Native).
include(":cli")
// Nikol's detekt rules, about what the code of a file does.
include(":lint:code")
// The rules about how declarations are laid out, which Konsist runs as tests.
include(":lint:architecture")
// The lens manifest, the bootstrap script and the checks of `nikol lens lint`, shared with the command.
include(":lens:core")
// The lens feature: the machinery, the bundled lenses, and the views that draw them.
include(":lens:runtime")
// What the app and the lens server speak.
include(":lens:protocol")
// `nikol-lens-server` (Kotlin/Native), which runs lenses' JavaScript outside the app.
include(":lens:server")
// A terminal without its view: libghostty-vt's engine, the process behind it, and the client of the terminal server.
include(":terminal:runtime")
// What the app and the terminal server speak.
include(":terminal:protocol")
// `nikol-terminal-server` (Kotlin/Native), which owns every tab's PTY.
include(":terminal:server")
