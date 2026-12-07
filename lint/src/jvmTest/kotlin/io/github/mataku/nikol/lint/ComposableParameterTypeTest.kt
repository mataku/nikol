package io.github.mataku.nikol.lint

import dev.detekt.api.Finding
import dev.detekt.test.TestConfig
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ComposableParameterTypeTest {
  private val env = createEnvironment()
  private val rule = ComposableParameterType(
    TestConfig(
      "types" to listOf(
        mapOf("value" to "app.state.AppState", "reason" to "pass the values it shows instead."),
        mapOf("value" to "kotlin.collections.MutableList", "reason" to "pass a read-only list."),
        mapOf("value" to "java.util.ArrayList", "reason" to "pass a read-only list."),
      ),
    ),
  )
  private val runtime = """
    package androidx.compose.runtime
    annotation class Composable
    interface State<T> { val value: T }
  """.trimIndent()
  private val state = """
    package app.state
    class AppState
    class Theme
  """.trimIndent()

  private fun lint(code: String): List<Finding> = rule.lintWithContext(env, "import androidx.compose.runtime.*\nimport app.state.*\n$code", runtime, state)

  @Test
  fun `reports a composable that takes the type`() {
    val findings = lint("@Composable fun View(state: AppState, theme: Theme) {}")
    assertEquals(1, findings.size)
    assertTrue("`View` takes `app.state.AppState`: pass the values it shows instead." in findings.single().message)
  }

  @Test
  fun `reports a nullable parameter, a receiver and a type argument`() {
    assertEquals(1, lint("@Composable fun View(state: AppState?) {}").size)
    assertEquals(1, lint("@Composable fun AppState.View() {}").size)
    assertEquals(1, lint("@Composable fun View(state: State<AppState>) {}").size)
    assertEquals(1, lint("@Composable fun View(states: List<AppState>) {}").size)
  }

  @Test
  fun `reports a collection that changes in place and passes a read-only one`() {
    assertEquals(1, lint("@Composable fun View(items: MutableList<Theme>) {}").size)
    assertEquals(1, lint("@Composable fun View(items: ArrayList<Theme>) {}").size)
    assertEquals(1, lint("@Composable fun View(items: java.util.ArrayList<Theme>) {}").size)
    assertEquals(0, lint("@Composable fun View(items: List<Theme>) {}").size)
  }

  @Test
  fun `passes a lambda that reads the value later`() {
    assertEquals(0, lint("@Composable fun View(state: () -> AppState, onChange: (AppState) -> Unit) {}").size)
  }

  @Test
  fun `passes a function that is not a composable`() {
    assertEquals(0, lint("fun model(state: AppState): Theme = Theme()").size)
  }

  @Test
  fun `passes a composable that takes other values`() {
    assertEquals(0, lint("@Composable fun View(theme: Theme) {}").size)
  }

  @Test
  fun `reports a type that does not resolve when its name matches`() {
    val findings = rule.lintWithContext(env, "import androidx.compose.runtime.Composable\n@Composable fun View(state: AppState) {}", runtime)
    assertEquals(1, findings.size)
  }

  @Test
  fun `reports nothing without types`() {
    val none = ComposableParameterType(TestConfig())
    assertEquals(0, none.lintWithContext(env, "import androidx.compose.runtime.Composable\nimport app.state.AppState\n@Composable fun View(state: AppState) {}", runtime, state).size)
  }
}
