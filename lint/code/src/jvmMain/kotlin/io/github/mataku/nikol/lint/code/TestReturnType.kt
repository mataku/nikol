package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType

/**
 * Reports a `@Test` function that returns a value, or may: JUnit 5 leaves such a function out of the run without a word.
 *
 * The type of a body written after `=` is not resolved, so it is told by the call the body is: one of `unitCalls`, or a function of the
 * same file that returns nothing, found by its name. Any other body needs `: Unit` written, with which the compiler rejects a value.
 * A `suspend` function returns a value on the JVM whatever type it declares.
 */
class TestReturnType(config: Config) : Rule(config, "Declare a test's return type as Unit: JUnit 5 does not run a test that returns a value.") {
  private val unitCalls: List<String> by config(emptyList())
  private var declared = emptyMap<String?, List<KtNamedFunction>>()

  override fun visitKtFile(file: KtFile) {
    declared = file.collectDescendantsOfType<KtNamedFunction>().groupBy { it.name }
    super.visitKtFile(file)
  }

  override fun visitNamedFunction(function: KtNamedFunction) {
    super.visitNamedFunction(function)
    if (function.annotationEntries.none { it.shortName?.asString() == "Test" }) return
    val problem = when {
      function.hasModifier(KtTokens.SUSPEND_KEYWORD) -> "is a suspend function, which returns a value on the JVM, and JUnit 5 does not run such a test: drop `suspend` and put the body in runBlocking, with `: Unit` before it."
      !returnsNothing(function, emptySet()) -> "may return a value, and JUnit 5 does not run such a test: write `: Unit` before its body, or give it a body in braces."
      else -> return
    }
    report(Finding(Entity.atName(function), "`${function.name}` $problem"))
  }

  private fun returnsNothing(function: KtNamedFunction, callers: Set<KtNamedFunction>): Boolean {
    function.typeReference?.let { return it.text in UNIT_TYPES }
    if (function.hasBlockBody()) return true
    val callee = (function.bodyExpression as? KtCallExpression)?.calleeExpression as? KtSimpleNameExpression ?: return false
    val name = callee.getReferencedName()
    val own = declared[name] ?: return name in unitCalls
    return own.all { it !in callers && returnsNothing(it, callers + function) }
  }

  private companion object {
    // TestResult is what runTest returns, which is Unit on the JVM.
    val UNIT_TYPES = setOf("Unit", "kotlin.Unit", "TestResult")
  }
}
