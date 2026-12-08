package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import dev.detekt.api.valuesWithReason
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtImportDirective
import org.jetbrains.kotlin.psi.KtOperationReferenceExpression
import org.jetbrains.kotlin.psi.KtPackageDirective
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.KtTypeAlias
import org.jetbrains.kotlin.psi.KtUserType
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType

/**
 * Reports where a file names a forbidden class or function. It does not resolve types, so that lint needs no compiled
 * classpath: a name is told by how the file writes it and by the file's imports.
 *
 * `forbidden` names a class or a function by its full name. `*` stands for any part of one name segment and `**` for any
 * number of segments, so `javax.swing.J*` is every Swing class starting with J and `androidx.compose.material.**` all of Material.
 *
 * A name is found when it is
 * - written in full, such as `javax.swing.JFrame()`;
 * - imported, by the name or the alias the import gives it, with what is written after it: `clickable` after an import of
 *   `androidx.compose.foundation.clickable`, and `LinkAnnotation.Url` after an import of `LinkAnnotation`;
 * - in `java.lang`, which every file imports, such as `ProcessBuilder`, unless the file declares or imports a class of that name;
 * - a member of a class the file names in one of these ways, called on a value: `browse` in a file that names
 *   `java.awt.Desktop`, and `exec` in one that names `Runtime`. The value may be held in a variable or be a lambda's receiver,
 *   so every call of that name in such a file is taken for the member; this errs towards reporting.
 *
 * `members` names functions and properties that are reported wherever they are called, whatever they are called on: a value
 * of a forbidden class can come from code that may use the class, such as a `Linker` from the platform code, and its members
 * are then written in a file that never names the class. Only names that say what they are go there, such as `defaultLookup`.
 *
 * What is not found is any other member reached through a value whose type the file never names, such as a `JFrame`'s
 * `rootPane` on a `ComposeWindow`: that takes the compiler, and with it a build of every module before lint.
 *
 * An import of a forbidden name is reported only when no use of it is found, so that `@Suppress` at the use answers for it:
 * a function such as an operator is used without its name being written. A wildcard import of a package or a class that is forbidden
 * as a whole is always reported; after any other wildcard import, the names it could bring are told where they are written.
 * A use that must stay takes `@Suppress("<the rule>")` at that place, with the reason beside it.
 */
abstract class ForbiddenReferences(config: Config, description: String) : Rule(config, description) {
  private val forbidden: List<Pattern> by config(valuesWithReason()) { list -> list.map { Pattern(it.value, it.reason) } }
  private val members: Map<String, String?> by config(valuesWithReason()) { list -> list.associate { it.value to it.reason } }

  override fun visitKtFile(file: KtFile) {
    super.visitKtFile(file)
    if (forbidden.isEmpty() && members.isEmpty()) return
    val imports = file.importDirectives.mapNotNull { directive -> directive.importedFqName?.asString()?.let { Import(it, directive.aliasName, directive.isAllUnder, directive) } }
    val scope = Scope(
      byName = imports.filter { !it.all }.groupBy { it.simpleName },
      wildcards = imports.filter { it.all && forbidden.none { pattern -> pattern.forbids(it) } },
      declared = (file.collectDescendantsOfType<KtClassOrObject>().mapNotNull { it.name } + file.collectDescendantsOfType<KtTypeAlias>().mapNotNull { it.name }).toSet(),
    )
    val written = file.collectDescendantsOfType<KtSimpleNameExpression>().mapNotNull { written(it, scope) }
    // The full names the file writes or imports, which are the classes it can be said to name; an import of a class's member,
    // such as `java.lang.Runtime.getRuntime`, names the class too.
    val named = HashSet<String>()
    imports.forEach { import -> import.name.split('.').let { names -> names.indices.forEach { named += names.take(it + 1).joinToString(".") } } }
    written.forEach { name -> name.candidates.forEach { named += it.name } }
    val used = HashSet<Import>()
    written.forEach { name -> use(name, named, used)?.let { report(Finding(Entity.from(name.expression), it)) } }
    imports.filter { it !in used }.forEach { import ->
      val pattern = forbidden.firstOrNull { it.forbids(import) } ?: return@forEach
      report(Finding(Entity.from(import.directive), "The import of `${import.name}` is forbidden by ${pattern.shown}"))
    }
  }

  // What is wrong with the name, if anything; the first pattern that matches answers for it.
  private fun use(name: Written, named: Set<String>, used: MutableSet<Import>): String? {
    forbidden.forEach { pattern ->
      val candidate = name.candidates.firstOrNull(pattern::matches)
      if (candidate != null) {
        candidate.import?.let(used::add)
        return "`${candidate.name}` is forbidden by ${pattern.shown}"
      }
    }
    if (!name.called) return null
    val last = name.chain.last()
    members[last]?.let { return "`$last` is forbidden by `$last`" + it.suffix() }
    val pattern = forbidden.firstOrNull { it.member == last && it.owner in named && (last.first().isLowerCase() || name.receiver) } ?: return null
    return "`$last` is taken for `${pattern.text}`, since the file names `${pattern.owner}`, and is forbidden by ${pattern.shown}"
  }

  // The name as the file writes it: after the names before it, as in `javax.swing.JFrame` or `Desktop.getDesktop`, or alone.
  private fun written(expression: KtSimpleNameExpression, scope: Scope): Written? {
    if (expression is KtOperationReferenceExpression) return null
    if (expression.getStrictParentOfType<KtImportDirective>() != null || expression.getStrictParentOfType<KtPackageDirective>() != null) return null
    val name = expression.getReferencedName()
    val parent = expression.parent
    val call = parent is KtCallExpression && parent.calleeExpression == expression
    val reference = parent is KtCallableReferenceExpression && parent.callableReference == expression
    val before = before(expression, if (call) parent as KtExpression else expression)
    val chain = before.names.orEmpty() + name
    return Written(expression, chain, receiver = before.something, called = call || reference || before.something, candidates = candidates(chain, name, before, scope))
  }

