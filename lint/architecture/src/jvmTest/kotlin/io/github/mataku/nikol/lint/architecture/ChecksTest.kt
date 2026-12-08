package io.github.mataku.nikol.lint.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.container.KoScope
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.core.exception.KoAssertionFailedException
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ChecksTest {
  private val types = setOf("app.state.AppState", "kotlin.collections.MutableList", "kotlin.collections.ArrayList", "java.util.ArrayList")
  private val runtime = "Runtime.kt" to """
    package androidx.compose.runtime
    annotation class Composable
    interface State<T> { val value: T }
  """
  private val state = "State.kt" to """
    package app.state
    class AppState
    class Theme
  """
  private val folders = mutableListOf<Path>()

  @AfterTest
  fun deleteFolders() = folders.forEach { it.toFile().deleteRecursively() }

  // Konsist reads files, so the code of a test is written to a folder of its own.
  private fun scope(vararg files: Pair<String, String>): KoScope {
    val folder = createTempDirectory("architecture").also { folders.add(it) }
    files.forEach { (name, code) -> folder.resolve(name).writeText(code.trimIndent()) }
    return Konsist.scopeFromExternalDirectory(folder.toString())
  }

  private fun composables(code: String) = scope(runtime, state, "View.kt" to code).functions().filter { it.hasAnnotationWithName("Composable") }

  private fun taken(code: String): List<String> =
    composables("package app.ui\nimport androidx.compose.runtime.*\nimport app.state.*\n$code").flatMap { forbiddenParameterTypes(it, types) }

  @Test
  fun `a module's package is its path under the base package`() {
    assertEquals("io.github.mataku.nikol.app", modulePackage("app"))
    assertEquals("io.github.mataku.nikol.lens.core", modulePackage("lens/core"))
    assertEquals("io.github.mataku.nikol.settings.core", modulePackage("settings-core"))
  }

  @Test
  fun `reports a composable that takes the type`() {
    assertEquals(listOf("app.state.AppState"), taken("@Composable fun View(state: AppState, theme: Theme) {}"))
  }

  @Test
  fun `reports a nullable parameter, a receiver and a type argument`() {
    assertEquals(1, taken("@Composable fun View(state: AppState?) {}").size)
    assertEquals(1, taken("@Composable fun AppState.View() {}").size)
    assertEquals(1, taken("@Composable fun View(state: State<AppState>) {}").size)
    assertEquals(1, taken("@Composable fun View(states: List<AppState>) {}").size)
  }

  @Test
  fun `reports a type by its full name when its import names it`() {
    val code = "package app.ui\nimport androidx.compose.runtime.Composable\nimport app.state.AppState\n@Composable fun View(state: AppState) {}"
    assertEquals(listOf("app.state.AppState"), composables(code).flatMap { forbiddenParameterTypes(it, types) })
  }

  // Files outside the project are read one by one, so the alias is in the composable's file here; in the project, one from another file resolves too.
  @Test
  fun `reports the type behind a type alias`() {
    val code = "package app.ui\nimport androidx.compose.runtime.Composable\nimport app.state.AppState\ntypealias Everything = AppState\n@Composable fun View(state: Everything) {}"
    assertEquals(listOf("app.state.AppState"), composables(code).flatMap { forbiddenParameterTypes(it, types) })
  }

  @Test
  fun `reports a collection that changes in place and passes a read-only one`() {
    assertEquals(1, taken("@Composable fun View(items: MutableList<Theme>) {}").size)
    assertEquals(1, taken("@Composable fun View(items: ArrayList<Theme>) {}").size)
    assertEquals(1, taken("@Composable fun View(items: java.util.ArrayList<Theme>) {}").size)
    assertEquals(0, taken("@Composable fun View(items: List<Theme>) {}").size)
  }

  @Test
  fun `passes a lambda that reads the value later, a function that is no composable, and other values`() {
    assertEquals(0, taken("@Composable fun View(state: () -> AppState, onChange: (AppState) -> Unit) {}").size)
    assertEquals(0, taken("fun model(state: AppState): Theme = Theme()").size)
    assertEquals(0, taken("@Composable fun View(theme: Theme) {}").size)
  }

  @Test
  fun `the assertion fails on a composable that takes the type and leaves a suppressed one alone`() {
    val head = "package app.ui\nimport androidx.compose.runtime.Composable\nimport app.state.AppState\n"
    assertFailsWith<KoAssertionFailedException> {
      composables("$head@Composable fun View(state: AppState) {}").assertFalse(testName = "ComposableParameterType") { forbiddenParameterTypes(it, types).isNotEmpty() }
    }
    composables("$head@Suppress(\"ComposableParameterType\")\n@Composable fun View(state: AppState) {}")
      .assertFalse(testName = "ComposableParameterType") { forbiddenParameterTypes(it, types).isNotEmpty() }
  }
}
