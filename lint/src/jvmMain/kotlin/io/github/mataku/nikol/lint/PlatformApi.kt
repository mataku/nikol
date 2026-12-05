package io.github.mataku.nikol.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.idea.references.mainReference
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtLiteralStringTemplateEntry
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.KtStringTemplateExpression

private const val GET_PROPERTY = "java.lang.System.getProperty"
private const val OS_NAME = "os.name"

class PlatformApi(config: Config) : ForbiddenReferences(config, "Reach the OS through the platform code instead.") {
  override fun visitCallExpression(expression: KtCallExpression) {
    super.visitCallExpression(expression)
    val callee = expression.calleeExpression as? KtSimpleNameExpression ?: return
    if (callee.getReferencedName() != "getProperty") return
    val key = expression.valueArguments.firstOrNull()?.getArgumentExpression() as? KtStringTemplateExpression ?: return
    val entry = key.entries.singleOrNull() as? KtLiteralStringTemplateEntry ?: return
    if (entry.text != OS_NAME) return
    val symbol = analyze(callee) { callee.mainReference.resolveToSymbol() }
    // Unresolved, it is reported as ForbiddenApi reports a name it cannot resolve, so that a broken classpath does not pass.
    if (symbol != null && namesOf(symbol).firstOrNull() != GET_PROPERTY) return
    report(Finding(Entity.from(expression), "Reading `$OS_NAME` chooses by OS: choose in the platform code instead."))
  }
}
