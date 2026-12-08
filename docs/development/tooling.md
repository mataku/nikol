# Tools beside the build

The scripts and Gradle tasks that keep generated files, pictures and copies in step with their sources, and the tests that run outside `jvmTest`. Read it before changing a lens component (`composeMain` of `ui-core` or `lens:runtime`), `docs/lenses/`, `examples/lenses/`, `plugins/nikol/skills/nikol-lens/`, the UI that `docs/images/` shows, `packaging/`, `build-logic/` or `site/`. The commands every change uses are in `AGENTS.md`.

## Convention plugins

Modules apply the convention plugins in `build-logic/`: `nikol.multiplatform` (Kotlin Multiplatform with the JBR toolchain, `kotlin-test` and compiler warnings treated as errors, plus `nikol.lint`) and `nikol.lint` (detekt with `config/detekt.yml`, a baseline at the module's `config/detekt-baseline-main.xml`, and the rules in `lint/`). A new module applies `nikol.multiplatform` and declares only its targets and dependencies; see `modules.md`.

## Native files

`scripts/build-native.sh` downloads the pinned libghostty-vt release, checks its SHA-256, and builds the files in `native/` that the app and the tests load. It needs the Xcode command line tools. A git worktree without its own `native/` uses the main checkout's when those were built from the libghostty-vt version and the `native/ctty.c` the worktree has (`native/stamp`), so a worktree needs no run of its own; the tests, `./gradlew run` and the packaged app all use them.

## Tests and lint

`./gradlew jvmTest` covers every module with a JVM target, among them `agent-protocol`, `lens:core`, `settings-core`, `platform`, `ui-core` and `lens:runtime`; it builds the `nikol` command first, since one test runs it inside a terminal, and the lens server, which the lens tests start.

`./gradlew lintMain` runs detekt with type resolution in modules that have a JVM target; `cli` has none, so it gets detekt's per source set tasks. It also runs `checkModules`, which fails when a module depends on one that `allowedModuleDependencies` in `build.gradle.kts` does not list for it. `./gradlew lintTest` runs on the tests' code only the rules `config/detekt-test.yml` leaves on, such as `SleepCall`.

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

## Installing

`make install` builds the app, puts it in `/Applications` and links the `nikol` command inside it (`Contents/app/resources/nikol`) into `~/.local/bin`, as kDiffViewer does with `kdv`.
