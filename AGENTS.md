# Nikol

A macOS terminal app for running shells and coding agents side by side, written in Kotlin on top of libghostty-vt. The name comes from the Nicol prism, which splits one beam of light into two, spelled with the k of Kotlin.

## Stack

| Concern | Choice |
|---|---|
| Platform | macOS 26 or later on Apple Silicon only |
| Language and UI | Kotlin Multiplatform with Compose Desktop; the app runs on the JVM target, and a `macosArm64` target only compiles and tests `commonMain`; a `wasmJs` target draws mods in the browser for `catalog` |
| Terminal emulation | libghostty-vt 1.0.x, called through the JDK Foreign Function & Memory API (FFM) |
| JDK | JetBrains Runtime (JBR) 25 |
| Config | JSON through kotlinx.serialization, in `$XDG_CONFIG_HOME/nikol/settings.json` (`~/.config/nikol/` without it), saved through links so that a dotfiles link survives; open workspaces stay in `~/Library/Application Support/nikol/workspaces.json` |
| Mod language | JavaScript, run in QuickJS through quickjs-kt (JNI); mods draw with nikol's own components, see `docs/mods/` |

State and logic live in `commonMain`; code that needs the JVM, such as FFM and AWT, lives in `jvmMain`. The split keeps the state reusable if the app moves to Kotlin/Native. With the JVM target alone, a JVM API used in `commonMain` would still build, so the `macosArm64` target compiles `commonMain` and fails on it. Logic that does not need the JVM goes to `commonMain` from the start, so that later designs are not pulled toward the JVM by where existing code happens to sit. Rules that the `nikol` command shares with the app sit in modules both depend on: the socket's shapes in `protocol`, and in `mod-core` the mod manifest, the bootstrap script and import rules a mod is loaded with, and `nikol mod lint`'s checks; and in `settings-core` the settings, themes, sounds and shortcut rules with `nikol settings lint`'s checks. The command uses both without the app's `AppState`, so the names of the commands a shortcut runs are in `settings-core` (`KEY_COMMANDS`) while the commands themselves stay in the app's `input/KeyMap.kt`.

The app's calls into the OS sit in `os-bridge`, the mod feature, its machinery and the views that draw mods, in `mod`, which cannot reach the app, and the components the UI shares in `ui-core`. Before adding a module or moving code between modules, read `docs/development/modules.md`.

libghostty-vt provides parsing, screen state, scrollback, selection, search, key and mouse encoding, and render data. Drawing, fonts, IME, the PTY, and windows are ours to build.

## Commands

Run `scripts/build-native.sh` once after cloning. It downloads the pinned libghostty-vt release, checks its SHA-256, and builds the files in `native/` that the app and the tests load. It needs the Xcode command line tools. A git worktree without its own `native/` uses the main checkout's when those were built from the libghostty-vt version and the `native/ctty.c` the worktree has (`native/stamp`), so a worktree needs no run of its own; the tests, `./gradlew run` and the packaged app all use them.

