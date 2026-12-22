# Nikol

A macOS terminal app for running shells and coding agents side by side, written in Kotlin on top of libghostty-vt. The name comes from the Nicol prism, which splits one beam of light into two, spelled with the k of Kotlin.

## Stack

| Concern | Choice |
|---|---|
| Platform | macOS 26 or later on Apple Silicon only |
| Language and UI | Kotlin Multiplatform with Compose Desktop; the app runs on the JVM target, and a `macosArm64` target only compiles and tests `commonMain`; a `wasmJs` target draws lenses in the browser for the lens component catalog in `site` |
| Terminal emulation | libghostty-vt 1.0.x, called through the JDK Foreign Function & Memory API (FFM) |
| JDK | JetBrains Runtime (JBR) 25 |
| Config | JSON through kotlinx.serialization, in `$XDG_CONFIG_HOME/nikol/settings.json` (`~/.config/nikol/` without it), saved through links so that a dotfiles link survives; open workspaces stay in `~/Library/Application Support/nikol/workspaces.json` |
| Lens language | JavaScript, run in QuickJS through quickjs-kt, in the lens server `nikol-lens-server` (Kotlin/Native) outside the app, or in the app (JNI) for Nikol's own lenses when the server cannot be used; lenses draw with Nikol's own components, see `docs/lenses/` |

State and logic live in `commonMain`; code that needs the JVM, such as FFM and AWT, lives in `jvmMain`. The split keeps the state reusable if the app moves to Kotlin/Native. With the JVM target alone, a JVM API used in `commonMain` would still build, so the `macosArm64` target compiles `commonMain` and fails on it. Logic that does not need the JVM goes to `commonMain` from the start, so that later designs are not pulled toward the JVM by where existing code happens to sit.

The code is split into Gradle modules: among them, rules the `nikol` command shares with the app in `agent-protocol`, `lens:core` and `settings-core`, the app's calls into the OS in `platform`, the lens feature in `lens:runtime`, which cannot reach the app, and the components the UI shares in `ui-core`. Before adding a module, moving code between modules or changing `platform/` or the Kotlin/Native code of `cli/` (`nativeMain`, `macosArm64Main`, `linuxX64Main`), read `docs/development/modules.md`, which says what each module holds.

libghostty-vt provides parsing, screen state, scrollback, selection, search, key and mouse encoding, and render data. Drawing, fonts, IME, the PTY, and windows are ours to build.

## Commands

Run `scripts/build-native.sh` once after cloning: it builds the files in `native/` that the app and the tests load, and needs the Xcode command line tools. A git worktree uses the main checkout's (`docs/development/tooling.md`, "Native files").

- `./gradlew run` starts the app.
- `./gradlew jvmTest` runs the JVM tests of every module; it builds the `nikol` command and the lens server first, which some tests start.
- `./gradlew lintMain` runs detekt on the main code of every module, with Nikol's own rules in `lint/code`, the rules about how declarations are laid out in `lint/architecture`, which Konsist runs as tests, and `checkModules`, which holds each module to the modules it may depend on. None of them builds a module of the app. Before adding or changing a lint rule, read `docs/development/tooling.md`, "Lint". `./gradlew lintTest` runs a few of the rules on the tests' code. `./gradlew check` runs both.
- `./gradlew macosArm64Test` compiles `commonMain` for Kotlin/Native and runs `commonTest` there, which catches JVM APIs in common code. It also runs the tests of the `nikol` command in `cli/`, which `./gradlew :cli:linuxX64Test` runs on Linux, where the command is built for its lints.
- `./gradlew :lens:runtime:goldenTest` runs the golden tests, which draw each lens component and compare it with its recorded picture; `jvmTest` leaves them out and `./gradlew check` runs them. Recording them again and reading a failure are in `docs/development/tooling.md`.

Files made from others, such as the copies in the `nikol-lens` skill, a lens component's pictures and the icons, are checked by tests; the pictures in `docs/images/` and what `SKILL.md` says in its own words are not, see `docs/development/tooling.md`.

Before changing a lens component (`composeMain` of `ui-core` or `lens:runtime`), `docs/lenses/`, `examples/lenses/`, `plugins/nikol/skills/nikol-lens/`, `packaging/`, `build-logic/`, `scripts/memory/` or `site/`, read `docs/development/tooling.md`: how these tools work, the convention plugins, the memory watch and `make install`.

