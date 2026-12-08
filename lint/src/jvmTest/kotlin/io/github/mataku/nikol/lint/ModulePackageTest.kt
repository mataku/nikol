package io.github.mataku.nikol.lint

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals

class ModulePackageTest {
  private fun lines(module: String, code: String, packages: List<String> = emptyList()) =
    ModulePackage(TestConfig("module" to module, "basePackage" to "io.github.mataku.nikol", "packages" to packages))
      .lint(code)
      .map { it.entity.location.source.line }

  @Test
  fun `takes the package from the module's path, with colons and dashes as dots`() {
    assertEquals(emptyList(), lines(":lens:core", "package io.github.mataku.nikol.lens.core\nclass A"))
    assertEquals(emptyList(), lines(":settings-core", "package io.github.mataku.nikol.settings.core\nclass A"))
    assertEquals(emptyList(), lines(":app", "package io.github.mataku.nikol.app\nclass A"))
  }

  @Test
  fun `allows packages below the module's own`() {
    assertEquals(emptyList(), lines(":ui-core", "package io.github.mataku.nikol.ui.core.mac\nclass A"))
  }

  @Test
  fun `reports a package outside the module's own`() {
    assertEquals(listOf(1), lines(":lens:core", "package io.github.mataku.nikol.settings\nclass A"))
    assertEquals(listOf(1), lines(":lens:core", "package io.github.mataku.nikol.lens\nclass A"))
    assertEquals(listOf(1), lines(":lens:core", "package io.github.mataku.nikol.lens.coreish\nclass A"))
  }

  @Test
  fun `reports a file without a package`() {
    assertEquals(listOf(1), lines(":cli", "class A"))
  }

  @Test
  fun `takes a module's package from the list when its path is not a package name`() {
    val packages = listOf(":os-bridge=osbridge")
    assertEquals(emptyList(), lines(":os-bridge", "package io.github.mataku.nikol.osbridge.process\nclass A", packages))
    assertEquals(listOf(1), lines(":os-bridge", "package io.github.mataku.nikol.os.bridge\nclass A", packages))
  }

  @Test
  fun `checks nothing without a module`() {
    assertEquals(emptyList(), lines("", "package anything\nclass A"))
  }
}