- `./gradlew run` starts the app.
- `./gradlew jvmTest` runs all JVM tests, including the `protocol`, `mod-core`, `settings-core`, `os-bridge`, `ui-core` and `mod` modules; it builds the `nikol` command first, since one test runs it inside a terminal.
- `./gradlew lintMain` runs detekt on the main code of every module, including nikol's own rules in `lint/`, with type resolution in modules that have a JVM target (`cli` has none, so it gets detekt's per source set tasks); `./gradlew check` runs it too.
- Modules apply the convention plugins in `build-logic/`: `nikol.multiplatform` (Kotlin Multiplatform with the JBR toolchain, `kotlin-test` and compiler warnings treated as errors, plus `nikol.lint`) and `nikol.lint` (detekt with `config/detekt.yml`, a baseline at the module's `config/detekt-baseline.xml`, and the rules in `lint/`). A new module applies `nikol.multiplatform` and declares only its targets and dependencies.
- `./gradlew macosArm64Test` compiles `commonMain` for Kotlin/Native and runs `commonTest` there, which catches JVM APIs in common code. It also runs the tests of the `nikol` command in `cli/`.
- `./gradlew :catalog:wasmJsBrowserDistribution` builds `catalog`, the mod component catalogue, a web page that runs each component's example mod in the browser with the app's own mod views, into `catalog/build/dist/wasmJs/productionExecutable/`; serve that folder over HTTP to open it. `.github/workflows/pages.yml` publishes it to GitHub Pages, started by hand only. When a component is added or changed, add or update its example in `catalog/src/wasmJsMain/resources/examples/`. The mod views and the components they use sit in `composeMain` of `ui-core` and `mod`, shared by the JVM and the browser, so a JVM API there fails `./gradlew compileKotlinWasmJs`; see `docs/development/modules.md`.
- `make doc-shots` captures the pictures in `docs/images/`: `scripts/doc-shots.sh` opens each scene of `app/src/jvmTest/.../docshots/` (fixed state, scripted terminals, the example mods) in a real window through `:app:runDocShots`, captures that window with `screencapture`, and compresses it with `pngquant`. Run it after a UI change that the pictures show; it needs pngquant and the Screen Recording permission for the app that runs it.
- `make install` builds the app, puts it in `/Applications` and links the `nikol` command inside it (`Contents/app/resources/nikol`) into `~/.local/bin`, as kDiffViewer does with `kdv`.
- `scripts/sync-mod-skill.sh` copies `docs/mods/README.md` and `examples/mods/` into the `nikol-mod` agent skill (`plugins/nikol/skills/nikol-mod/`), which ships them so that an agent can write a mod outside this repository. Run it after changing either; `ModSkillTest` fails while the copies differ. The skill's own `SKILL.md` is written by hand, so update it when a slot, an example or a rule it names changes; `ModSkillTest` checks only that its list of examples matches `examples/mods/`.
- `scripts/build-icon.sh` renders `packaging/nikol.svg` into `packaging/nikol.icns`, the app icon, at every size, and into `app/src/jvmMain/resources/icon/nikol.png`, the image the About window shows. Run it after changing the SVG and commit the results with it. `packaging/nikol-shell.svg` is the same icon with a shell chevron between the panes; it is kept but not used.

## Boundaries

- **Terminal state is separate from terminal views.** A terminal keeps reading output while no view shows it.
- **Programs run in the terminal server, which outlives the app.** `nikol-terminal-server` (`terminal-server/`) owns every tab's PTY and keeps its own copy of the screen, so that Keep programs running after Quit leaves the programs running and the next launch connects each tab to its program again from a snapshot. Before changing `terminal-server/`, `terminal-protocol/`, `process/TerminalServer*`, `process/RemoteProcess` or how tabs are saved and restored, read `docs/development/terminal-server.md`.
- **The owner of the terminal process is replaceable.** It sits behind an interface limited to output, input, resize, exit, the program in the foreground (its name is a tab's label, its process group finds an agent's session), the shell's working directory as the system sees it, and the shell's process id (a `nikol agent` call is matched to its tab by walking up its parent processes to a tab's shell), so it can move from inside the app to a separate process that outlives the window.
- **Calls that differ by OS sit behind an interface chosen at run time.** `process.Libc` holds only what every POSIX system has; the rest, such as reading another process's name or working directory, belongs to a `process.ProcessPlatform`, picked by `os.name` as sounds are. The Unix socket of `nikol agent` follows the same split: `control.SocketLibc` and `control.SocketPlatform` (the address layout, the peer's process id, SIGPIPE, and where the socket lives), and in the command, `cli/src/macosArm64Main/.../MacSocket.kt`. `PlatformApi` and `PlatformPath` (`lint/`) fail `./gradlew check` on running a command, `java.awt.Desktop`, loading a system library, reading `os.name`, or writing a macOS folder such as `Library/Application Support` outside the platform places their `excludes` in `config/detekt.yml` list; nikol's own folders come from `files/FolderPlatform.kt` in `os-bridge`. A use that must stay elsewhere, such as loading the libghostty-vt that nikol ships, takes `@Suppress` with the reason beside it.
- **App state is independent of UI.** Every change goes through a named command such as `workspace.create`. Sidebars and other chrome only subscribe to state and run commands. Mods will use the same two paths.
- **The UI layer keeps only what needs the UI toolkit.** Composables in `ui` turn toolkit events into plain calls, lay out, draw, and own toolkit concerns such as focus, frames, and timers. Decisions and the state behind them live in plain classes outside `ui` with their own unit tests. For example, whether a click is reported to the program or starts a selection is decided by `input.PointerRouter`, and the view only forwards press, move, release, and scroll to it. When logic seems to need a composable, move the decision out and leave the view the toolkit call.
- **The sidebar is a mod.** nikol's own sidebar is the bundled `sidebar` mod: `examples/mods/sidebar`, copied into `mod/src/jvmMain/resources/mods/sidebar` (`BundledModsTest` fails while the two differ). A change to the sidebar goes into that mod, and into the mod components when it needs a part they lack, not into a Kotlin view, so that a user's own sidebar mod can do anything nikol's does. A user's sidebar mod that fails gives way to the bundled one, which says why. Tests draw it with `BundledSidebar` (`app/src/jvmTest/.../ui/`).
- **Use nikol's own components.** Outside `ui/mac`, use the components in `ui-core`'s `ui/mac`, such as `Alert`, `MacPopup`, `macClickable` and `openLink`, rather than the toolkit's. `ForbiddenApi` (`lint/`, set in `config/detekt.yml`) fails `./gradlew check` on the toolkit's; when nikol lacks a component, add it to `ui-core`'s `ui/mac`.
- **A composable takes the values it shows, not `AppState`.** Build what a component shows from `AppState` outside it, as plain data classes in `commonMain`, and pass those, so that Compose skips the component when its part of the state is unchanged. `AppState` changes several times a second while agents work, and a composable given all of it is redrawn on every change. For example, `TabBar` takes a `chrome.TabBarModel`, built in `Main.kt` once per state change. Compose compares such a value by `equals` only when it is stable; `config/compose-stability.conf` declares the read-only collections and the interfaces they hold stable, which holds because state is copied and never mutated in place. Never pass a collection that is changed in place to a composable, since with that file Compose would treat the same instance as unchanged. `ChromeStabilityTest` checks the models stay stable; `./gradlew compileKotlinJvm -PcomposeReports --rerun` writes the compiler reports to `app/build/compose-reports/`, which leave classes from `commonMain` unmarked even when stable.

### Rules behind app state

`state.AppStore` turns commands into state changes. The workspace and agent rules it applies are plain functions over immutable values in `commonMain`, each with its own tests, and the store calls them and stores the result. For example, `agent.AgentRecords` keeps a terminal's program status records (OSC 7501) by the rules in libghostty-vt's `terminal.h`, and `state/Workspaces.kt` decides which workspace becomes active after a step or a removal. Values that only combine state for display, such as `shownTabs` and `workspaceName`, are extension functions of `AppState` in files per area (`state/AgentGroups.kt`, `state/TabNames.kt`), so that the tab bar and the state mods get read the same answer; lookups they need on every call, such as `workerTabs`, stay cached members of `AppState`. Dialogs and popups that show over the window sit together in `AppState.overlays`. When the store needs a new rule, add it this way rather than as a private method of the store. Closing follows the same split: `state/CloseRequest.kt` decides whether a tab closes at once or asks first, and `state/Workspaces.kt` gives the state after a tab, a workspace or a terminal goes. The store keeps only the order of effects that need the host, such as saving the layout before it sets `quitting` and closes the terminals, and sending a confirmed paste.

### State holders

A composable that needs more than toolkit state gets a plain state holder: a class without Compose types, kept with `remember`, which the composable reads and forwards events to. Create one when the composable keeps state across events and decides with it, and at least one of these is also true:

- It wires several non-UI parts together, so that without a holder the composable would have to know their types. For example, `view.TerminalViewState` builds a `KeyRouter`, a `PointerRouter`, the IME composition, and the probe hooks around a `TerminalSession`, so that `TerminalView` does not have to.
- It applies a rule worth a unit test. For example, the first frame after a view attaches must read every row, because reading consumes libghostty-vt's change flags.
- Its lifetime differs from the composable's, for example when a view is detached and attached again as workspaces switch.

A holder only assembles and decides for its view. Terminal rules stay in the session and input rules in the routers; the holder calls them. Drawing caches that hold Skia objects, such as `ScreenRows`, stay with the view, so that the holder can be tested without a renderer. State that only changes how something looks, such as whether the view has focus, stays in the composable.

## Agents

nikol follows the status of the coding agents in its tabs, and a coding agent in a tab can hand work to another agent, which runs in a new tab next to it, through the `nikol agent` command (`cli/`), which talks to the app over a Unix socket in the shapes of the `protocol` module. These rules hold for every change:

- Agent status comes only from OSC 7501 reports, never from screen text, since screen text differs between agents and their versions.
- A worker's report comes only from `result.md` in its run folder, never from its screen or its transcript, so that any agent works and a change to an agent's transcript format cannot break it.
- A worker can call only `nikol agent ask`, which reaches only the agent that started it, and a run answers only callers in the workspace that started it, so that a worker with fewer rights cannot start or steer one with more. A tab stays a worker for its lifetime, also after its run is gone, and goes with the agent that started it: when that agent exits or its tab closes, and at a restart when either does not come back.
- Workers run as TUIs in tabs, never headless: the TUI asks before it uses an API key in the environment, while `claude -p` uses one without asking.
- Everything a worker can write is untrusted: read it without following links, only as a regular file, and with a size limit.

Before changing `agent/`, `delegation/`, `control/`, `cli/` or the `protocol` module, or anything about roles, workers or the orchestrator, read `docs/development/agents.md`.

## Customization

nikol is meant to be shaped by the person who uses it, so prefer letting the user change a look or a behaviour over fixing it, not in every case but as far as it reasonably goes. Each kind of change has its place: a choice any user may want goes to the settings (`settings.json`, shown in the settings screen), colours go to themes, and what is drawn in the sidebar, the footer, the panels and popups goes to mods.

- **A value nikol picks for its own look becomes an option when a mod could want another.** Give the component an option with nikol's value as its default, so that the bundled mods and the user's existing ones look as they did. For example, the space between a `ui.progress` bar's segments was one pixel for every bar, and is now its `gap` option, one pixel unless given.
- **What nikol draws with mods, a user's mod can draw too.** nikol's own mods use only the components and options documented for every mod, so that copying one into the mods folder and changing it is always enough to change that part of nikol.
- **An option is bounded.** Clamp it to a range that cannot break the window, as `gap` is to 0 to 16 dp, and keep each option to what it names, so that a wrong value spoils at most the part that uses it.
- **Customization does not widen what nikol reaches.** An option never lets a mod or a setting do what "Using the user's agents and files" and "Untrusted input" rule out, and a choice that changes how the user's agents run is offered in the settings, not made a default.
- **Names a mod sees are the common words of web and mobile UI, not Compose's.** Before adding or renaming a part, an option or an event of the mod API, read `docs/development/mod-api.md`.
- **Some things stay fixed on purpose**, such as Cmd+Q and Cmd+1 to Cmd+9, which the settings cannot rebind. When a change leaves something fixed, write why where it is decided, so that the next change does not open it up by accident.

## Using the user's agents and files

nikol runs the user's own coding agents on their own login and reads files the user wrote, so what it does with them must stay visible to the user and leave them as the user set them up.

- **Never change an agent's own setup.** The one variable nikol sets is `CLAUDE_CODE_SKIP_PROMPT_HISTORY` in a Claude Code worker's start script, and only while Save workers' history is off in the settings, which say so; it reaches only that worker and the programs it runs. Otherwise, nikol does not write to `~/.claude`, `~/.codex`, a global `CLAUDE.md` or `AGENTS.md`, shell startup files, or the environment of a shell. A feature that would need such a change shows the user the steps in the settings instead, and nikol only reads the result if the user made it. Files nikol needs for its own work go to its own folders (`~/Library/Application Support/nikol/`), such as a run's prompt or the orchestrator's system prompt.
- **Start agents where the user can see it.** An agent starts from a command typed into a tab's shell, so that it shows on screen, or from a script in nikol's folder whose path is typed. A worker's line starts with a space, so that shells set to skip such lines (fish by default) leave it out of their history: run again from there, it would start an agent with a worker's permission flags outside any run. nikol does not start an agent hidden, and does not send an agent anything on its own after it starts, other than `nikol agent send` from the agent that started it.
- **Show what nikol adds.** The settings show how each menu item starts its agent, what nikol puts into an agent's prompt or system prompt, and every argument nikol adds to what the user would type, such as the workers' permission flags. Take what is shown from the same definitions the launch uses (`orchestratorLines`, `workerLines`), so that the two cannot drift apart.
- **Name every file nikol reads.** A file of the user's that changes what nikol does, such as `settings.json` or a role, is named in the settings with its folder. nikol does not create or change it on its own; only the user's own action in the settings writes it, such as + Add Role or a role's fields.
- **When in doubt, ask in the UI.** A new way of using the user's agents or files that these rules do not cover is offered to the user as a choice in the settings, not made a default.

## Spacing and corners

Paddings, gaps and layout sizes are multiples of 4dp, taken from `Spacing` in `ui-core`'s `ui/Spacing.kt` (`Spacing.s` is 8dp, `Spacing.grid(5)` is 20dp). Corners use `Corners` in the same file: 6dp for controls and rows (buttons, sidebar rows), 8dp for tabs and for surfaces that float over the window (popups, notices, tooltips). Values that are not spacing keep their own sizes: line widths, the shapes drawn on a canvas (the popup button's chevrons, a tab's close cross), the sizes of dots a mod chooses and the line through their centres, the 14dp agent icon (`AGENT_ICON_SIZE`), chosen by the user as the smallest size whose letters read well, and controls drawn to macOS's own size, such as the 26x15dp switch.

## Reviews of a change

A change that adds or changes code gets reviewed for security and for performance, memory leaks included, before it is done, by two agents working apart from each other and from the author, each given the diff, the rules here and the docs in `docs/development/` that the changed code points to, rather than the author's conclusions. Check each finding against the code and fix the real ones with a test. Review once the code of the change is written, before running all tests (`./gradlew jvmTest macosArm64Test`), so that the fixes are tested in the same run. A finding left as it is gets its reason in the commit message, in this file or in the doc it points to, so that the next review does not raise it again.

The reviews also look for paths and commands that differ by OS outside the platform code, such as a `"/bin/zsh"` written in a view: `PlatformApi` and `PlatformPath` (`lint/`, set in `config/detekt.yml`) catch the APIs that reach the OS and the macOS folders, but not every such string.

A reason for leaving a finding is about the change itself: what the finding would cost on the path the change adds, and why that cannot happen there or is acceptable. That existing code does the same is not a reason, since a new path can bring inputs the old one never sees: a folder a mod takes from an old transcript may sit on a network mount that stopped answering, while the folder of the tab on screen almost never does. When existing code has the problem too, fix the new path anyway and record the existing one as work of its own.

## Performance

- After changing how output is read or how the screen is drawn, measure with `scripts/bench/` and `NIKOL_PROBE`, and stay within the limits in the design: `cat` of the generated files in 0.48 s (ASCII), 0.25 s (Japanese) and 0.37 s (256 colors) at 122x40, and key to drawn at p50 3 ms and p95 5 ms.
- Do not animate continuously. Each frame rebuilds the drawing of the whole window, so an animation that runs every vsync costs CPU for as long as it shows and competes with the terminal for frames. When something must move, step it on a timer (the working mark turns every 125 ms), change only layer properties such as `graphicsLayer { rotationZ }` so the content is not redrawn or recomposed, and stop the timer when nothing needs it.
- Treat a change of `AppState` as frequent: coding agents turn a spinner in their terminal title, so the state changes several times a second for each agent's tab. Work on a change should follow what changed, not the whole state. Recompute a value only when the inputs it depends on change, and keep system calls and file reads out of that path.
- Keep work over a collection at most linear in its size. Build a lookup once rather than scanning the whole collection for each element.

## Third-party licenses

The About window lists every library in the app with its license text, as their licenses require, and a dependency under a license not yet allowed fails the build. Before adding or upgrading a dependency, a native library, a font or a theme, read `docs/development/licenses.md`.

## Untrusted input

- Treat text that programs send as untrusted: terminal titles (OSC 0 and 2), the working directory (OSC 7), and the `title` and `message` of program status reports (OSC 7501). Before showing it outside the terminal, such as in the sidebar, remove invisible formatting characters like direction overrides and zero-width characters, and never interpret it as markup.
- Leave libghostty-vt's Kitty image media other than direct data off (file, temporary file and shared memory, all off by default): with them, output from any program, one over ssh included, could make nikol read local files and learn from the reply whether they exist.
- Check pasted text with `ghostty_paste_is_safe` and ask before sending text that could run a command at once, as `terminal.paste` does today.
