package io.github.mataku.nikol.settings.core

import kotlin.test.Test
import kotlin.test.assertEquals

class FontChoicesTest {
  private val families = listOf("Cica", "Courier New", "HackGen Console NF", "Menlo")

  @Test
  fun anEmptyQueryKeepsEveryFamily() {
    assertEquals(families, fontChoices(families, " "))
  }

  @Test
  fun theQueryMatchesAnyPartOfTheNameIgnoringCase() {
    assertEquals(listOf("Courier New", "HackGen Console NF"), fontChoices(families, "co"))
  }

  @Test
  fun everyWordOfTheQueryMustMatch() {
    assertEquals(listOf("HackGen Console NF"), fontChoices(families, "hack nf"))
  }
}
