# Modules

How Nikol's code is split into Gradle modules, what each one may depend on, and what to check when a module is added or code moves between modules.

## The modules

| Module | Holds |
|---|---|
| `app` | The window, the UI, `AppState` and its commands, terminals, agents, and what ties the modules below to them; it builds `cli`, `terminal:server` and `lens:server` and ships them in the app |
| `ui-core` | The components, spacing, corners, colors and interface font that the UI shares, and the title bar's client regions |
| `agent-protocol` | The shapes of the `nikol agent` socket, shared with the `nikol` command |
| `lens:core` | The lens manifest, the bootstrap script and import rules a lens is loaded with, and `nikol lens lint`'s checks, shared with the command; also `visibleText`, which removes invisible characters from untrusted text, since this is the lowest module the app, the command, `lens:core` and `lens:runtime` all reach, until Nikol has a common module below them |
| `settings-core` | The settings, themes, sounds and shortcut rules with `nikol settings lint`'s checks, shared with the command |
| `platform` | The layer that connects Nikol to the OS: the calls and interfaces that differ by OS |
| `lens:runtime` | The lens feature: the machinery, the bundled lenses, and the views that draw a lens's tree |
| `cli` | The `nikol` command (Kotlin/Native), for macOS and, with its lints alone, for Linux; see "cli" below |
| `terminal:protocol` | The shapes the app and the terminal server speak; see `terminal-server.md` |
| `terminal:server` | `nikol-terminal-server` (Kotlin/Native), which owns every tab's PTY; see `terminal-server.md` |
| `lens:protocol` | The frames and messages the app and the lens server speak; see `lens-server.md` |
| `lens:server` | `nikol-lens-server` (Kotlin/Native), which runs lenses' JavaScript outside the app; see `lens-server.md` |
| `lint:code` | Nikol's own detekt rules, about what the code of a file does |
| `lint:architecture` | The rules about how declarations are laid out, such as a file's package and what a composable takes, which Konsist runs as tests; see `tooling.md`, "Lint" |
| `site` | The site GitHub Pages serves: `README.md` as the top page, rendered on the JVM at build time, and the lens component catalog, a web page that runs a lens in the browser and draws it with `lens:runtime`'s views; not part of the app |
| `test-support` | What the JVM tests of any module can use, such as `macOnly`, which skips a test on any system but macOS; only tests depend on it |

### platform

The libc functions bound through FFM, the interfaces that differ by OS, and thin helpers built straight on them, such as the bounded file reads in `platform/file/` and `platform.file.FolderWatcher`. Code there depends on neither the UI toolkit (`PlatformWithoutToolkit`, `lint/architecture`, which reads its imports) nor Nikol's own rules (`checkModules`), so that the app and other modules reach the OS through one set of definitions. Code that decides what Nikol does with a call, such as `app.process.PtyProcess` or `app.control.UnixSocketServer`, stays in the app. Bindings of the libraries Nikol ships itself, such as libghostty-vt and the web view, stay in the app too, since they are not the OS. The terminal server and the `nikol` command run on Kotlin/Native and call the OS through cinterop, outside this module.

Calls that differ by OS sit behind an interface chosen at run time (see "Boundaries" in `AGENTS.md`): `platform.process.Libc` holds only what every POSIX system has; the rest, such as reading another process's name or working directory, belongs to a `platform.process.ProcessPlatform`, picked by `os.name` as sounds are. `platform/ffi/ThisSystem.kt` picks between macOS and x86-64 Linux, which is there for the tests to run on, and throws on any other system. The Unix socket of `nikol agent` follows the same split: `platform.control.SocketLibc` and `platform.control.SocketPlatform` (the address layout, the peer's process id, SIGPIPE, and where the socket lives), with `platform.control.MacSocketPlatform` for macOS and `LinuxSocketPlatform` for Linux, and in the command, `cli/src/macosArm64Main/.../MacSocket.kt` (see "cli" below). Nikol's own folders come from `platform/file/FolderPlatform.kt`.

