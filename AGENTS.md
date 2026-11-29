# Nikol

A macOS terminal app for running shells and coding agents side by side, written in Kotlin on top of libghostty-vt. The name comes from the Nicol prism, which splits one beam of light into two, spelled with the k of Kotlin.

## Stack

| Concern | Choice |
|---|---|
| Platform | macOS on Apple Silicon only |
| Language and UI | Kotlin Multiplatform with Compose Desktop; the app runs on the JVM target, and a `macosArm64` target only compiles and tests `commonMain` |
| Terminal emulation | libghostty-vt 1.0.x, called through the JDK Foreign Function & Memory API (FFM) |
| JDK | JetBrains Runtime (JBR) 25 |
| Config | JSON through kotlinx.serialization, in `$XDG_CONFIG_HOME/nikol/settings.json` (`~/.config/nikol/` without it), saved through links so that a dotfiles link survives; open workspaces stay in `~/Library/Application Support/nikol/workspaces.json` |
| Mod language | JavaScript, run in QuickJS through quickjs-kt (JNI); mods draw with nikol's own components, see `docs/mods/` |

State and logic live in `commonMain`; code that needs the JVM, such as FFM and AWT, lives in `jvmMain`. The split keeps the state reusable if the app moves to Kotlin/Native. With the JVM target alone, a JVM API used in `commonMain` would still build, so the `macosArm64` target compiles `commonMain` and fails on it. Logic that does not need the JVM goes to `commonMain` from the start, so that later designs are not pulled toward the JVM by where existing code happens to sit.

libghostty-vt provides parsing, screen state, scrollback, selection, search, key and mouse encoding, and render data. Drawing, fonts, IME, the PTY, and windows are ours to build.

## Commands

Run `scripts/build-native.sh` once after cloning. It downloads the pinned libghostty-vt release, checks its SHA-256, and builds the files in `native/` that the app and the tests load. It needs the Xcode command line tools.

- `./gradlew run` starts the app.
- `./gradlew jvmTest` runs all JVM tests, including the `protocol` module; it builds the `nikol` command first, since one test runs it inside a terminal.
- `./gradlew macosArm64Test` compiles `commonMain` for Kotlin/Native and runs `commonTest` there, which catches JVM APIs in common code. It also runs the tests of the `nikol` command in `cli/`.
- `make install` builds the app, puts it in `/Applications` and links the `nikol` command inside it (`Contents/app/resources/nikol`) into `~/.local/bin`, as kDiffViewer does with `kdv`.
- `scripts/build-icon.sh` renders `packaging/nikol.svg` into `packaging/nikol.icns`, the app icon, at every size, and into `src/jvmMain/resources/icon/nikol.png`, the image the About window shows. Run it after changing the SVG and commit the results with it. `packaging/nikol-shell.svg` is the same icon with a shell chevron between the panes; it is kept but not used.

## Boundaries

- **Terminal state is separate from terminal views.** A terminal keeps reading output while no view shows it.
- **The owner of the terminal process is replaceable.** It sits behind an interface limited to output, input, resize, exit, the program in the foreground (its name is a tab's label, its process group finds an agent's session), the shell's working directory as the system sees it, and the shell's process id (a `nikol agent` call is matched to its tab by walking up its parent processes to a tab's shell), so it can move from inside the app to a separate process that outlives the window.
- **Calls that differ by OS sit behind an interface chosen at run time.** `process.Libc` holds only what every POSIX system has; the rest, such as reading another process's name or working directory, belongs to a `process.ProcessPlatform`, picked by `os.name` as sounds are. The Unix socket of `nikol agent` follows the same split: `control.SocketLibc` and `control.SocketPlatform` (the address layout, the peer's process id, SIGPIPE, and where the socket lives), and in the command, `cli/src/macosArm64Main/.../MacSocket.kt`.
- **App state is independent of UI.** Every change goes through a named command such as `workspace.create`. Sidebars and other chrome only subscribe to state and run commands. Mods will use the same two paths.
- **The UI layer keeps only what needs the UI toolkit.** Composables in `ui` turn toolkit events into plain calls, lay out, draw, and own toolkit concerns such as focus, frames, and timers. Decisions and the state behind them live in plain classes outside `ui` with their own unit tests. For example, whether a click is reported to the program or starts a selection is decided by `input.PointerRouter`, and the view only forwards press, move, release, and scroll to it. When logic seems to need a composable, move the decision out and leave the view the toolkit call.

