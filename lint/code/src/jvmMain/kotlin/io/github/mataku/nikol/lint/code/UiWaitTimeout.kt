package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType

/**
 * Reports a `waitUntil` of Compose's UI tests, or one of its relatives such as `waitUntilAtLeastOneExists`, without a `timeoutMillis`: the default is
 * one second of the wall clock, which a loaded CI machine passes while the work waited for runs on another thread.
 *
 * A description passed by position is told from a timeout only when it is written as a string: one held in a variable passes for the timeout.
 */
// Matched by name in a file that imports from the UI tests, since waitUntil is a member and never imported itself. One the file declares is another function.
class UiWaitTimeout(config: Config) : Rule(config, "Give a wait of a UI test a timeout: the default second is too short on a loaded machine.") {
  private var names = emptySet<String>()

  override fun visitKtFile(file: KtFile) {
    val tests = file.importDirectives.any { it.importedFqName?.asString().orEmpty().startsWith(UI_TESTS) }
    names = if (tests) TIMEOUT_POSITIONS.keys - file.collectDescendantsOfType<KtNamedFunction>().mapNotNull { it.name }.toSet() else emptySet()
    super.visitKtFile(file)
  }

  override fun visitCallExpression(expression: KtCallExpression) {
    super.visitCallExpression(expression)
    val name = expression.calleeExpression?.text ?: return
    if (name !in names || hasTimeout(name, expression.valueArguments)) return
    report(Finding(Entity.from(expression), "`$name` gives up after one second here: pass timeoutMillis = 10_000, which a passing test does not wait out."))
  }

  private fun hasTimeout(name: String, arguments: List<KtValueArgument>): Boolean {
    if (arguments.any { it.getArgumentName()?.asName?.asString() == "timeoutMillis" }) return true
    // waitUntil may take a description before the timeout, and its condition is a lambda.
    val values = arguments.filter { it.getArgumentName() == null }.map { it.getArgumentExpression() }.filter { it !is KtLambdaExpression && it !is KtStringTemplateExpression }
    return values.size > TIMEOUT_POSITIONS.getValue(name)
  }

  private companion object {
    const val UI_TESTS = "androidx.compose.ui.test"

    // How many arguments come before the timeout.
    val TIMEOUT_POSITIONS = mapOf(
      "waitUntil" to 0,
      "waitUntilNodeCount" to 2,
      "waitUntilAtLeastOneExists" to 1,
      "waitUntilExactlyOneExists" to 1,
      "waitUntilDoesNotExist" to 1,
    )
  }
}