`PlatformApi` and `PlatformPath` (`lint/code`) fail `./gradlew check` on running a command, `java.awt.Desktop`, loading a system library, reading `os.name`, or writing a macOS folder such as `Library/Application Support` outside the platform places their `excludes` in `config/detekt.yml` list. A use that must stay elsewhere, such as loading the libghostty-vt that Nikol ships, takes `@Suppress` with the reason beside it.

### cli

The command is built for two targets. `macosArm64` is the one the app ships. `linuxX64` exists so that a CI checks a config folder with `nikol lens lint` and `nikol settings lint` on a Linux runner, which starts sooner and costs less than a Mac: Nikol does not run there, so the agent commands end with a message that says so when nothing answers at Nikol's socket (`linuxX64Main/.../LinuxSocket.kt`), which only a test of the app does. `agent-protocol`, `lens:core` and `settings-core` have the `linuxX64` target for it; the other modules that have one declare it only to run their `commonTest` on a Linux host.

What both targets share sits in `nativeMain`, on the POSIX calls the two have in common: reading files and folders for the lints, and QuickJS. What differs by OS is an `expect` there with an `actual` in `macosArm64Main` and `linuxX64Main`, which today is only the connection to Nikol. A lint gives the same answer on both, since a config folder checked on Linux is used on macOS: the lints read the folder they are given and what the links in it point to, and a check added to them must not ask the OS it runs on for anything else. `./gradlew :cli:linuxX64Test` runs `commonTest` and `nativeTest` on Linux, and `macosArm64Test` on a Mac; a Linux host also compiles the macOS code (`:cli:compileKotlinMacosArm64`) but cannot link or run it.

`terminal:server` has a `linuxX64` target too, declared on a Linux host alone, where `scripts/build-native.sh` builds the libghostty-vt it links: the app's tests start it there. Its shared code is in `posixMain`, compiled for each target rather than once, since it calls C functions of its own (`nativeInterop/cinterop/`: `posix.h`, and `macos.def` or `linux.def`). Each target's folder gives the same few declarations, such as `ProcessQueue`. `lens:server` is laid out the same way, and has the target on every host, since it links nothing Nikol builds.

On a Mac, `./gradlew check` and `./gradlew build` also compile and link the Linux binaries, the tests of every module with the target among them, which downloads the Linux sysroot once; `run`, `jvmTest`, `macosArm64Test` and `createDistributable` name the macOS tasks and build nothing more. `./gradlew linuxX64Test` on a Mac succeeds without running a test: a Mac cannot run a Linux binary, and `kotlin.native.ignoreDisabledTargets` (`gradle.properties`) silences the warning that says so.

`./gradlew assemble` also compiles `nativeMain` once for both targets (`:cli:compileNativeMainKotlinMetadata`), which `check` and the test tasks do not. That compilation alone rejects a C type whose width differs between the two, such as `st_mode`, when a call names one width (`toInt()`); `convert()` with `UnsafeNumber` passes. The `package` job of `build.yml` names that task, since no test task runs it.

A lint on CI reads a folder that a pull request may have written. The lens lint runs each lens's top-level JavaScript in QuickJS inside the command, without the lens server's sandbox; and both lints follow links, as a dotfiles folder needs. A `settings.json` linked to another JSON file shows that file's key names in the log and, for a key with the name of a setting, a value Nikol cannot read; a theme that is a link shows which of the file's lines are not a theme's, and a sound that is a link shows whether the file exists. A lenses folder, or a lens's folder, that is a link is checked at the folder it points to, which shows the names of that folder's folders and of a manifest's unknown fields in the log, runs the `main` a manifest there names and shows the error it throws; only a file named inside a lens's folder is held to that folder (`PosixLintFiles.info`). All of this is left as it is and `README.md` says how to run the lint for it: in a job with a token that only reads and no secrets, on a GitHub-hosted runner.

### settings-core

