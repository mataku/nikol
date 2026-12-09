package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import org.jetbrains.kotlin.psi.KtLiteralStringTemplateEntry
import org.jetbrains.kotlin.psi.KtStringTemplateExpression

// The rule names the property it looks for, which is not a read of it.
@Suppress("PlatformApi")
private const val OS_NAME = "os.name"

/**
 * Reports what reaches the OS outside the platform code: running a command, `java.awt.Desktop`, loading a system library, and
 * the name of the property `os.name`, which is read to choose by OS. How a use is found is in [ForbiddenReferences].
 */
class PlatformApi(config: Config) : ForbiddenReferences(config, "Reach the OS through the platform code instead.") {
  // The name is reported wherever it is a whole string, not only as the argument of `getProperty`: it may be kept in a constant
  // or looked up in `System.getProperties()`, and nothing but choosing by OS has a use for it.
  override fun visitStringTemplateExpression(expression: KtStringTemplateExpression) {
    super.visitStringTemplateExpression(expression)
    val entry = expression.entries.singleOrNull() as? KtLiteralStringTemplateEntry ?: return
    if (entry.text != OS_NAME) return
    report(Finding(Entity.from(expression), "`$OS_NAME` is read to choose by OS: choose in the platform code instead."))
  }
}
