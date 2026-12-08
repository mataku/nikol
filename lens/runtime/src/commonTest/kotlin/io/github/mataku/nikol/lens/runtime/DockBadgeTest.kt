package io.github.mataku.nikol.lens.runtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DockBadgeTest {
  @Test
  fun noCountsShowNoBadge() {
    assertNull(dockBadgeLabel(emptyList()))
    assertNull(dockBadgeLabel(listOf(0, 0)))
  }

  @Test
  fun theCountsOfEveryLensAreAdded() {
    assertEquals("5", dockBadgeLabel(listOf(2, 0, 3)))
  }

  @Test
  fun aNegativeCountAddsNothing() {
    assertEquals("2", dockBadgeLabel(listOf(2, -7)))
  }

  @Test
  fun aSumOverNineHundredNinetyNineIsShortened() {
    assertEquals("999", dockBadgeLabel(listOf(998, 1)))
    assertEquals("999+", dockBadgeLabel(listOf(999, 1)))
  }

  @Test
  fun hugeCountsDoNotOverflow() {
    assertEquals("999+", dockBadgeLabel(listOf(Int.MAX_VALUE, Int.MAX_VALUE)))
  }

  @Test
  fun theLensesCountsAreLeftOutWhenTurnedOff() {
    assertEquals(listOf(2, 3, 1), dockBadgeCounts(listOf(2, 3), waiting = 1, showLenses = true))
    assertEquals(listOf(1), dockBadgeCounts(listOf(2, 3), waiting = 1, showLenses = false))
  }
}