The settings, themes, sounds and shortcut rules, with `nikol settings lint`'s checks. The command uses them without the app's `AppState`, so the names of the commands a shortcut runs are in `settings-core` (`KEY_COMMANDS`) while the commands themselves stay in the app's `input/KeyMap.kt`.

### ui-core

The components in `ui/core/mac` (`Alert`, `MacPopup`, `MacSwitch`, `macClickable`, `openLink` and the others), `Spacing` and `Corners` in `ui/core/Spacing.kt`, the interface font (`InterfaceText`, `LocalInterfaceText` and the bundled Figtree files in its resources), the font lookups in `ui/core/Fonts.kt`, small parts several views draw (`CloseCross`, `drawBranch`, `opaque`), the fade from one theme to another (`Modifier.crossfadeOnChange`), and the title bar's client regions (`TitleBarRegions` and `Modifier.titleBarClientRegion`), which a view in the window's title bar marks so that a click on it reaches the view rather than moving the window. It cannot reach `AppState` or anything else of the app, so a component takes the values it shows and reports what happened through callbacks. Two files of the app's `ui/mac` stay in the app, since they are not components: `WebView.kt`, which draws the app's web views, and `QuitMenu.kt`, which adds an item to the app menu through AppKit. The screen's menu bar is a component here (`AppMenuBar`, with the model in `ui/core/menu/` and the Window menu handed to AppKit by `WindowsMenu`), so that a window of a feature module can show it too; what the menus hold and the commands they run are the app's (`chrome/AppMenus.kt`), passed in through `LocalMenuBar` with each item's action as a value of the app's choosing. The module applies the Compose compiler with the same settings as the app, `config/compose-stability.conf` included, so that a composable here taking a read-only list still skips.

Its code that uses no JVM API sits in `composeMain`, a source set the JVM and the browser (`wasmJs`) share, so that the lens component catalog in `site` draws with the same components as the app; see "Code for the browser" below. What needs the desktop toolkit or the OS stays in `jvmMain`: `Alerts.kt`, `ContextMenu.kt`, the menu bar, the font lookups and the interface fonts' files (`InterfaceFonts.kt`). `MacTooltip` is declared in `composeMain` and made by each side, with `TooltipArea` on the JVM and the content alone in the browser.

### lens:runtime

Everything of the lens feature that the `nikol` command does not share: the machinery that loads lenses into QuickJS, runs their calls and builds the trees they draw, the bundled lenses in its resources, and the views that draw those trees (`lens/runtime/ui/LensPanelView.kt`, `lens/runtime/ui/MarkdownView.kt` with the Markdown rules in `lens/runtime/markdown/`, and `lens/runtime/ui/DiffView.kt` with the rules that read a diff in `lens/runtime/diff/`). It depends only on `lens:core`, `lens:protocol`, `platform` and `ui-core`, so that it cannot reach the app: a reach into the app does not compile. What ties it to the app, such as the terminals and web views a lens shows and the Dock badge, is in the app's `app/lens` and `AppWindow.kt`, which hand the machinery its parts through interfaces such as `lens.runtime.TerminalHost` and the views theirs through composition locals such as `LocalLensTerminal` and `LocalLensWebView`. `LensPopupView`, `FooterView` and `HeaderButtons` draw lenses too but stay in the app, since they use the app's keys and commands; they draw a tree with `NodeView` and `LensColors` from here. The views are in `composeMain`, compiled for the JVM and the browser but not for Kotlin/Native, so `commonMain` still builds there; the machinery stays in `jvmMain`. The two things the views need from the platform, opening a link and a button's menu, are `expect` declarations in `lens/runtime/ui/LensPlatform.kt`.

### site

The site that `.github/workflows/pages.yml` publishes to GitHub Pages, started by hand only. `./gradlew :site:assembleSite` builds it into `site/build/site/`: `README.md` rendered as `index.html`, the pages of the lens guide in `docs/lenses/` under `guide/`, and the lens component catalog under `lens/`. The module is named for what it builds rather than for one kind of page in it, so that a page added later, such as a manual made from `docs/`, belongs here too; what is not published on the site does not.

