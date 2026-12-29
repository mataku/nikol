package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.terminal.runtime.engine.FindCount
import kotlin.test.Test
import kotlin.test.assertEquals

class FindBarModelTest {
  @Test
  fun anEmptyQueryShowsNoCount() = assertEquals("", findLabel("", FindCount(3, 0, false)))

  @Test
  fun noMatchSaysSoOnceTheSearchHasCaughtUp() {
    assertEquals("Searching…", findLabel("x", FindCount(0, null, true)))
    assertEquals("No results", findLabel("x", FindCount(0, null, false)))
  }

  @Test
  fun theSelectedMatchCountsFromOne() {
    assertEquals("– / 12", findLabel("x", FindCount(12, null, false)))
    assertEquals("1 / 12", findLabel("x", FindCount(12, 0, false)))
    assertEquals("3 / 12+", findLabel("x", FindCount(12, 2, true)))
  }
}
