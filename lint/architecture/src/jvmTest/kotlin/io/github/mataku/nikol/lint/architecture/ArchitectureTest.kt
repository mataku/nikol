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
  "cli/src/macosArm64Main/kotlin/io/github/mataku/nikol/cli/Main.kt",
  "site/src/wasmJsMain/kotlin/io/github/mataku/nikol/site/catalog/Main.kt",
)

/**
 * Holds the code of every module to the rules about how its declarations are laid out: what Konsist reads from a file's
 * package, its imports and the signatures of its functions, without compiling. The rules about what the code inside a function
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
    assertEquals(emptySet(), sourceSets.filter { "test" in it.lowercase() && !it.endsWith("Test") && it != "test" }.toSet())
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
  fun `a composable takes the values it shows`() {
    val types = COMPOSABLE_PARAMETER_TYPES.keys
    val composables = production.functions().filter { it.hasAnnotationWithName("Composable") }
    assertTrue(composables.isNotEmpty())
    composables.assertFalse(testName = "ComposableParameterType") { function ->
      forbiddenParameterTypes(function, types).onEach { addFailureReason("`${function.name}` takes `$it`: ${COMPOSABLE_PARAMETER_TYPES[it]}") }.isNotEmpty()
    }
  }
}