#### The top page

The JVM side (`jvmMain`) renders `README.md` at build time (`renderTopPage`), rather than a page written by hand that would drift from it. A link to a file or folder of the repository goes to it on GitHub, and a link to the catalog's address stays on the site. The pictures it shows are copied beside it at the same paths, and they may come only from `docs/images` and `packaging`, the folders the task declares as its inputs, so that a changed picture is published again; a picture elsewhere, a path with `..` or a link fails the build rather than copying a file from outside those folders. Its colors come from the Neon theme (`Theme.NEON` in `settings-core`), and it draws with the Figtree files the catalog serves under `lens/fonts/`, so its footer links to the catalog's `licenses.html` rather than listing them again. A Content-Security-Policy in the page allows no script, since the README's HTML is published as written. `TopPageTest` renders the real README and fails when one of its links or pictures leads nowhere; the module's tests run every time rather than from Gradle's cache, since the files a link leads to are not inputs Gradle could list.

#### The lens component catalog

The browser side (`wasmJsMain`) is a page that runs a lens in the browser, for a catalogue of the lens components that a reader can use rather than only look at. The browser's own JavaScript engine evaluates `LENS_BOOTSTRAP` and the lens in place of QuickJS; `lensTree` reads the replies and `LensPanelView` draws them, as in the app. The host it hands the lens (`host.js`) reaches no file, program or command: only `timer.after` answers, and what Nikol would have done for the other calls, such as running a command, goes to the browser's console rather than the page, where a line such as `run tab.create` would read as if the browser should open a tab. An example that needs such a call says in its summary what it does in Nikol. The lens itself is not sandboxed, though: it runs with the page's rights and can use the browser's own APIs, so the page loads only the lenses it ships.

The page lists one example per component, each a lens of its own in `resources/examples/<id>.js`, named in `examples/index.json` with its group, a line about it and, for one only a popup or the sidebar may hold such as `ui.textField`, the `slot` it runs as. A component the browser cannot run, such as `ui.terminal`, is listed with `"runs": false` and a line on why rather than left out, so that every component the guide documents is in the list (`CatalogIndexTest`), and without a picture, which a reader could take for one that runs; the options stay in `docs/lenses/components.md`, which the page links to, so that they are written in one place. The list, the description and the code are HTML (`index.html`, `page.js`, `catalog.css`), so that the code is shown in the browser's own monospace font and can be selected and copied; only the preview is drawn by Compose, in the `#preview` element. The URL's hash picks the example, and only ids in the index are accepted, so that a link cannot make the page fetch a path of its choosing. Showing another example loads the bootstrap and the lens again, so no state carries over.

The page ships compiled libraries, Skia, the Figtree font and the built-in themes' colors, so `licenses.html` lists them with their texts, as the About window does for the app; see `licenses.md`.

## Names

A module's name tells roughly what goes in it, and this doc tells exactly.

- Modules of one area sit in a group named after the area, and each is named by its part of it: `lens:core`, `lens:runtime`, `lens:protocol` and `lens:server` are in `lens/`, `terminal:protocol` and `terminal:server` in `terminal/`, and `lint:code` and `lint:architecture` in `lint/`. A group holds no code of its own, so that its folder holds only its modules; it is listed in `allowedModuleDependencies` with no dependencies, since `checkModules` sees it as a module. An area with a single module stays at the top, as `settings-core` does, rather than becoming a group of one.
- `core` (`<area>-core` at the top) is the common layer of an area, which several modules depend on and which features of that area build on. `lens:core` is what the app, the `nikol` command and `lens:runtime` share about lenses; `settings-core` is what the app and the command share about settings.
- A feature module, which holds one feature whole, from its rules to its views, is named by the feature, or `runtime` in a group named by the feature: `lens:runtime` holds the lens feature.
- Any other module is named by its role: `platform` holds what differs by OS.

