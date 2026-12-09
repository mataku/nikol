package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtConstantExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtPrefixExpression
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType

/**
 * Reports a size written as a number of dp, such as `padding(6.dp)`, in a call that lays out space or rounds corners.
 * Paddings and gaps come from `Spacing` and corners from `Corners` in `ui/Spacing.kt`, so that Nikol keeps one grid and one set of corners.
 * `0.dp` is not reported. A size that must differ, such as a hairline inset, takes `@Suppress("SpacingLiteral")` with the reason beside it.
 */
// Matched by name rather than resolved: the calls' names are Compose's own and rarely reused, and the rule then also runs where types do not resolve.
class SpacingLiteral(config: Config) : Rule(config, "Take spacing from Spacing and corners from Corners instead of writing a number of dp.") {
  private val calls: List<String> by config(emptyList())

  override fun visitCallExpression(expression: KtCallExpression) {
    super.visitCallExpression(expression)
    val name = expression.calleeExpression?.text ?: return
    if (name !in calls) return
    expression.valueArguments.mapNotNull { it.getArgumentExpression() }
      .flatMap { argument -> argument.collectDescendantsOfType<KtDotQualifiedExpression>() + listOfNotNull(argument as? KtDotQualifiedExpression) }
      .distinct()
      .filter { it.selectorExpression?.text == "dp" && it.receiverExpression.isNonZeroNumber() }
      .forEach { literal ->
        val from = if (name.endsWith("CornerShape")) "Corners" else "Spacing"
        report(Finding(Entity.from(literal), "`${literal.text}` in `$name`: take it from $from in ui/Spacing.kt."))
      }
  }

  private fun org.jetbrains.kotlin.psi.KtExpression.isNonZeroNumber(): Boolean {
    val number = (this as? KtPrefixExpression)?.baseExpression ?: this
    if (number !is KtConstantExpression) return false
    return number.text.replace("_", "").removeSuffix("f").removeSuffix("F").toDoubleOrNull()?.let { it != 0.0 } ?: false
  }
}