## Boundaries

Each line is the rule; the doc it names holds the design, and is read before the change it names.

- **Terminal state is separate from terminal views.** A terminal keeps reading output while no view shows it.
- **Programs run in the terminal server, which outlives the app.** `nikol-terminal-server` (`terminal/server/`) owns every tab's PTY and its own copy of the screen, so that programs can keep running after Quit. Before changing `terminal/server/`, `terminal/protocol/`, `process/TerminalServer*`, `process/RemoteProcess` or how tabs are saved and restored, read `docs/development/terminal-server.md`.
- **The owner of the terminal process is replaceable.** It sits behind `TerminalProcess`, an interface limited to what a separate process can give, which is how it moved out of the app. Before adding to that interface, read `docs/development/terminal-server.md`, "The owner of a terminal's process".
- **Lenses run in the lens server, which ends with the app.** `nikol-lens-server` (`lens/server/`) runs lenses' JavaScript outside the app, in a sandbox without files, network, programs or signals, so that a memory bug in QuickJS ends that process and not the window; the app reads what a lens names, with the checks it applies to every lens, and runs programs (`exec`, `ui.terminal`) and shows web pages (`ui.webview`) only for a lens whose manifest names them. Before changing `lens/server/`, `lens/protocol/`, `LensServerClient`, `LensServerEngine`, `LensServers` or how `LensRuntime` makes its engines, read `docs/development/lens-server.md`.
- **Calls that differ by OS sit behind an interface chosen at run time,** in the `platform` module, as do macOS folders such as `Library/Application Support`. Lint rejects running a command, loading a system library, reading `os.name` or writing such a folder elsewhere; a use that must stay there takes `@Suppress` with the reason beside it. Before one, read `docs/development/modules.md`, "platform".
- **App state is independent of UI.** Every change goes through a named command such as `workspace.create`; sidebars, other chrome and lenses only subscribe to state and run commands. Before changing `state/` or `agent/AgentRecords.kt`, or adding a command, read `docs/development/app-state.md`.
- **The sidebar is a lens.** A change to the sidebar goes into the bundled `sidebar` lens (`examples/lenses/sidebar`), and into the lens components when it needs a part they lack, not into a Kotlin view, so that a user's own sidebar lens can do anything Nikol's does. Before changing it, read `docs/development/tooling.md`, "The bundled lenses".
- **The UI layer keeps only what needs the UI toolkit.** Composables in `ui` turn toolkit events into plain calls, lay out and draw; decisions and the state behind them live in plain classes outside `ui` with their own unit tests.
- **Use Nikol's own components** (`ui-core`'s `ui/core/mac`) rather than the toolkit's, which lint rejects; when Nikol lacks one, add it there.
- **A composable takes the values it shows, not `AppState`,** which changes several times a second while agents work; lint rejects one that takes it.

Before adding or changing a composable, a component in `ui/core/mac` or how a screen is laid out, read `docs/development/ui.md`, which holds the last three in full.

## Agents

Nikol follows the status of the coding agents in its tabs, and a coding agent in a tab can hand work to another agent, which runs in a new tab next to it, through the `nikol agent` command (`cli/`), which talks to the app over a Unix socket in the shapes of the `agent-protocol` module. These rules hold for every change:

- Agent status comes only from OSC 7501 reports, never from screen text, since screen text differs between agents and their versions.
- A worker's report comes only from `result.md` in its run folder, never from its screen or its transcript, so that any agent works and a change to an agent's transcript format cannot break it.
- A worker can call only `nikol agent ask`, which reaches only the agent that started it, and a run answers only callers in the workspace that started it, so that a worker with fewer rights cannot start or steer one with more. A tab stays a worker for its lifetime, also after its run is gone, and goes with the agent that started it: when that agent exits or its tab closes, and at a restart when either does not come back.
- Workers run as TUIs in tabs, never headless: the TUI asks before it uses an API key in the environment, while `claude -p` uses one without asking.
- Everything a worker can write is untrusted: read it without following links, only as a regular file, and with a size limit.

Before changing `agent/`, `delegation/`, `control/`, `scheduler/`, `cli/` or the `agent-protocol` module, or anything about roles, workers, the orchestrator or the Scheduler, read `docs/development/agents.md`.

