package io.github.mataku.nikol.lint.architecture

import com.lemonappdev.konsist.api.declaration.KoFunctionDeclaration
import com.lemonappdev.konsist.api.declaration.KoTypeArgumentDeclaration
import com.lemonappdev.konsist.api.declaration.type.KoTypeDeclaration
import com.lemonappdev.konsist.api.provider.KoDeclarationCastProvider

/**
 * The types of [types] that a composable takes as a parameter or a receiver, also inside a type argument such as `State<AppState>`.
 * Konsist resolves a written type from the file's imports, its package and the project's files, type aliases included.
 * A type that does not resolve, such as one a wildcard import brings from outside the files read, is reported when its name is the last segment of one of [types], so that it is not passed for being unknown.
 */
// A function type is not looked into: a lambda that reads the value later does not make the composable run again when it changes.
fun forbiddenParameterTypes(function: KoFunctionDeclaration, types: Set<String>): List<String> =
  (function.parameters.map { it.type } + listOfNotNull(function.receiverType)).mapNotNull { forbiddenIn(it, types) }

private fun forbiddenIn(type: KoTypeDeclaration, types: Set<String>): String? {
  if (type.isFunctionType) return null
  return forbidden(nameOf(type.sourceDeclaration), types) ?: type.typeArguments.firstNotNullOfOrNull { forbiddenIn(it, types) }
}

private fun forbiddenIn(argument: KoTypeArgumentDeclaration, types: Set<String>): String? {
  if (argument.isFunctionType) return null
  return forbidden(nameOf(argument.sourceDeclaration), types) ?: argument.typeArguments.firstNotNullOfOrNull { forbiddenIn(it, types) }
}

private fun forbidden(name: String?, types: Set<String>): String? = when {
  name == null -> null
  '.' in name -> name.takeIf { it in types }
  else -> types.firstOrNull { it.substringAfterLast('.') == name }
}

private fun nameOf(declaration: KoDeclarationCastProvider?): String? = declaration?.run {
  asClassOrInterfaceOrObjectDeclaration()?.fullyQualifiedName
    ?: asKotlinTypeDeclaration()?.fullyQualifiedName
    ?: asExternalDeclaration()?.fullyQualifiedName
    ?: asTypeAliasDeclaration()?.type?.let { nameOf(it.sourceDeclaration) }
    ?: asImportAliasDeclaration()?.importDirective?.name
}
