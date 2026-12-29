package io.github.mataku.nikol.lint.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// build-logic is a build of its own, whose files are Gradle plugins named by their ids rather than by a package.
private val NOT_MODULES = setOf("build-logic")

// One file of each kind of main source set, the Kotlin/Native and the browser's included.
private val KNOWN_FILES = listOf(
  "app/src/commonMain/kotlin/io/github/mataku/nikol/app/state/AppState.kt",
  "app/src/jvmMain/kotlin/io/github/mataku/nikol/app/Main.kt",
  "ui-core/src/composeMain/kotlin/io/github/mataku/nikol/ui/core/Spacing.kt",
  "cli/src/nativeMain/kotlin/io/github/mataku/nikol/cli/Main.kt",
  "cli/src/macosArm64Main/kotlin/io/github/mataku/nikol/cli/MacSocket.kt",
  "cli/src/linuxX64Main/kotlin/io/github/mataku/nikol/cli/LinuxSocket.kt",
  "site/src/wasmJsMain/kotlin/io/github/mataku/nikol/site/catalog/Main.kt",
)

/**
 * Holds the code of every module to the rules about how its declarations are laid out: what Konsist reads from a file's
 * package, its source set, its imports and the signatures of its functions, without compiling. A rule about which part may
 * know which is told by the imports, which `WildcardImport` keeps saying what they bring. Such a rule does not see a name
 * written in full where it is used, nor a member of a value that another part hands over: those are inside functions, which
 * Konsist gives only as text, and are left to review. The rules about what the code inside a function
 * does are detekt's, in lint:code.
 * The names passed as `testName` are what `@Suppress` takes at a declaration that must stay as it is, with the reason beside it.
 * The tests' own code is held only to its package.
 */
class ArchitectureTest {
  private val production = Konsist.scopeFromProduction()

  // Konsist takes a source set for the tests' when its name holds "test", and a rule passes on no declarations at all,
  // so a main source set named so, or a scope that came out empty, would turn the rules below off without a failure.
  @Test
  fun `the rules read every main source set`() {
    val paths = production.files.map { it.path.replace('\\', '/') }
    assertEquals(emptyList(), KNOWN_FILES.filter { known -> paths.none { it.endsWith("/$known") } })
    val sourceSets = Konsist.scopeFromProject().files.map { it.sourceSetName }.toSet()
    assertEquals(emptySet(), sourceSets.filter { "test" in it.lowercase() && !it.endsWith("Test") && it != "test" && !it.endsWith("TestFixtures") }.toSet())
  }

  // A module's packages start with its path, so that a package tells which module holds the code (docs/development/modules.md, Names).
  @Test
  fun `a file's package starts with its module's path`() {
    Konsist.scopeFromProject().files.filter { it.moduleName !in NOT_MODULES }.assertTrue(strict = true, testName = "ModulePackage") { file ->
      val expected = modulePackage(file.moduleName)
      val actual = file.packagee?.name.orEmpty()
      (actual == expected || actual.startsWith("$expected.")).also {
        if (!it) addFailureReason("The package `$actual` is outside `$expected`, the package of the module ${file.moduleName}.")
      }
    }
  }

  // detekt's rules about what a part of the code may use (ForbiddenApi, PlatformApi) tell a name by the import that brings it,
  // and a wildcard does not say which names it brings.
  @Test
  fun `an import names what it brings`() {
    production.imports.assertFalse(testName = "WildcardImport") { import ->
      import.isWildcard.also { if (it) addFailureReason("Import each name: the rules about what a part of the code may use read the imports.") }
    }
  }

  @Test
  fun `the state knows nothing of the UI`() {
    val state = production.files.filter { under(it.packagee?.name.orEmpty(), listOf(STATE_PACKAGE)) }
    assertTrue(state.isNotEmpty())
    state.flatMap { it.imports }.assertFalse(testName = "StateIndependentOfUi") { import ->
      isOfUi(import.name).also {
        if (it) addFailureReason("The state is independent of the UI: a view subscribes to the state and runs commands. What a view needs to show is built from the state outside both, as app.chrome's models are.")
      }
    }
  }