## Customization

Nikol is meant to be shaped by the person who uses it, so prefer letting the user change a look or a behaviour over fixing it, not in every case but as far as it reasonably goes. Each kind of change has its place: a choice any user may want goes to the settings (`settings.json`, shown in the settings screen), colours go to themes, and what is drawn in the sidebar, the footer, the panels and popups goes to lenses.

- **A value Nikol picks for its own look becomes an option when a lens could want another.** Give the component an option with Nikol's value as its default, so that the bundled lenses and the user's existing ones look as they did. For example, the space between a `ui.progress` bar's segments was one pixel for every bar, and is now its `gap` option, one pixel unless given.
- **What Nikol draws with lenses, a user's lens can draw too.** Nikol's own lenses use only the components and options documented for every lens, so that copying one into the lenses folder and changing it is always enough to change that part of Nikol.
- **An option is bounded.** Clamp it to a range that cannot break the window, as `gap` is to 0 to 16 dp, and keep each option to what it names, so that a wrong value spoils at most the part that uses it.
- **Customization does not widen what Nikol reaches.** An option never lets a lens or a setting do what "Using the user's agents and files" and "Untrusted input" rule out, and a choice that changes how the user's agents run is offered in the settings, not made a default.
- **Names a lens sees are the common words of web and mobile UI, not Compose's.** Before adding or renaming a part, an option or an event of the lens API, read `docs/development/lens-api.md`.
- **Some things stay fixed on purpose**, such as Cmd+Q and Cmd+1 to Cmd+9, which the settings cannot rebind. When a change leaves something fixed, write why where it is decided, so that the next change does not open it up by accident.

## Using the user's agents and files

Nikol runs the user's own coding agents on their own login and reads files the user wrote, so what it does with them must stay visible to the user and leave them as the user set them up.

Do as much for the user as these rules allow, and no more: when a feature could be built by reaching further into the user's agents, files or secrets (a hook in their settings, a saved command line), build it from what Nikol may already read, or offer the reach as a choice in the settings.

- **Never change an agent's own setup.** The one variable Nikol sets is `CLAUDE_CODE_SKIP_PROMPT_HISTORY` in the start script of a Claude Code worker or scheduled run, and only while Save workers' history or Save scheduled runs' history is off in the settings, which say so; it reaches only that worker or run and the programs it runs. Otherwise, Nikol does not write to `~/.claude`, `~/.codex`, a global `CLAUDE.md` or `AGENTS.md`, shell startup files, or the environment of a shell. A feature that would need such a change shows the user the steps in the settings instead, and Nikol only reads the result if the user made it. Files Nikol needs for its own work go to its own folders (`~/Library/Application Support/nikol/`), such as a run's prompt or the orchestrator's system prompt.
- **Start agents where the user can see it.** An agent starts from a command typed into a tab's shell, so that it shows on screen, or from a script in Nikol's folder whose path is typed. A worker's line starts with a space, so that shells set to skip such lines (fish by default) leave it out of their history: run again from there, it would start an agent with a worker's permission flags outside any run. Nikol does not start an agent hidden, and does not send an agent anything on its own after it starts, other than `nikol agent send` from the agent that started it. The Scheduler is the one place Nikol starts an agent without a click or a key at that moment, and the one place it ends an agent on its own: only for a task in the user's task file, at the task's time, while Nikol is open, and with no permission flags added. Its limits are in `docs/development/agents.md`, "The Scheduler"; read it before changing `scheduler/`.
- **Show what Nikol adds.** The settings show how each menu item starts its agent, what Nikol puts into an agent's prompt or system prompt, and every argument Nikol adds to what the user would type, such as the workers' permission flags. Take what is shown from the same definitions the launch uses (`orchestratorLines`, `workerLines`), so that the two cannot drift apart.
- **Name every file Nikol reads.** A file of the user's that changes what Nikol does, such as `settings.json` or a role, is named in the settings with its folder. Nikol does not create or change it on its own; only the user's own action in the settings writes it, such as + Add Role or a role's fields, or what they do in a lens, which may set one setting, the workspace order (`settings.workspaceOrder.set`), as the sidebar's heading does: any lens can run it, but only while it handles what the user did, such as a click or a key, and only with one of the setting's own values.
- **When in doubt, ask in the UI.** A new way of using the user's agents or files that these rules do not cover is offered to the user as a choice in the settings, not made a default.

