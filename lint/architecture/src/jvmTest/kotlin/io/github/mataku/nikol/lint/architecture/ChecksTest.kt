package io.github.mataku.nikol.lint.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.container.KoScope
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.core.exception.KoAssertionFailedException
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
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
  fun deleteFolders() = folders.forEach { it.deleteRecursively() }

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
  fun `a name is under a package when it is the package or inside it`() {
    val packages = listOf("androidx.compose", "java.awt")
    assertEquals(true, under("androidx.compose.runtime.Composable", packages))
    assertEquals(true, under("java.awt", packages))
    assertEquals(false, under("androidx.composex.Thing", packages))
    assertEquals(false, under("java.awtx", packages))
    assertEquals(false, under("kotlin.collections.List", packages))
  }

  @Test
  fun `the UI layer is the views' packages, the files that put the window together and the site`() {
    assertEquals(true, isUiLayer("io.github.mataku.nikol.app.ui", "app", "TabBar"))
    assertEquals(true, isUiLayer("io.github.mataku.nikol.app.ui.mac", "app", "QuitMenu"))
    assertEquals(true, isUiLayer("io.github.mataku.nikol.ui.core.mac", "ui-core", "Alerts"))
    assertEquals(true, isUiLayer("io.github.mataku.nikol.lens.runtime.ui", "lens/runtime", "NodeView"))
    assertEquals(true, isUiLayer("io.github.mataku.nikol.app", "app", "AppWindow"))
    assertEquals(true, isUiLayer("io.github.mataku.nikol.site.catalog", "site", "Catalog"))
    assertEquals(false, isUiLayer("io.github.mataku.nikol.app", "app", "NewThing"))
    assertEquals(false, isUiLayer("io.github.mataku.nikol.app.input", "app", "KeyRouter"))
    assertEquals(false, isUiLayer("io.github.mataku.nikol.app.input.ui", "app", "Holder"))
    assertEquals(false, isUiLayer("io.github.mataku.nikol.app.state", "app", "AppState"))
    assertEquals(false, isUiLayer("io.github.mataku.nikol.app.build", "app", "AppWindow"))
    assertEquals(false, isUiLayer("io.github.mataku.nikol.lens.runtime", "lens/runtime", "LensRuntime"))
  }

  @Test
  fun `an import of the state is of the UI when it brings a view, something of the window's files or a toolkit`() {
    assertEquals(true, isOfUi("io.github.mataku.nikol.app.ui.TabBar"))
    assertEquals(true, isOfUi("io.github.mataku.nikol.lens.runtime.ui.NodeView"))
    assertEquals(true, isOfUi("io.github.mataku.nikol.app.AppWindow"))
    assertEquals(true, isOfUi("androidx.compose.runtime.Composable"))
    assertEquals(true, isOfUi("org.jetbrains.skia.Paint"))
    assertEquals(true, isOfUi("java.awt.event.KeyEvent"))
    assertEquals(false, isOfUi("io.github.mataku.nikol.app.chrome.TabBarModel"))
    assertEquals(false, isOfUi("io.github.mataku.nikol.settings.core.Settings"))
    assertEquals(false, isOfUi("kotlinx.coroutines.flow.StateFlow"))
  }

  @Test
  fun `an import is of the store by its name, by something inside it, or with all of the state's package`() {
    assertEquals(true, isOfStore("io.github.mataku.nikol.app.state.AppStore", wildcard = false))
    assertEquals(true, isOfStore("io.github.mataku.nikol.app.state.AppState.Companion", wildcard = false))
    assertEquals(true, isOfStore("io.github.mataku.nikol.app.state", wildcard = true))
    assertEquals(false, isOfStore("io.github.mataku.nikol.app.state.Command", wildcard = false))
    assertEquals(false, isOfStore("io.github.mataku.nikol.app.state.AppStateful", wildcard = false))
    assertEquals(false, isOfStore("io.github.mataku.nikol.app.chrome", wildcard = true))
  }

  // An import cannot carry an annotation of its own, so a rule about imports is suppressed for the whole file.
  @Test
  fun `a rule about imports fails on the import and leaves a file that suppresses it alone`() {
    val head = "package app.input\nimport androidx.compose.ui.geometry.Offset\n"
    val failure = assertFailsWith<KoAssertionFailedException> {
      scope("Holder.kt" to "${head}val offset = Offset.Zero").imports.assertFalse(testName = "ComposeOutsideUi") { under(it.name, DRAWING) }
    }
    assertEquals(true, "Holder.kt:2" in failure.message.orEmpty(), failure.message)
    scope("Holder.kt" to "@file:Suppress(\"ComposeOutsideUi\")\n${head}val offset = Offset.Zero").imports.assertFalse(testName = "ComposeOutsideUi") { under(it.name, DRAWING) }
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
