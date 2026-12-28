package io.github.mataku.nikol.ui.core

import kotlin.test.Test
import kotlin.test.assertEquals

class TextFindTest {
  @Test
  fun matchesAreFoundInOrderWhateverTheirCase() {
    assertEquals(listOf(0, 11, 19), findMatches("Review the review. REVIEW", "review"))
    assertEquals(emptyList(), findMatches("Review", "merge"))
  }

  @Test
  fun anEmptyQueryMatchesNothing() = assertEquals(emptyList(), findMatches("Review", ""))

  @Test
  fun matchesDoNotOverlap() = assertEquals(listOf(0, 2), findMatches("aaaaa", "aa"))

  // A letter typed into a long text would otherwise match, and be drawn, at every place it stands.
  @Test
  fun noMoreMatchesThanTheLimitAreKept() {
    assertEquals(MAX_FIND_MATCHES, findMatches("a".repeat(MAX_FIND_MATCHES * 3), "a").size)
    assertEquals(listOf(0, 1), findMatches("aaaa", "a", limit = 2))
  }

  @Test
  fun theSearchStartsAtTheMatchAfterTheCursorAndWrapsToTheFirst() {
    val starts = listOf(3, 10, 40)
    assertEquals(0, matchFrom(starts, 0))
    assertEquals(1, matchFrom(starts, 4))
    assertEquals(1, matchFrom(starts, 10))
    assertEquals(0, matchFrom(starts, 41))
    assertEquals(0, matchFrom(emptyList(), 5))
  }

  @Test
  fun steppingWrapsAtBothEnds() {
    assertEquals(1, stepMatch(0, 3, forward = true))
    assertEquals(0, stepMatch(2, 3, forward = true))
    assertEquals(2, stepMatch(0, 3, forward = false))
    assertEquals(0, stepMatch(0, 0, forward = true))
  }

  @Test
  fun theLabelCountsAsTheTerminalsFindBarDoes() {
    assertEquals("", textFindLabel("", 0, 0))
    assertEquals("No results", textFindLabel("x", 0, 0))
    assertEquals("2 / 5", textFindLabel("x", 1, 5))
    assertEquals("1 / $MAX_FIND_MATCHES+", textFindLabel("x", 0, MAX_FIND_MATCHES))
  }
}