  // What the name is written after: the package and classes of a type, the receiver of a call or a property, or that of a reference.
  private fun before(expression: KtSimpleNameExpression, element: KtExpression): Before {
    val parent = expression.parent
    val outer = element.parent
    val receiver = when {
      parent is KtUserType -> return parent.qualifier?.let { Before(names(it)) } ?: Before.NOTHING
      outer is KtQualifiedExpression && outer.selectorExpression == element -> outer.receiverExpression
      parent is KtCallableReferenceExpression && parent.callableReference == expression -> parent.receiverExpression
      else -> null
    }
    return receiver?.let { Before(names(it)) } ?: Before.NOTHING
  }

  // The full names the written name can stand for: as it is written, through the import that gives its first name, and,
  // when no import names that, through each wildcard import and through `java.lang`, which a class the file declares itself comes before.
  private fun candidates(chain: List<String>, name: String, before: Before, scope: Scope): List<Candidate> {
    val first = chain.first()
    val rest = chain.drop(1)
    val full = chain.joinToString(".")
    val through = scope.byName[first]?.map { Candidate((listOf(it.name) + rest).joinToString("."), it, chain.size) }
      ?: (scope.wildcards.map { Candidate("${it.name}.$full", it, chain.size) } + listOfNotNull(Candidate("$DEFAULT_IMPORT$full", null, chain.size).takeIf { first !in scope.declared }))
    // A function called on a value, such as `clickable` in `modifier.clickable {}`, is imported by its own name.
    val onValue = if (!before.something || chain.size == 1) emptyList() else {
      scope.byName[name].orEmpty().map { Candidate(it.name, it, 1) } + scope.wildcards.map { Candidate("${it.name}.$name", it, 1) }
    }
    return listOf(Candidate(full, null, chain.size)) + through + onValue
  }

  // The names of an expression that is nothing but names, such as `javax.swing`; null for a call or any other value.
  private fun names(expression: KtExpression): List<String>? = when (expression) {
    is KtSimpleNameExpression -> listOf(expression.getReferencedName())
    is KtDotQualifiedExpression -> (expression.selectorExpression as? KtSimpleNameExpression)?.let { selector -> names(expression.receiverExpression)?.plus(selector.getReferencedName()) }
    else -> null
  }

  private fun names(type: KtUserType): List<String>? {
    val name = type.referencedName ?: return null
    val qualifier = type.qualifier ?: return listOf(name)
    return names(qualifier)?.plus(name)
  }

  /** What a file's names are read against, made once for the file: its imports by the name each gives, the wildcard imports that are not forbidden as a whole, and the classes it declares. */
  private class Scope(val byName: Map<String, List<Import>>, val wildcards: List<Import>, val declared: Set<String>)

  /** What stands before a name: [names] when it is nothing but names, and [something] also for a call or another value. */
  private class Before(val names: List<String>?, val something: Boolean = true) {
    companion object {
      val NOTHING = Before(emptyList(), something = false)
    }
  }

  private class Written(val expression: KtSimpleNameExpression, val chain: List<String>, val receiver: Boolean, val called: Boolean, val candidates: List<Candidate>)

  /** A full name a written name can stand for, the import it came through, and how many of its last names the file [written] there. */
  private class Candidate(val name: String, val import: Import?, val written: Int) {
    val base: Int = import?.name?.count { it == '.' }?.plus(1) ?: 0
  }

  private class Import(val name: String, val alias: String?, val all: Boolean, val directive: KtImportDirective) {
    val simpleName: String = alias ?: name.substringAfterLast('.')
  }

  private class Pattern(val text: String, reason: String?) {
    private val regex = patternRegex(text)

    // What every name the pattern matches starts with, checked first: nearly every name of a file fails here, without the regex running.
    private val start = text.substringBefore('*')
    private val segments = text.split('.')
    val shown = "`$text`" + reason.suffix()

    // For a pattern that names a member of a class, such as `java.awt.Desktop.browse`: the member and the class.
    val member: String? = segments.last().takeIf { segments.size > 2 && '*' !in text && segments[segments.size - 2].first().isUpperCase() }
    val owner: String = segments.dropLast(1).joinToString(".")

    // A name matches when it is the forbidden one. A member of it matches too when the import already names it, as `Action` does
    // after `import java.awt.Desktop.Action`: written out, as in `Desktop.Action`, the class before it is the name that is reported.
    fun matches(candidate: Candidate): Boolean {
      if (!candidate.name.startsWith(start)) return false
      val alone = candidate.written == 1
      // Under a pattern that ends in `**`, a name the file wrote before this one matched already and is the one reported.
      if (regex.matches(candidate.name)) return alone || !regex.matches(candidate.name.substringBeforeLast('.'))
      if (!alone || candidate.import == null || candidate.import.all) return false
      val names = candidate.name.split('.')
      return (1 until candidate.base).any { regex.matches(names.take(it).joinToString(".")) }
    }

    fun forbids(import: Import): Boolean {
      if (import.all) return regex.matches("${import.name}.x") || regex.matches(import.name)
      val names = import.name.split('.')
      return names.indices.any { regex.matches(names.take(it + 1).joinToString(".")) }
    }
  }

  private companion object {
    const val DEFAULT_IMPORT = "java.lang."
  }
}

private fun String?.suffix() = if (this == null) "" else ": $this"

internal fun patternRegex(pattern: String): Regex = Regex(
  pattern.split("**").joinToString(".*") { part ->
    part.split("*").joinToString("[^.]*") { Regex.escape(it) }
  },
)
