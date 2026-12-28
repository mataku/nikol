package io.github.mataku.nikol.lint.architecture

// What the rules hold the code to, in one place: ArchitectureTest reads these, and a failure repeats the reason.

const val BASE_PACKAGE = "io.github.mataku.nikol"

/** The package a module's files are in: the base package followed by the module's path, with `/` and `-` read as `.`, so that `lens/core` holds `...lens.core` and `settings-core` `...settings.core`. */
fun modulePackage(module: String): String = "$BASE_PACKAGE.${module.replace('/', '.').replace('-', '.')}"

/** Whether [name], of a package or of what an import brings, is one of [packages] or inside one. */
fun under(name: String, packages: List<String>): Boolean = packages.any { name == it || name.startsWith("$it.") }

// The rules below about which part of the code knows which are told by a file's imports. A name written in full where it is
// used, or a member of a value another part hands over, is not an import and is not seen: that is left to review.

const val APP_PACKAGE = "$BASE_PACKAGE.app"
const val STATE_PACKAGE = "$APP_PACKAGE.state"

/**
 * The packages of the views. A new package of views is added here, which is a decision: a decision or a state holder in any
 * other package stays a plain class, which a unit test runs without a renderer (docs/development/ui.md, Decisions live outside `ui`).
 */
val VIEW_PACKAGES = listOf("$APP_PACKAGE.ui", "$BASE_PACKAGE.ui.core", "$BASE_PACKAGE.lens.runtime.ui")

// The files of the app's own package that put the window together: they build what the views show from the state and hand it to them,
// so they are the one place that knows both. A new file there is not one of them until it is named here.
val WINDOW_FILES = setOf("Main", "AppWindow", "WindowPlace")

// The site is a page drawn with Compose, with no state of the app behind it.
const val SITE_MODULE = "site"

/** Whether the file [fileName] (without `.kt`) of [packageName] in [module] is of the UI layer, the only one that draws: the views, the window's files, and the site. */
fun isUiLayer(packageName: String, module: String, fileName: String): Boolean =
  under(packageName, VIEW_PACKAGES) || packageName == APP_PACKAGE && fileName in WINDOW_FILES || module == SITE_MODULE

// What a view is drawn with: Compose, Compose Multiplatform's resources, and Skia under them.
val DRAWING = listOf("androidx.compose", "org.jetbrains.compose", "org.jetbrains.skia", "org.jetbrains.skiko")

// The toolkits of a window. java.awt is not the views' alone: the key codes the routers read are its, so it is not part of DRAWING.
val UI_TOOLKITS = DRAWING + listOf("java.awt", "javax.swing", "com.apple.eawt", "sun.awt", "sun.lwawt")

/**
 * Whether an import of the state brings a view or what one is drawn with: App state is independent of UI (AGENTS.md, Boundaries),
 * so that sidebars and other chrome subscribe to state and run commands, never the other way.
 * What the window's files declare counts as the views': they are where the state is turned into what is shown.
 */
fun isOfUi(import: String): Boolean = under(import, VIEW_PACKAGES + UI_TOOLKITS) || import.substringBeforeLast('.') == APP_PACKAGE

// The other way, a view knows the state's words, such as `Command` and `TabId`, but neither the whole state nor the store:
// it is given the values it shows and a function that runs a command (AGENTS.md, Boundaries: chrome only subscribes to state and runs commands).
// ComposableParameterType holds a composable's parameters to this; here it holds for every file of the views, a painter or a cache included.
val STORE = listOf("$STATE_PACKAGE.AppState", "$STATE_PACKAGE.AppStore")

/** Whether an import brings the whole state or the store, by name, by something inside them, or with everything of the state's package. */
fun isOfStore(import: String, wildcard: Boolean): Boolean = under(import, STORE) || wildcard && import == STATE_PACKAGE

// State and logic live in commonMain, which the macosArm64 target compiles, so that a JVM API there fails to build (AGENTS.md, Stack).
// The same holds for what a composable is given to show: plain data classes in commonMain (docs/development/ui.md), which are named `...Model`.
// The name is how such a class says what it is, so the rule reads only the modules that have views: elsewhere a model is something else, such as an agent's.
const val COMMON_MAIN = "commonMain"
const val MODEL_SUFFIX = "Model"
val MODULES_WITH_VIEWS = setOf("app", "ui-core", "lens/runtime")

// The platform module depends on neither the UI toolkit nor Nikol's own rules (docs/development/modules.md, platform); the second is what checkModules holds it to.
const val PLATFORM_MODULE = "platform"

// A composable given all of AppState runs again on every change of it, several times a second while agents work (AGENTS.md).
// Also collections that change in place: build-logic/compose-stability.conf declares collections stable, so Compose would treat a changed one as the same value and skip.
private const val READ_ONLY = "pass a read-only copy; Compose takes a collection as unchanged while it is the same instance."

val COMPOSABLE_PARAMETER_TYPES = mapOf(
  "io.github.mataku.nikol.app.state.AppState" to "pass the values it shows instead, built from AppState outside the composable.",
  "kotlin.collections.MutableList" to READ_ONLY,
  "kotlin.collections.MutableSet" to READ_ONLY,
  "kotlin.collections.MutableMap" to READ_ONLY,
  "kotlin.collections.MutableCollection" to READ_ONLY,
  // Kotlin's own names for the java.util collections, which is what a file that imports neither writes; Konsist does not follow these aliases.
  "kotlin.collections.ArrayList" to READ_ONLY,
  "kotlin.collections.HashMap" to READ_ONLY,
  "kotlin.collections.HashSet" to READ_ONLY,
  "kotlin.collections.LinkedHashMap" to READ_ONLY,
  "kotlin.collections.LinkedHashSet" to READ_ONLY,
  "java.util.ArrayList" to READ_ONLY,
  "java.util.HashMap" to READ_ONLY,
  "java.util.HashSet" to READ_ONLY,
  "java.util.LinkedHashMap" to READ_ONLY,
  "java.util.LinkedHashSet" to READ_ONLY,
)
