package io.github.mataku.nikol.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.detekt.api.config
import dev.detekt.api.valuesWithReason
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaErrorType
import org.jetbrains.kotlin.analysis.api.types.KaFunctionType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtTypeReference

/**
 * Reports a composable whose parameter or receiver is one of [types], also inside a type argument such as `State<AppState>`.
 * Each type comes with the reason a composable should not take it, which the finding repeats.
 * A function type is not looked into: a lambda that reads the value later does not make the composable run again when it changes.
 * A composable is found by the annotation's name alone, not its resolved class, so that a broken classpath does not hide one.
 * A type that does not resolve is reported when its last name segment matches, so that a broken classpath fails the check.
 */
class ComposableParameterType(config: Config) :
  Rule(config, "A composable takes the values it shows, so that it is skipped while they stay the same."),
  RequiresAnalysisApi {

  private val types: Map<String, String?> by config(valuesWithReason()) { list -> list.associate { it.value to it.reason } }

  override fun visitNamedFunction(function: KtNamedFunction) {
    super.visitNamedFunction(function)
    if (types.isEmpty() || function.annotationEntries.none { it.shortName?.asString() == "Composable" }) return
    val found = analyze(function) {
      val references = function.valueParameters.map { it.typeReference } + function.receiverTypeReference
      references.filterNotNull().mapNotNull { reference -> forbiddenIn(reference.type, reference.text)?.let { reference to it } }
    }
    found.forEach { (reference: KtTypeReference, name: String) ->
      val reason = types[name]?.let { ": $it" } ?: ""
      report(Finding(Entity.from(reference), "`${function.name}` takes `$name`$reason"))
    }
  }

  private fun KaSession.forbiddenIn(type: KaType, writtenAs: String): String? = when (type) {
    is KaFunctionType -> null
    is KaClassType -> type.classId.asSingleFqName().asString().takeIf { it in types.keys }
      ?: type.typeArguments.firstNotNullOfOrNull { argument -> argument.type?.let { forbiddenIn(it, writtenAs) } }
    is KaErrorType -> {
      val names = NAME.findAll(writtenAs).map { it.value }.toSet()
      types.keys.firstOrNull { it.substringAfterLast('.') in names }
    }
    else -> null
  }

  private companion object {
    val NAME = Regex("[A-Za-z_][A-Za-z0-9_]*")
  }
}
