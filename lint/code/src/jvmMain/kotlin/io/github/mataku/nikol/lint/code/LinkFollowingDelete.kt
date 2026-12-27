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

/**
 * Reports `File.deleteRecursively`, called or passed as a reference: it goes through a link to a folder and deletes what is there, so that a
 * link to `/` in a temporary folder deletes the user's files. `Path.deleteRecursively` removes the link itself.
 *
 * The two have the same name, and which one is called is told without resolving it: the one on `File` needs no import, while the one on
 * `Path` does. In a file that imports the latter, a call is still reported when what it is called on is written as a `File`, such as
 * `path.toFile()`; a variable that holds a `File` is not seen there.
 */
class LinkFollowingDelete(config: Config) : Rule(config, "Delete a folder without going through the links in it.") {
  private var importsPathDelete = false

  override fun visitKtFile(file: KtFile) {
    importsPathDelete = file.importDirectives.any { directive ->
      val name = directive.importedFqName?.asString()
      if (directive.isAllUnder) name == PATH_PACKAGE else name == "$PATH_PACKAGE.$DELETE" && directive.aliasName == null
    }
    super.visitKtFile(file)
  }

  override fun visitSimpleNameExpression(expression: KtSimpleNameExpression) {
    super.visitSimpleNameExpression(expression)
    if (expression.getReferencedName() != DELETE) return
    val parent = expression.parent
    val receiver = when {
      parent is KtCallableReferenceExpression && parent.callableReference == expression -> parent.receiverExpression
      parent is KtCallExpression && parent.calleeExpression == expression ->
        (parent.parent as? KtQualifiedExpression)?.takeIf { it.selectorExpression == parent }?.receiverExpression
      else -> return
    }
    if (importsPathDelete && receiver?.let(::lastName) !in FILE_NAMES) return
    report(Finding(Entity.from(expression), "`File.$DELETE` deletes what links lead to: call it on a Path, with `import $PATH_PACKAGE.$DELETE`."))
  }

  private fun lastName(receiver: KtExpression): String? = when (receiver) {
    is KtSimpleNameExpression -> receiver.getReferencedName()
    is KtCallExpression -> receiver.calleeExpression?.text
    is KtQualifiedExpression -> receiver.selectorExpression?.let(::lastName)
    else -> null
  }

  private companion object {
    const val DELETE = "deleteRecursively"
    const val PATH_PACKAGE = "kotlin.io.path"

    // What gives a File by its name: the class, and the functions and properties that return one.
    val FILE_NAMES = setOf("File", "toFile", "absoluteFile", "canonicalFile", "parentFile")
  }
}
