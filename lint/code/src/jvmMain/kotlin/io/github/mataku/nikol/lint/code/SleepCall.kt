package io.github.mataku.nikol.lint.code

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.KtTypeAlias
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType

/**
 * Reports a sleep: `Thread.sleep`, a `TimeUnit`'s `sleep` and `LockSupport.parkNanos` on the JVM, and `usleep`, `nanosleep` and `sleep` of
 * platform.posix on Kotlin/Native, called or passed as a reference.
 * A sleep that waits for something is polling, which wakes for nothing and adds its interval to every answer; wait for the event instead.
 * A poll that must stay, because nothing reports the event, takes `@Suppress("SleepCall")` with the missing event and the interval's reason beside it.
 *
 * The sleep is told by how it is written, not by resolving the call, so that lint needs no compiled classpath: by the class or the
 * `TimeUnit` constant before it, under the alias an import or a type alias gives it too, or by an import of the function itself.
 * In a file that names `TimeUnit`, by an import or in its code, every `sleep` is taken for a `TimeUnit`'s, since the unit may be held in a
 * variable or be a lambda's receiver; this errs towards reporting. A unit that reaches a file that never names `TimeUnit` is not seen.
 * kotlinx.coroutines.delay is left out: stepping something on a timer, such as the working mark, is how the UI moves.
 */
class SleepCall(config: Config) : Rule(config, "Wait for the event rather than sleeping and checking again.") {
  // The names that are a sleep when written alone in this file, and the names its imports give the classes.
  private var alone = emptySet<String>()
  private var aliases = emptyMap<String, String>()
  private var timeUnits = false

  override fun visitKtFile(file: KtFile) {
    val imports = file.importDirectives.mapNotNull { directive -> directive.importedFqName?.asString()?.let { Imported(it, directive.aliasName, directive.isAllUnder) } }
    alone = imports.flatMap { import ->
      if (import.all) FUNCTIONS.filter { it.substringBeforeLast('.') == import.name }.map { it.substringAfterLast('.') }
      else listOfNotNull((import.alias ?: import.name.substringAfterLast('.')).takeIf { import.name in FUNCTIONS })
    }.toSet()
    aliases = imports.filter { it.alias != null && !it.all }.associate { it.alias!! to it.name.substringAfterLast('.') } +
      file.collectDescendantsOfType<KtTypeAlias>().mapNotNull { alias -> alias.name?.let { name -> alias.getTypeReference()?.text?.substringAfterLast('.')?.let { name to it } } }
    timeUnits = imports.any { it.name == TIME_UNIT || it.name.startsWith("$TIME_UNIT.") || it.all && it.name == TIME_UNIT.substringBeforeLast('.') } ||
      file.collectDescendantsOfType<KtSimpleNameExpression>().any { it.getReferencedName() == "TimeUnit" }
    super.visitKtFile(file)
  }

  override fun visitSimpleNameExpression(expression: KtSimpleNameExpression) {
    super.visitSimpleNameExpression(expression)
    val name = expression.getReferencedName()
    if (name !in alone && name !in OWNERS) return
    val used = used(expression) ?: return
    val owner = used.receiver?.let { aliases[it] ?: it }
    val sleeps = when {
      owner == null -> name in alone || timeUnits && name == SLEEP
      else -> owner in OWNERS[name].orEmpty() || timeUnits && name == SLEEP
    }
    if (!sleeps) return
    report(Finding(Entity.from(expression), "`$name` sleeps: wait for the event, with a latch, a future, Process.onExit or FolderWatcher, and a deadline."))
  }

  // How the name is used when it is called or passed as a reference, with the name it is written after, and null for any other mention of it.
  private fun used(expression: KtSimpleNameExpression): Use? {
    val parent = expression.parent
    if (parent is KtCallableReferenceExpression && parent.callableReference == expression) return Use(parent.receiverExpression?.let(::lastName))
    if (parent !is KtCallExpression || parent.calleeExpression != expression) return null
    val outer = parent.parent
    return Use(if (outer is KtQualifiedExpression && outer.selectorExpression == parent) lastName(outer.receiverExpression) else null)
  }

  // The last name of what a function is called on: `Thread` for `java.lang.Thread`, and "" for a call or another value, which is still something.
  private fun lastName(receiver: KtExpression): String = when (receiver) {
    is KtSimpleNameExpression -> receiver.getReferencedName()
    is KtQualifiedExpression -> (receiver.selectorExpression as? KtSimpleNameExpression)?.getReferencedName().orEmpty()
    else -> ""
  }

  private class Use(val receiver: String?)

  private class Imported(val name: String, val alias: String?, val all: Boolean)

  private companion object {
    const val SLEEP = "sleep"
    const val TIME_UNIT = "java.util.concurrent.TimeUnit"
    val TIME_UNITS = setOf("TimeUnit", "NANOSECONDS", "MICROSECONDS", "MILLISECONDS", "SECONDS", "MINUTES", "HOURS", "DAYS")

    // What each function is written after.
    val OWNERS = mapOf(
      SLEEP to TIME_UNITS + "Thread" + "posix",
      "parkNanos" to setOf("LockSupport"),
      "usleep" to setOf("posix"),
      "nanosleep" to setOf("posix"),
    )
    val FUNCTIONS = setOf(
      "java.lang.Thread.sleep",
      "java.util.concurrent.locks.LockSupport.parkNanos",
      "platform.posix.sleep",
      "platform.posix.usleep",
      "platform.posix.nanosleep",
    )
  }
}
