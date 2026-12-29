# Modules

How to decide which Gradle module code goes in, when to split off a new one, and what a module may depend on. Which modules there are, their targets and their dependencies are in the build files and not repeated here: `settings.gradle.kts` lists the modules with a line on each, and `allowedModuleDependencies` in `build.gradle.kts` lists what each may depend on. Add here only a reason or a decision that the code does not show.

## When to split

Split code into a module when at least one of these holds, not only to make the layers look tidy:

- It has a boundary worth enforcing, such as the lens machinery not knowing the app.
- It has a second user, such as the `nikol` command sharing the settings rules.
- It is large enough that building and testing it alone pays off: Gradle caches each module's build and tests, so a change to the app does not run the module's tests again.

Each module costs its own Gradle setup, detekt baseline and test settings, which is the reason for the rule above.

A feature that uses the app's state or its UI components cannot be split off before those are modules of their own, since a module cannot depend on the app.

## Which way dependencies point

Dependencies point from the app down. A module does not depend on the app, and feature modules such as `lens:runtime` do not depend on each other; they build on the common modules (`-core`, `-protocol`, `platform`). `checkModules` fails on a dependency that `allowedModuleDependencies` does not list, but not on a wrong one added to the list, so check a new entry against this rule.

The code that ties a module to the app lives in the app, as `app/lens` does for lenses. The module declares the interfaces and composition locals it needs, and the app hands them in. That is for a few ties, not a way around the limit above on what can be split off.

## Where code goes

- **It calls the OS, and the call differs by OS:** `platform`, behind an interface chosen at run time. What Nikol decides to do with the call stays with its caller. The Kotlin/Native programs call the OS through cinterop instead, since `platform` runs on the JVM. A call that belongs to a component or a window, such as AppKit's menus, stays beside it in `ui/core/mac` or the app's `ui/mac`, since `platform` knows no UI toolkit.
- **The app and the `nikol` command both need it:** the `-core` or `-protocol` module of its area, never a copy in each.
- **It is a component that knows nothing of the app:** `ui-core`. It takes the values it shows and reports what happened through callbacks. When it needs the app's state, keys or commands, it stays in the app.
- **It belongs to one feature that has a module:** that module, from its rules to its views.
- **Anything else:** the app, until one of the reasons under "When to split" holds.

Some places are decisions rather than what these rules give:

- `visibleText` is in `lens:core` although it is not about lenses, since that is the lowest module that everything showing untrusted text reaches. It moves when Nikol has a common module below it.
- Bindings of the libraries Nikol ships, such as libghostty-vt and the web view, are beside the code that uses them rather than in `platform`, since they are not the OS.
- The names of the commands a shortcut runs are in `settings-core`, for `nikol settings lint`; the commands themselves are in the app.

### platform

Code there knows neither the UI toolkit nor Nikol's own rules, so that every module, the ones without a UI included, reaches the OS through one set of definitions.

`PlatformApi` and `PlatformPath` (`lint/code`) fail on a call or a folder of one OS written elsewhere. Move the call here. `@Suppress`, with the reason beside it, is for a use that is not about the OS, such as loading the libghostty-vt that Nikol ships.

## Names

- A module is named by its role, or by the feature it holds whole. The name should not promise more than it holds: `ui-components` would read as the place for all of the UI, and `design-system` as the place for the terminal's themes too, so the shared components are in `ui-core`.
- Modules of one area sit in a group named after the area, which holds no code of its own. An area with a single module stays at the top, as `settings-core` does, rather than becoming a group of one.
- `core` is the common layer of an area, `protocol` is what two programs speak, `server` is a program of its own, and `runtime` is the feature itself.

## What to check when code moves

What the build and lint report by themselves is left out.

- **Targets.** Give a module with a `commonMain` the `macosArm64` and `linuxX64` targets too, even when only the JVM uses it: without them, a JVM API in `commonMain` builds.
- **Visibility.** Make public only what another module uses. Test hooks stay `internal`, and their tests move with the module; a test that needs both the module and the app stays in the app. What the tests of both need is in the module's test fixtures (`jvmTestFixtures`), not copied and not in a module of its own.
- **Compose stability.** A type from a module without the Compose compiler is unstable, without a warning, unless `build-logic/compose-stability.conf` names it. Name it, and compare `./gradlew compileKotlinJvm -PcomposeReports --rerun` before and after the move.
- **Tests.** The app's test settings do not reach the module: set what its tests need in its own build file, such as the working directory. A test that needs macOS itself takes JUnit's `@EnabledOnOs(OS.MAC)` with the reason in `disabledReason`, which skips it elsewhere; on macOS it always runs, so that a missing file or program fails.
- **Packaging.** After `./gradlew createDistributable`, check that the module's resources are in the app, and that `app/build/reports/licensee/jvm/artifacts.json` lists the libraries it brought, since the About window shows them.
