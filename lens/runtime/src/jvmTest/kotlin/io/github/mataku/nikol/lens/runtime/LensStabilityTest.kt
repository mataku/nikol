package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensButton
import io.github.mataku.nikol.lens.core.LensPopup
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** compose-stability.conf declares these stable by name, so nothing else would notice a mutable field added to one of them. */
class LensStabilityTest {
  private val declared = LensNode::class.java.declaredClasses.toList() + listOf(LensNode::class.java, LensPanel::class.java)

  // A MutableList field passes too: both are java.util.List to Java reflection, and reading Kotlin's own types would need kotlin-reflect in the tests.
  private fun immutable(type: Type): Boolean = when (type) {
    is ParameterizedType -> type.rawType == List::class.java && type.actualTypeArguments.all(::immutable)
    is WildcardType -> type.upperBounds.all(::immutable)
    is Class<*> -> type.isPrimitive || type.isEnum || type in declared ||
      type in setOf(String::class.java, Int::class.javaObjectType, Double::class.javaObjectType, Boolean::class.javaObjectType, LensPopup::class.java, LensButton::class.java)
    else -> false
  }

  @Test
  fun theTypesDeclaredStableHoldOnlyImmutableValues() {
    assertTrue(declared.size > 3)
    val mutable = declared.flatMap { type ->
      type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
        .filterNot { Modifier.isFinal(it.modifiers) && immutable(it.genericType) }
        .map { "${type.simpleName}.${it.name}: ${it.genericType}" }
    }
    assertEquals(emptyList(), mutable)
  }
}