### Rules behind app state

`state.AppStore` turns commands into state changes. The workspace and agent rules it applies are plain functions over immutable values in `commonMain`, each with its own tests, and the store calls them and stores the result. For example, `agent.AgentRecords` keeps a terminal's program status records (OSC 7501) by the rules in libghostty-vt's `terminal.h`, and `state/Workspaces.kt` decides which workspace becomes active after a step or a removal. Values that only combine state for display, such as `AppState.agentGroups` and `AppState.workspaceName`, are computed from `AppState` so that the sidebar and later mods read the same answer. When the store needs a new rule, add it this way rather than as a private method of the store. Paste, quit and exit handling still live in the store and can move out the same way when they grow.

Agent status comes only from OSC 7501 reports, never from screen text, and only while a program other than the shell is in the foreground, since any output can carry a report; a clear is taken from anyone. When the shell reports a new prompt (OSC 133 `A`), only unread `done` and `error` records stay, and they go once seen. A shell without that integration, such as zsh without a config for it, leaves a killed agent's last record until the next report.

### State holders

A composable that needs more than toolkit state gets a plain state holder: a class without Compose types, kept with `remember`, which the composable reads and forwards events to. Create one when the composable keeps state across events and decides with it, and at least one of these is also true:

- It wires several non-UI parts together, so that without a holder the composable would have to know their types. For example, `view.TerminalViewState` builds a `KeyRouter`, a `PointerRouter`, the IME composition, and the probe hooks around a `TerminalSession`, so that `TerminalView` does not have to.
- It applies a rule worth a unit test. For example, the first frame after a view attaches must read every row, because reading consumes libghostty-vt's change flags.
- Its lifetime differs from the composable's, for example when a view is detached and attached again as workspaces switch.

A holder only assembles and decides for its view. Terminal rules stay in the session and input rules in the routers; the holder calls them. Drawing caches that hold Skia objects, such as `ScreenRows`, stay with the view, so that the holder can be tested without a renderer. State that only changes how something looks, such as whether the view has focus, stays in the composable.

## Agent runs

