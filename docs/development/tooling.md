# Tools beside the build

The scripts and Gradle tasks that keep generated files, pictures and copies in step with their sources, and the tests that run outside `jvmTest`. Read it before changing a lens component (`composeMain` of `ui-core` or `lens:runtime`), `docs/lenses/`, `examples/lenses/`, `plugins/nikol/skills/nikol-lens/`, the UI that `docs/images/` shows, `packaging/`, `build-logic/` or `site/`. The commands every change uses are in `AGENTS.md`.

## Convention plugins

Modules apply the convention plugins in `build-logic/`: `nikol.multiplatform` (Kotlin Multiplatform with the JBR toolchain, `kotlin-test` and compiler warnings treated as errors, plus `nikol.lint`) and `nikol.lint` (detekt with `config/detekt.yml`, a baseline at the module's `config/detekt-baseline-main.xml`, and the rules in `lint/code`; see "Lint"). A new module applies `nikol.multiplatform` and declares only its targets and dependencies; see `modules.md`.

## Lint

Lint is two tools, and neither builds one of the app's modules, so that `./gradlew lintMain` takes seconds whatever changed: both read the sources, and only `lint:code`, `lint:architecture` and `build-logic` are compiled for them.

- **`lint:code`** holds detekt rules about what the code inside a file does: a number of dp written into a padding (`SpacingLiteral`), a sleep (`SleepCall`), a use of the toolkit's components outside `ui/core/mac` (`ForbiddenApi`), of the OS outside the platform code (`PlatformApi`, `PlatformPath`), of an animation that runs every frame (`ContinuousAnimation`), a method that is too complex. What each forbids and where is in `config/detekt.yml`. A use that must stay takes `@Suppress("<rule>")` on that statement or declaration, with the reason beside it.
- **`lint:architecture`** holds the rules about how declarations are laid out: a file's package (`ModulePackage`), an import that names what it brings (`WildcardImport`), what a composable takes (`ComposableParameterType`), and which part of the code knows which: the state and the views (`StateIndependentOfUi`, `UiWithoutStore`), what draws (`ComposeOutsideUi`), the platform module (`PlatformWithoutToolkit`), and what stays in `commonMain` (`StateInCommonMain`, `ModelInCommonMain`). `ArchitectureTest` holds every module's sources to them with Konsist, which parses the files and compiles nothing. What they forbid is in `Rules.kt`. A declaration that must stay takes `@Suppress("<rule>")`; a rule about a file or its imports takes `@file:Suppress`, which covers every import of the file, since an import carries no annotation of its own.

A new rule goes to `lint:architecture` when Konsist's declarations answer it: packages, source sets, imports, annotations, the parameters and types a function or a class is declared with. Which part may know which is such a rule, told by the imports of the files in a package; between modules it is `checkModules` that holds it, since a module cannot import what it does not depend on. A rule told by imports does not see a name written in full where it is used (`java.awt.Toolkit.getDefaultToolkit()`), nor a member of a value another part hands over, such as a store kept in a class of another package: those are inside functions, and are left to review. The views' packages and the files that put the window together are listed in `Rules.kt`, so that a new one is a decision made there. A rule about what happens inside a function goes to `lint:code`: Konsist gives a function's body only as text, and a rule built on that text needs a lexer and a search of its own, which is what detekt's syntax tree is for. A rule that would need the type of an expression fits neither: tell it by how it is written, or leave it to review.

detekt runs by source set, without type resolution; resolving types would take a build of every module before lint, which is what made it slow. So a rule of `lint:code` tells what it looks for by how the code is written:

- `ForbiddenReferences`, which `ForbiddenApi`, `PlatformApi` and `ContinuousAnimation` are, finds a class or a function by the full name written, by the file's imports (the name or the alias an import gives, and what is written after it, as in `LinkAnnotation.Url`), and in `java.lang`. A member such as `browse` or `exec` is reported in a file that names its class, whatever it is called on, and the names under `members` in `config/detekt.yml` wherever they are called, since a value of a forbidden class can come from code that may use it.
- `SleepCall` tells a sleep by the class or the `TimeUnit` constant before it, and reports every `sleep` in a file that imports `TimeUnit`.

What these cannot see is a member reached through a value whose type the file never names, such as a `JFrame`'s `rootPane` on a `ComposeWindow`. That is left out on purpose, as the price of not compiling; where such a member matters, name it under `members`. A rule that needs resolved types does not run in these tasks at all, which is why detekt's `Deprecation` is not on: the compiler reports a deprecated use, and every module's build treats a warning as an error.

The imports are what these rules read, so `WildcardImport` keeps the main code from importing with `*`.

Konsist resolves the types a composable is declared with from the file's imports, its package and the project's files, type aliases included; a type that does not resolve is reported when its name matches. Kotlin's own names for the `java.util` collections (`kotlin.collections.ArrayList`) are listed beside them in `Rules.kt`, since Konsist does not follow those aliases. Konsist takes a source set for the tests' when its name holds "test", and a rule passes on no declarations, so `ArchitectureTest` also checks that it read a file of each kind of main source set.

To add a rule to `lint:code`: write the `Rule` beside the others, without `RequiresAnalysisApi`, name it in `NikolRuleSetProvider`, turn it on in `config/detekt.yml` with the reason as a comment, turn it off in `config/detekt-test.yml` unless it is about tests too, and test it as `SleepCallTest` does. To forbid one more class or function in a part of the code, add it to the `forbidden` list of the rule that names that part; no code is needed.

To add a rule to `lint:architecture`: add a test to `ArchitectureTest` that passes the rule's name as `testName`, which is what `@Suppress` takes, keep what it forbids in `Rules.kt`, and check what it finds on code written for it in `ChecksTest`.

`./gradlew lintMain` runs both, and so does CI's lint job, which needs no change for a new rule. A module's detekt baseline is one file for all of its main code, `config/detekt-baseline-main.xml`; detekt's baseline tasks write one file per source set, so copy what they find into it.

Konsist is pinned in `gradle/libs.versions.toml`; it runs in the test JVM only and is not part of the app. It parses with its own Kotlin compiler (2.4), so after a Kotlin upgrade that adds syntax, run `./gradlew lintMain` before using the syntax. After changing a rule of `lint:code`, run `./gradlew --stop`: the Gradle daemon keeps the rules it loaded.

## Native files

`scripts/build-native.sh` downloads the pinned libghostty-vt release, checks its SHA-256, and builds the files in `native/` that the app and the tests load. It needs the Xcode command line tools. A git worktree without its own `native/` uses the main checkout's when those were built from the libghostty-vt version and the `native/ctty.c` the worktree has (`native/stamp`), so a worktree needs no run of its own; the tests, `./gradlew run` and the packaged app all use them.

## Tests and lint

`./gradlew jvmTest` covers every module with a JVM target, among them `agent-protocol`, `lens:core`, `settings-core`, `platform`, `ui-core` and `lens:runtime`; it builds the `nikol` command first, since one test runs it inside a terminal, and the lens server, which the lens tests start.

`./gradlew lintMain` runs detekt by source set, without type resolution, and the Konsist tests of `lint:architecture`; "Lint" above says what each holds. It also runs `checkModules`, which fails when a module depends on one that `allowedModuleDependencies` in `build.gradle.kts` does not list for it. `./gradlew lintTest` runs on the tests' code only the rules `config/detekt-test.yml` leaves on, such as `SleepCall`.

## Golden tests

`./gradlew :lens:runtime:goldenTest` runs the golden tests in `lens/runtime/src/jvmTest/.../lens/runtime/ui/golden/`, which `jvmTest` leaves out and CI runs in the `package` job, apart from the tests: they draw each lens component in the Default and Light themes and compare it with its picture in `lens/runtime/src/jvmTest/snapshots/`, so that a Compose upgrade or a change that breaks a component's look fails. `./gradlew check` runs them too. `./gradlew :lens:runtime:goldenTest -Proborazzi.test.record=true` records them again; a change that changes a component's look commits the new pictures with it. On a failure, `lens/runtime/build/outputs/roborazzi/` holds the picture drawn and one with the recorded picture, the difference and the new one side by side, and CI uploads that folder as the `golden-diffs` artifact. Up to 0.1% of a picture's pixels may differ, for glyph edges that another macOS version rasterizes differently; keep a scene small enough that losing a part shows over that, or draw the part larger. When a component is added, add its scene: `CatalogExamplesTest` fails while an example of the catalog has no picture named after it in both themes.

## The site

`./gradlew :site:assembleSite` builds into `site/build/site/` the site that `.github/workflows/pages.yml` publishes to GitHub Pages, started by hand only: `README.md` rendered as the top page in the Neon theme's colors, under `guide/` each page of the lens guide in `docs/lenses/` with a list of them, and under `lens/` the lens component catalogue, with a bar on every page that leads between them, a web page that runs each component's example lens in the browser with the app's own lens views. Serve that folder over HTTP to open it, since the browser does not load WebAssembly from a file. When a component is added or changed, add or update its example in `site/src/wasmJsMain/resources/examples/`. The lens views and the components they use sit in `composeMain` of `ui-core` and `lens`, shared by the JVM and the browser, so a JVM API there fails `./gradlew compileKotlinWasmJs`. How the site is built is in `modules.md`, "site".

## The nikol-lens skill

`scripts/sync-lens-skill.sh` copies the pages of the lens guide in `docs/lenses/`, all but `README.md`, its table of contents for people, and `examples/lenses/` into the `nikol-lens` agent skill (`plugins/nikol/skills/nikol-lens/`), which ships them so that an agent can write a lens outside this repository. The guide is one page per topic so that an agent reads only the pages its lens needs; put a new topic in a page of its own rather than growing one every lens reads (`basics.md`, `api.md`, `components.md`). Run it after changing either; `LensSkillTest` fails while the copies differ. The skill's own `SKILL.md` is written by hand, so update it when a slot, an example, a page of the guide or a rule it names changes; `LensSkillTest` checks only that it names every page it carries and that its list of examples matches `examples/lenses/`.

## The bundled lenses

Nikol's own sidebar, footer and header are the lenses in `examples/lenses/`, copied by hand into `lens/runtime/src/jvmMain/resources/lenses/`; `BundledLensesTest` fails while a copy differs. A user's sidebar lens that fails gives way to the bundled one, which says why. Tests draw the sidebar with `BundledSidebar` (`app/src/jvmTest/.../ui/`).

## Pictures in the docs

`make doc-shots` captures the pictures in `docs/images/`: `scripts/doc-shots.sh` opens each scene of `app/src/jvmTest/.../docshots/` (fixed state, scripted terminals, the example lenses) in a real window through `:app:runDocShots`, captures that window with `screencapture`, and compresses it with `pngquant`. Run it after a UI change that the pictures show, which no test notices; it needs pngquant and the Screen Recording permission for the app that runs it.

## The app icon

`scripts/build-icon.sh` renders `packaging/nikol.svg` into `packaging/nikol.icns`, the app icon, at every size, into `app/src/jvmMain/resources/icon/nikol.png`, the image the About window shows, and into the site's favicons in `site/src/wasmJsMain/resources/`: `favicon.svg` and `favicon.png` cropped to the icon's body, since the transparent margin of the macOS icon grid would make them look small in a browser tab, and `apple-touch-icon.png`, a square without corners, since iOS rounds the corners itself. Run it after changing the SVG and commit the results with it: it also writes the SVG's SHA-256 to `packaging/nikol.svg.sha256`, and `IconFilesTest` (`site`) fails while that differs from the SVG's or `favicon.svg` is not the SVG cropped. `packaging/nikol-shell.svg` is the same icon with a shell chevron between the panes; it is kept but not used.

## Watching for memory leaks

`scripts/memory/run.sh <report.json>` watches for memory leaks: through `:app:runMemoryWatch` (`app/src/jvmTest/.../memorywatch/`) it starts the app as `main` builds it (`launchApp`), opens 20 tabs that each print more than their scrollback and end, and after each of 6 cycles writes the app's Java heap after GC, threads and open descriptors, and the `phys_footprint` of the app, the terminal server and the lens servers. The first cycle carries warm-up, so compare the later ones. `.github/workflows/memory.yml` runs it every week and keeps the report as an artifact for 90 days; its summary also sets the report beside those of the last two runs on develop that finished, through `scripts/memory/compare.sh`, so that a run on a branch is read against develop. It uses an empty config folder and a copy of the terminal server of its own (`app/build/memory-watch/`), whose folder no `./gradlew run` shares.

## The benchmark on CI

`scripts/bench/ci.sh <result.txt>` runs `scripts/bench/run.sh` as a person does, in a throwaway window that `./gradlew run` opens with `NIKOL_COMMAND`, an empty config folder, no keyboard and a copy of the terminal server of its own (`app/build/bench/`, through `-PbenchTerminalServer`) for the reason the memory watch has one, and writes the result file that `:app:checkBench` reads. The `check_throughput` job of `.github/workflows/memory.yml` runs it beside the memory watch, every week and when dispatched on a branch. It measures the cats alone: no key reaches a window on the runner, so the key-to-frame probe (`NIKOL_PROBE`) is still measured by hand. The limits in `BenchCheck.kt` hold for a developer's Mac and the runner is another machine, so the job shows them without failing on them, and its summary sets the medians beside those of the last two runs on develop that finished, through `scripts/bench/compare.sh`. The runner's screen is smaller than the window, which it shrinks: the first run measured at 91x33, not 122x40, and took 4.5 to 7 times the limits. So read a CI time only against CI times at the same grid, which compare.sh shows beside the times. Within that run the slowest of six cats took up to 1.56 times the fastest, so take a difference in the medians as a change only when it is well past that, or when several runs agree. To measure a change, dispatch the workflow on its branch and on one with the same workflow over the commit before it, at about the same time. The summaries also go to the job's log.

## Installing

`make install` builds the app, puts it in `/Applications` and links the `nikol` command inside it (`Contents/app/resources/nikol`) into `~/.local/bin`, as kDiffViewer does with `kdv`.

## Releasing the nikol command

Pushing a tag that starts with `v` runs `.github/workflows/release.yml`, which links the `nikol` command for macOS and for Linux (`modules.md`, "cli"), packs each with `scripts/package-cli.sh` and publishes `nikol-macos-arm64.tar.gz`, `nikol-linux-x64.tar.gz` and their `.sha256` files as that tag's GitHub release, so that a CI can run `nikol lens lint` and `nikol settings lint` on a config folder without building Nikol. An archive holds the command, `LICENSE` and `THIRD-PARTY-NOTICES.txt` (`licenses.md`, "The nikol command's archive"). The app is not released: its bundle is not signed with a Developer ID, so Gatekeeper stops a downloaded copy, while a command fetched with `curl` or `gh` carries no quarantine mark and runs with the linker's ad-hoc signature. The builds run with a token that only reads, and a last job without a checkout publishes their archives once both are there. A run for a tag that already has a release fails rather than replace its archives; delete the release to publish it again.
