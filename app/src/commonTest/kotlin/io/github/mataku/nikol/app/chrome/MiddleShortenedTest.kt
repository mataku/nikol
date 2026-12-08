package io.github.mataku.nikol.app.chrome

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MiddleShortenedTest {
  private fun shortened(text: String, width: Int) = middleShortened(text) { it.length <= width }

  @Test
  fun aPathThatFitsStaysWhole() {
    assertEquals("nikol/.claude/worktrees/x", shortened("nikol/.claude/worktrees/x", 40))
  }

  @Test
  fun middleFoldersGoFirstAndTheFirstAndLastStay() {
    assertEquals("nikol/…/worktrees/pane-header", shortened("nikol/.claude/worktrees/pane-header", 30))
    assertEquals("nikol/…/pane-header", shortened("nikol/.claude/worktrees/pane-header", 20))
  }

  @Test
  fun thenTheFirstFolderStaysWithTheEndOfTheLast() {
    assertEquals("nikol/…ne-header", shortened("nikol/.claude/worktrees/pane-header", 16))
    assertEquals("nikol/…eader", shortened("nikol/.claude/worktrees/pane-header", 12))
  }

  @Test
  fun aNameTooLongForThatIsCutInItsMiddle() {
    assertEquals("ni…er", shortened("nikol/.claude/worktrees/pane-header", 5))
    assertEquals("abcd…wxyz", shortened("abcdefghijklmnopqrstuvwxyz", 9))
  }

  @Test
  fun aLongPathIsMeasuredAFewTimesNotOnceForEachCharacter() {
    var measured = 0
    middleShortened((1..100).joinToString("/") { "a" }) {
      measured++
      it.length <= 3
    }
    assertTrue(measured <= 30, "measured $measured times")
  }

  @Test
  fun nothingFitsButTheEllipsis() {
    assertEquals("…", shortened("abcdef", 1))
    assertEquals("…", shortened("abcdef", 0))
  }
}