## Reviews of a change

A change that adds or changes code gets reviewed for security and for performance, memory leaks included, before it is done, by two agents working apart from each other and from the author, each given the diff, the rules here and the docs in `docs/development/` that the changed code points to, rather than the author's conclusions. Check each finding against the code and fix the real ones with a test. Review once the code of the change is written, before running all tests (`./gradlew jvmTest macosArm64Test`), so that the fixes are tested in the same run. A finding left as it is gets its reason in the commit message, in this file or in the doc it points to, so that the next review does not raise it again.

The reviews also look for paths and commands that differ by OS outside the platform code, such as a `"/bin/zsh"` written in a view: `PlatformApi` and `PlatformPath` (`lint/code`, set in `config/detekt.yml`) catch the APIs that reach the OS and the macOS folders, but not every such string.

A reason for leaving a finding is about the change itself: what the finding would cost on the path the change adds, and why that cannot happen there or is acceptable. That existing code does the same is not a reason, since a new path can bring inputs the old one never sees: a folder a lens takes from an old transcript may sit on a network mount that stopped answering, while the folder of the tab on screen almost never does. When existing code has the problem too, fix the new path anyway and record the existing one as work of its own.

## Performance

- After changing how output is read or how the screen is drawn, measure with `scripts/bench/run.sh`, which cats the files `./gradlew :app:writeBenchFiles --args="<directory>"` writes, and `NIKOL_PROBE`, and pass their results to `./gradlew :app:checkBench --args="<result files>"`, which holds the limits from the design (`app/src/jvmTest/.../bench/BenchCheck.kt`) and fails when one is over. Dispatching `.github/workflows/memory.yml` on a branch measures the cats on CI instead, read against develop (`docs/development/tooling.md`, "The benchmark on CI").
- Do not animate continuously: each frame rebuilds the drawing of the whole window, and lint rejects Compose's infinite animations. When something must move, step it on a timer (the working mark turns every 125 ms), change only layer properties such as `graphicsLayer { rotationZ }` so the content is not redrawn or recomposed, and stop the timer when nothing needs it.
- Treat a change of `AppState` as frequent: coding agents turn a spinner in their terminal title, so the state changes several times a second for each agent's tab. Work on a change should follow what changed, not the whole state. Recompute a value only when the inputs it depends on change, and keep system calls and file reads out of that path.
- Keep work over a collection at most linear in its size. Build a lookup once rather than scanning the whole collection for each element.

## Waiting for something to happen

Wait for the event, not by asking again on a timer, in the app, the programs it ships and the tests: polling wakes for nothing, and its interval is a delay added to every answer. Lint rejects a sleep such as `Thread.sleep`. Before waiting for a process, a file, a thread or a peer, in code or in a test, read `docs/development/waiting.md`: what reports each event and the helpers the tests have.

## Third-party licenses

The About window lists every library in the app with its license text, as their licenses require, and a dependency under a license not yet allowed fails the build. Before adding or upgrading a dependency, a native library, a font or a theme, read `docs/development/licenses.md`.

## Untrusted input

- Treat text that programs send as untrusted: terminal titles (OSC 0 and 2), the working directory (OSC 7), and the `title` and `message` of program status reports (OSC 7501). Before showing it outside the terminal, such as in the sidebar, remove invisible formatting characters like direction overrides and zero-width characters, and never interpret it as markup. A diff (`ui.diff`) is the exception: it shows each of them, and each control character, as its code point, such as `⟨U+202E⟩`, since a diff is read to check code, and a hidden direction override is how code that reads one way and runs another gets through.
- Leave libghostty-vt's Kitty image media other than direct data off (file, temporary file and shared memory, all off by default): with them, output from any program, one over ssh included, could make Nikol read local files and learn from the reply whether they exist. `TerminalEngineTest` fails when one is on in the app's terminals, and `VtEngineTest` (`terminal/server/`) when the file or shared memory medium is on in the terminal server's.
- Check pasted text with `ghostty_paste_is_safe` and ask before sending text that could run a command at once, as `terminal.paste` does today.
