package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtStringTemplateExpression

/**
 * Reports a `MacPushButton` whose label is one that answers a form, such as Save, Cancel or Delete, written outside `ui/core/mac`: those go
 * into `FormButtons`, which lays them out as macOS does. A trailing ellipsis is ignored, so `Delete…` counts as `Delete`.
 */
// Matched by name rather than resolved: Nikol has one MacPushButton, and the name alone also catches a call in code that does not compile yet.
class FormButtonLabel(config: Config) : Rule(config, "Put the buttons that answer a form in FormButtons instead of laying them out by hand.") {
  private val labels: List<String> by config(emptyList())

  override fun visitCallExpression(expression: KtCallExpression) {
    super.visitCallExpression(expression)
    if (expression.calleeExpression?.text != "MacPushButton") return
    val arguments = expression.valueArguments
    val argument = arguments.firstOrNull { it.getArgumentName()?.asName?.asString() == "text" }
      ?: arguments.firstOrNull { it.getArgumentName() == null }
      ?: return
    val literal = argument.getArgumentExpression() as? KtStringTemplateExpression ?: return
    if (literal.hasInterpolation()) return
    val label = literal.entries.joinToString("") { it.text }.removeSuffix("…").removeSuffix("...")
    if (label !in labels) return
    report(Finding(Entity.from(expression), "`$label` answers a form: put it in FormButtons, which places it as macOS does."))
  }
}
