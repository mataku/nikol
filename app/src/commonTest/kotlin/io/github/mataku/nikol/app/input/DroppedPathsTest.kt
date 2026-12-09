package io.github.mataku.nikol.app.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DroppedPathsTest {
  @Test
  fun aPlainPathIsTypedAsItIsWithASpaceAfterIt() {
    assertEquals("/Users/me/shot-1.png ", droppedPathsText(listOf("/Users/me/shot-1.png")))
  }

  @Test
  fun severalPathsAreSeparatedBySpaces() {
    assertEquals("/a/b.png /c/d.txt ", droppedPathsText(listOf("/a/b.png", "/c/d.txt")))
  }

  @Test
  fun charactersAShellReadsAreEscaped() {
    assertEquals("/a/My\\ File\\ \\(1\\).png ", droppedPathsText(listOf("/a/My File (1).png")))
    assertEquals("/a/it\\'s\\ \\\"x\\\" ", droppedPathsText(listOf("/a/it's \"x\"")))
    assertEquals("/a/\\\$HOME\\`id\\`\\!\\&\\;\\*\\?\\|\\<\\>\\#\\~\\^ ", droppedPathsText(listOf("/a/\$HOME`id`!&;*?|<>#~^")))
    assertEquals("/a/\\[x\\]\\{y\\}\\\\z ", droppedPathsText(listOf("/a/[x]{y}\\z")))
  }

  @Test
  fun lettersOutsideAsciiStayAsTheyAre() {
    assertEquals("/Users/me/スクリーンショット\\ 2026-12-09.png ", droppedPathsText(listOf("/Users/me/スクリーンショット 2026-12-09.png")))
  }

  @Test
  fun noPathTypesNothing() {
    assertEquals("", droppedPathsText(emptyList()))
    assertEquals("", droppedPathsText(listOf("")))
  }

  @Test
  fun aPathWithAControlCharacterCannotBeTyped() {
    assertFalse(isTypablePath("/a/b\nrm -rf ~"))
    assertFalse(isTypablePath("/a/b\rc"))
    assertFalse(isTypablePath("/a/\u001b[201~"))
    assertFalse(isTypablePath("/a/\u0003"))
    assertFalse(isTypablePath("/a/b\tc"))
    assertFalse(isTypablePath("/a/\u007f"))
    assertFalse(isTypablePath("/a/\u009b"))
    assertTrue(isTypablePath("/a/スクリーンショット 1.png"))
  }

  @Test
  fun onlyAnAbsolutePathCanBeTyped() {
    assertFalse(isTypablePath("-rf"))
    assertFalse(isTypablePath("=ls"))
    assertFalse(isTypablePath("a/b"))
    assertFalse(isTypablePath(""))
    assertTrue(isTypablePath("/-rf"))
  }

  @Test
  fun halfOfASurrogatePairCannotBeTyped() {
    assertFalse(isTypablePath("/a/\uD83D"))
    assertFalse(isTypablePath("/a/\uDE00b"))
    assertFalse(isTypablePath("/a/\uD83Db"))
    assertTrue(isTypablePath("/a/😀.png"))
  }
}