A coding agent in a tab can hand work to another agent, which runs in a new tab next to it, through the `nikol agent` command (`nikol agent-guide` explains it to agents). The command is the Kotlin/Native program in `cli/` and talks to the app over a Unix socket at `~/Library/Application Support/nikol/nikol.sock`, in the shapes of the `protocol` module, which both sides share. The app's side is `control.UnixSocketServer`, through FFM since the JDK's Unix-domain channels give no peer process id on macOS, and `control.AgentRunService`. The rules are plain functions in `run/`: how an agent is started (`startScript`), how a caller finds its tab (`callerTerminal`), which agent a run gets when the caller names none (`callerAgent`, the agent in the caller's tab), and when a wait ends (`runOutcome`).

- A worker's report comes only from the file the worker is asked to write (`result.md` in its run folder), never from its screen or its transcript, so that any agent works and a change to an agent's transcript format cannot break it.
- A run moves on terminal events in `AppStore` (`AgentRun.foreground`, `AgentRun.reported`), not from reading `AgentRecords` later, whose records `seen()` and prompt starts rewrite. A run follows the first record its agent reports, which for Claude Code and Codex is the program itself (an empty id), so that a subagent's `done` does not end it.
- A worker cannot call `nikol agent` (`ErrorCodes.WORKER`), and a run answers only callers in the workspace that started it, so that a worker with fewer rights, such as Codex in its sandbox, cannot start or steer a Claude Code worker that skips permissions. The agent that starts runs is not limited: one approval of `nikol agent start` lets it start a worker that skips permissions, which the user accepted.
- Everything a worker can write is untrusted: `result.md` is read only as a regular file, without following links, and cut at 4 MiB, and old run folders are deleted without going through links. The socket server checks the caller's process before it reads anything, reads at most 2 MiB with a 10-second timeout, and a `wait` stops once its caller hangs up.
- Workers run as TUIs in tabs, never headless: the TUI asks before it uses an API key in the environment, while `claude -p` uses one without asking.

## Spacing and corners

Paddings, gaps and layout sizes are multiples of 4dp, taken from `Spacing` in `ui/Spacing.kt` (`Spacing.s` is 8dp, `Spacing.grid(5)` is 20dp). Corners use `Corners` in the same file: 6dp for controls and rows (buttons, sidebar rows), 8dp for tabs and for surfaces that float over the window (popups, notices, tooltips). Values that are not spacing keep their own sizes: line widths, the shapes drawn on a canvas (the popup button's chevrons, a tab's close cross), the sizes of dots a mod chooses and the line through their centres, and controls drawn to macOS's own size, such as the 26x15dp switch.

## Performance

- After changing how output is read or how the screen is drawn, measure with `scripts/bench/` and `NIKOL_PROBE`, and stay within the limits in the design: `cat` of the generated files in 0.48 s (ASCII), 0.25 s (Japanese) and 0.37 s (256 colors) at 122x40, and key to drawn at p50 3 ms and p95 5 ms.
- Do not animate continuously. Each frame rebuilds the drawing of the whole window, so an animation that runs every vsync costs CPU for as long as it shows and competes with the terminal for frames. When something must move, step it on a timer (the working mark turns every 125 ms), change only layer properties such as `graphicsLayer { rotationZ }` so the content is not redrawn or recomposed, and stop the timer when nothing needs it.
- Treat a change of `AppState` as frequent: coding agents turn a spinner in their terminal title, so the state changes several times a second for each agent's tab. Work on a change should follow what changed, not the whole state. Recompute a value only when the inputs it depends on change, and keep system calls and file reads out of that path.
- Keep work over a collection at most linear in its size. Build a lookup once rather than scanning the whole collection for each element.

## Third-party licenses

The About window (the app menu's About Nikol) lists every library in the app with its license text, as their licenses require.

- Jars come from cashapp/licensee: `licenseeJvm` writes `build/reports/licensee/jvm/artifacts.json`, which the build copies into the app. The `licensee` block in `build.gradle.kts` allows only the licenses whose text is in `src/jvmMain/resources/acknowledgements/texts/`, named by SPDX id. A dependency under another license fails the build; read its terms, then add the text there and the id to `allow`.
- Native code is listed by hand in `src/jvmMain/resources/acknowledgements/native.json`, with each project's own license file under `native/`, since MIT and BSD need its copyright line: libghostty-vt and what it links in (Ghostty lists it in `deps/libghostty-vt-third-party.json`), and Skia inside Skiko's dylib. The jar of quickjs-kt carries its own native library, QuickJS and c-vector (header only), which licensee cannot see, so they are listed there too, with the QuickJS version from `quickjs/native/quickjs/VERSION` in quickjs-kt's repository. Update it when `scripts/build-native.sh` pins another libghostty-vt, quickjs-kt is upgraded, or a native library is added. The built-in Light and Dark themes' colors are listed there too, with their MIT licenses: Primer Primitives for the interface colors (taken through kDiffViewer), and the GitHub VS Code Theme as converted by iTerm2-Color-Schemes for the terminal colors. The Figtree font that the interface uses by default (`src/jvmMain/resources/fonts/`) is listed there too, with its SIL Open Font License, which asks for the copyright line and license text to travel with the font.
- `AcknowledgementResourcesTest` fails when an entry points at a text that is missing.

## Untrusted input

- Treat text that programs send as untrusted: terminal titles (OSC 0 and 2), the working directory (OSC 7), and the `title` and `message` of program status reports (OSC 7501). Before showing it outside the terminal, such as in the sidebar, remove invisible formatting characters like direction overrides and zero-width characters, and never interpret it as markup.
- Leave libghostty-vt's Kitty image media other than direct data off (file, temporary file and shared memory, all off by default): with them, output from any program, one over ssh included, could make nikol read local files and learn from the reply whether they exist.
- Check pasted text with `ghostty_paste_is_safe` and ask before sending text that could run a command at once, as `terminal.paste` does today.
