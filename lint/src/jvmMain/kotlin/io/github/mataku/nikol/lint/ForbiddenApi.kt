package io.github.mataku.nikol.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.detekt.api.config
import dev.detekt.api.valuesWithReason
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.idea.references.mainReference
import org.jetbrains.kotlin.psi.KtImportDirective
import org.jetbrains.kotlin.psi.KtOperationReferenceExpression
import org.jetbrains.kotlin.psi.KtPackageDirective
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType

/**
 * Reports every reference that resolves to a forbidden class or function, whether it is imported, written with its full name,
 * or reached through a value whose type is never written. ForbiddenImport sees only imports and ForbiddenMethodCall only calls.
 *
 * A pattern names a class or a function by its full name. `*` stands for any part of one name segment and `**` for any
 * number of segments, so `javax.swing.J*` is every Swing class starting with J and `androidx.compose.material.**` all of Material.
 * A member matches when its class does. A reference that does not resolve is reported when its name matches the last
 * segment of a pattern, so that a broken classpath fails the check instead of passing it with nothing resolved.
 * A use that must stay, such as the JFrame under a Compose window, takes `@Suppress("ForbiddenApi")` at that place.
 */
class ForbiddenApi(config: Config) : ForbiddenReferences(config, "Use Nikol's own component for this instead of the toolkit's.")

abstract class ForbiddenReferences(config: Config, description: String) :
  Rule(config, description),
  RequiresAnalysisApi {

  private val forbidden: List<Forbidden> by config(valuesWithReason()) { list ->
    list.map { Forbidden(patternRegex(it.value), lastSegmentRegex(it.value), it.value, it.reason) }
  }

  override fun visitSimpleNameExpression(expression: KtSimpleNameExpression) {
    super.visitSimpleNameExpression(expression)
    if (forbidden.isEmpty()) return
    if (expression is KtOperationReferenceExpression) return
    if (expression.getStrictParentOfType<KtImportDirective>() != null) return
    if (expression.getStrictParentOfType<KtPackageDirective>() != null) return
    val symbol = analyze(expression) { expression.mainReference.resolveToSymbol() }
    val message = if (symbol == null) {
      val name = expression.getReferencedName()
      val match = forbidden.firstOrNull { it.lastSegment?.matches(name) == true } ?: return
      "`$name` could not be resolved and may be `${match.pattern}`" + match.reason.suffix()
    } else {
      val names = namesOf(symbol)
      val match = forbidden.firstOrNull { rule -> names.any(rule.regex::matches) } ?: return
      "`${names.first()}` is forbidden by `${match.pattern}`" + match.reason.suffix()
    }
    report(Finding(Entity.from(expression), message))
  }

  private class Forbidden(val regex: Regex, val lastSegment: Regex?, val pattern: String, val reason: String?)
}

private fun String?.suffix() = if (this == null) "" else ": $this"

// The symbol's own full name first, then the classes it belongs to.
internal fun namesOf(symbol: KaSymbol?): List<String> = when (symbol) {
  is KaConstructorSymbol -> listOfNotNull(symbol.containingClassId?.asSingleFqName()?.asString())
  is KaCallableSymbol -> {
    val id = symbol.callableId ?: return emptyList()
    listOfNotNull(id.asSingleFqName().asString(), id.classId?.asSingleFqName()?.asString())
  }
  is KaClassLikeSymbol -> {
    val id = symbol.classId ?: return emptyList()
    generateSequence(id) { it.outerClassId }.map { it.asSingleFqName().asString() }.toList()
  }
  else -> emptyList()
}

// `**` can stand for any name, so a pattern ending in it says nothing about an unresolved one.
internal fun lastSegmentRegex(pattern: String): Regex? {
  val last = pattern.substringAfterLast('.')
  return if ("**" in last) null else patternRegex(last)
}

internal fun patternRegex(pattern: String): Regex = Regex(
  pattern.split("**").joinToString(".*") { part ->
    part.split("*").joinToString("[^.]*") { Regex.escape(it) }
  },
)
