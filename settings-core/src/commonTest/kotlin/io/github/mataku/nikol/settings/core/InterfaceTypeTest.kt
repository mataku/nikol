package io.github.mataku.nikol.settings.core

import kotlin.test.Test
import kotlin.test.assertEquals

class InterfaceTypeTest {
  @Test
  fun theDefaultSizeKeepsTheSizesTheInterfaceWasDesignedWith() {
    val type = InterfaceType(13)
    assertEquals(
      listOf(13f, 12f, 11f, 14f, 15f, 16f),
      listOf(type.body, type.small, type.note, type.large, type.close, type.symbol),
    )
  }

  @Test
  fun everySizeScalesWithTheBody() {
    val type = InterfaceType(26)
    assertEquals(
      listOf(26f, 24f, 22f, 28f, 30f, 32f),
      listOf(type.body, type.small, type.note, type.large, type.close, type.symbol),
    )
  }
}
