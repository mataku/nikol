package io.github.mataku.nikol.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import org.jetbrains.kotlin.psi.KtFile

/**
 * Reports a file whose package does not start with its module's package: the base package followed by the module's Gradle path,
 * with `:` and `-` read as `.`, so that `:lens:core` holds `io.github.mataku.nikol.lens.core` and `:settings-core` `...settings.core`.
 * `packages` names the module's package instead where its path does not read as one, such as `:2d-view=view2d`.
 * The module comes from `module`, which the nikol.lint plugin in build-logic writes for each module's detekt tasks.
 */
// The module is passed in rather than read from the file's path: a path does not say where the repository's root is,
// so `lens/core/src` could be the module `:core` in a folder `lens` as well as `:lens:core`.
class ModulePackage(config: Config) : Rule(config, "Put the code in a package that starts with its module's path.") {
  private val module: String by config("")
  private val basePackage: String by config("io.github.mataku.nikol")
  private val packages: List<String> by config(emptyList())

  override fun visitKtFile(file: KtFile) {
    super.visitKtFile(file)
    if (module.isEmpty()) return
    val expected = "$basePackage.${modulePackage()}"
    val actual = file.packageFqName.asString()
    if (actual == expected || actual.startsWith("$expected.")) return
    val entity = file.packageDirective?.takeIf { it.text.isNotEmpty() }?.let(Entity::from) ?: Entity.from(file)
    report(Finding(entity, "The package `$actual` is outside `$expected`, the package of the module $module."))
  }

  private fun modulePackage(): String =
    packages.firstNotNullOfOrNull { entry -> entry.split('=', limit = 2).takeIf { it.size == 2 && it[0] == module }?.get(1) }
      ?: module.trimStart(':').replace(':', '.').replace('-', '.')
}
