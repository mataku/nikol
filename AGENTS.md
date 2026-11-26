# nikol

A macOS terminal app for running shells and coding agents side by side, written in Kotlin on top of libghostty-vt. The name comes from the Nicol prism, which splits one beam of light into two, spelled with the k of Kotlin.

## Stack

| Concern | Choice |
|---|---|
| Platform | macOS on Apple Silicon only |
| Language and UI | Kotlin Multiplatform with Compose Desktop; the app has a JVM target only |
| Terminal emulation | libghostty-vt 1.0.x, called through the JDK Foreign Function & Memory API (FFM) |
| JDK | JetBrains Runtime (JBR) 25 |
| Config | JSON or TOML, not decided |
| Mod language | Not decided |

State and logic live in `commonMain`; code that needs the JVM, such as FFM and AWT, lives in `jvmMain`. The split keeps the state reusable if the app moves to Kotlin/Native.

libghostty-vt provides parsing, screen state, scrollback, selection, search, key and mouse encoding, and render data. Drawing, fonts, IME, the PTY, and windows are ours to build.

## Commands

Run `scripts/build-native.sh` once after cloning. It downloads the pinned libghostty-vt release, checks its SHA-256, and builds the files in `native/` that the app and the tests load. It needs the Xcode command line tools.

- `./gradlew run` starts the app.
- `./gradlew jvmTest` runs all tests.

## Boundaries

- **Terminal state is separate from terminal views.** A terminal keeps reading output while no view shows it.
- **The owner of the terminal process is replaceable.** It sits behind an interface limited to output, input, resize, and exit, so it can move from inside the app to a separate process that outlives the window.
- **App state is independent of UI.** Every change goes through a named command such as `space.create`. Sidebars and other chrome only subscribe to state and run commands. Mods will use the same two paths.
- **The UI layer keeps only what needs the UI toolkit.** Composables in `ui` turn toolkit events into plain calls, lay out, draw, and own toolkit concerns such as focus, frames, and timers. Decisions and the state behind them live in plain classes outside `ui` with their own unit tests. For example, whether a click is reported to the program or starts a selection is decided by `input.PointerRouter`, and the view only forwards press, move, release, and scroll to it. When logic seems to need a composable, move the decision out and leave the view the toolkit call.