  @Test
  fun `the views know neither the whole state nor the store`() {
    // The rule names the two classes, so it would hold nothing once one of them is renamed or moved.
    val declared = production.classes().mapNotNull { it.fullyQualifiedName }.toSet()
    assertEquals(emptyList(), STORE.filter { it !in declared })
    val views = production.files.filter { under(it.packagee?.name.orEmpty(), VIEW_PACKAGES) }
    assertTrue(views.isNotEmpty())
    views.flatMap { it.imports }.assertFalse(testName = "UiWithoutStore") { import ->
      isOfStore(import.name, import.isWildcard).also {
        if (it) addFailureReason("A view takes the values it shows and a function that runs a command: build what it shows from the state where the window is put together.")
      }
    }
  }

  @Test
  fun `the state is in commonMain`() {
    production.files.filter { under(it.packagee?.name.orEmpty(), listOf(STATE_PACKAGE)) }.assertTrue(strict = true, testName = "StateInCommonMain") { file ->
      (file.sourceSetName == COMMON_MAIN).also {
        if (!it) addFailureReason("The state and its rules live in $COMMON_MAIN, which is also compiled for Kotlin/Native: put what needs the JVM behind an interface the state is given.")
      }
    }
  }

  @Test
  fun `what a composable is given to show is in commonMain`() {
    val models = production.classesAndInterfacesAndObjects(includeLocal = false).filter { it.name.endsWith(MODEL_SUFFIX) && it.moduleName in MODULES_WITH_VIEWS }
    models.assertTrue(strict = true, testName = "ModelInCommonMain") { model ->
      (model.containingFile.sourceSetName == COMMON_MAIN).also {
        if (!it) {
          addFailureReason(
            "`${model.name}` is named as what a view shows, which is a plain data class in $COMMON_MAIN, built from the state outside the view. " +
              "If it is something else, name it otherwise, or keep the name with @Suppress(\"ModelInCommonMain\") and the reason.",
          )
        }
      }
    }
  }

  @Test
  fun `only the UI layer draws`() {
    val outside = production.files.filterNot { isUiLayer(it.packagee?.name.orEmpty(), it.moduleName, it.name) }
    assertTrue(outside.isNotEmpty())
    outside.flatMap { it.imports }.assertFalse(testName = "ComposeOutsideUi") { import ->
      under(import.name, DRAWING).also {
        if (it) {
          addFailureReason(
            "Decisions and the state behind them live in plain classes outside the views: keep Compose's and Skia's types in the view, and give this class plain values. " +
              "A new package of views, or a new file that puts the window together, is named in lint/architecture's Rules.kt.",
          )
        }
      }
    }
  }

  @Test
  fun `the platform module uses no UI toolkit`() {
    val platform = production.files.filter { it.moduleName == PLATFORM_MODULE }
    assertTrue(platform.isNotEmpty())
    platform.flatMap { it.imports }.assertFalse(testName = "PlatformWithoutToolkit") { import ->
      under(import.name, UI_TOOLKITS).also {
        if (it) addFailureReason("The platform module is how every module reaches the OS, the ones without a UI included: what draws belongs to ui-core's ui/core/mac or to the app.")
      }
    }
  }

  @Test
  fun `a composable takes the values it shows`() {
    val types = COMPOSABLE_PARAMETER_TYPES.keys
    val composables = production.functions().filter { it.hasAnnotationWithName("Composable") }
    assertTrue(composables.isNotEmpty())
    composables.assertFalse(testName = "ComposableParameterType") { function ->
      forbiddenParameterTypes(function, types).onEach { addFailureReason("`${function.name}` takes `$it`: ${COMPOSABLE_PARAMETER_TYPES[it]}") }.isNotEmpty()
    }
  }
}