A module's packages start with its path; `ModulePackage` (`lint/architecture`) checks it.

The last part of a module's path may repeat across groups, as `lens:protocol` and `terminal:protocol` do. Gradle sets each module's group from its parents (`nikol.lens`, `nikol.terminal`), so the two do not stand for each other in dependency resolution, and their Kotlin module names (`nikol.lens_protocol`) differ. In the packaged app, their jars are both named `protocol-jvm` with a different hash after it, so tell them apart by their contents.

For example, the components and spacing that features share are in `ui-core`. `ui-components` would read as the place for all of the UI, and `design-system` as the place for the terminal's themes too, which are in `settings-core`.

## Splitting off a module

Split code into a module when at least one of these holds, not only to make the layers look tidy:

- It has a boundary worth enforcing, such as the lens machinery not knowing the app.
- It has a second user, such as the `nikol` command sharing the settings rules.
- It is large enough that building and testing it alone pays off: Gradle caches each module's build and tests, so a change to the app does not run the module's tests again.

Each module costs its own Gradle setup, detekt baseline and test settings, which is the reason for the rule above.

Dependencies point from the app down to the modules. A module does not depend on the app, and feature modules such as `lens:runtime` do not depend on each other; they build on the `-core` modules. What each module's main code may depend on is `allowedModuleDependencies` in `build.gradle.kts`, which `checkModules` (run by `lintMain`) holds the modules to; a new module or dependency is added there, with the reason it keeps to these rules. The code that ties a module to the app lives in the app, as `app/lens` does for lenses, and reaches the module through its public API and interfaces it defines.

A feature that uses the app's state or its UI components, such as the settings window, cannot be split off before those are modules of their own, since a module cannot depend on the app.

## What to check

- **Targets.** A module applies `nikol.multiplatform` and declares its targets. Logic that does not need the JVM goes to `commonMain`, with a `macosArm64` target so that a JVM API there fails to build, as in the app, and a `linuxX64` one so that its `commonTest` runs on Kotlin/Native on a Linux host too.
- **Code for the browser.** A module with Compose code that the browser should draw too calls `browserWasm()` and `composeMain()` from `build-logic` and puts the code in `composeMain`. A file there that uses a JVM API fails the `wasmJs` compile (`./gradlew compileKotlinWasmJs`), which plays the part the `macosArm64` target plays for `commonMain`. The browser's tests do not run: `commonTest` already runs on the JVM and Kotlin/Native, and the browser's would need Karma and Chrome.
- **Visibility.** Kotlin's `internal` ends at the module. What the app uses becomes public; test hooks, such as `LensRuntime.checks`, stay internal and their tests move with the module. A test that needs both a module and the app stays in the app.
- **Compose stability.** The Compose compiler does not see a module it is not applied to, so a type from there passed to a composable is unstable unless `config/compose-stability.conf` names it. Name the types, check them with a test such as `LensStabilityTest`, and compare `./gradlew compileKotlinJvm -PcomposeReports --rerun` before and after the move.
- **Tests.** A module's tests run in the module's folder, and the app's test settings do not reach them. A test that needs macOS itself starts with `macOnly` (`test-support`) and the reason, which skips it elsewhere; on macOS it always runs, so that a missing file or program fails. Give the tests what they need in the module's build, such as `--enable-native-access=ALL-UNNAMED` for FFM or the repository's root as the working directory for tests that read `docs/` or `examples/`.
- **Lint.** A module has its own detekt baseline at `config/detekt-baseline-main.xml`, one file for all of its main code; move the entries of the moved files there. The `excludes` of the rules in `config/detekt.yml` name folders by their packages, so a folder that moves to another module needs its entries there changed.
- **Packaging.** After `./gradlew createDistributable`, check that the module's jar and its resources are in the app, and that `app/build/reports/licensee/jvm/artifacts.json` still lists the libraries the module brought, since the About window shows them.
