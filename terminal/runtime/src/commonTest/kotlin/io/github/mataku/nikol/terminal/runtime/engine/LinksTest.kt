package io.github.mataku.nikol.terminal.runtime.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LinksTest {
  private fun line(text: String) = text.map { LinkCell(it.toString()) }

  private fun linkAt(text: String, col: Int) = Links.at(line(text), col)

  @Test
  fun findsTheUrlUnderTheClick() {
    val text = "see https://example.com/a?b=1 now"
    assertEquals(LinkTarget("https://example.com/a?b=1", confirm = false), linkAt(text, 4))
    assertEquals(LinkTarget("https://example.com/a?b=1", confirm = false), linkAt(text, 28))
  }

  @Test
  fun aClickBesideTheUrlFindsNothing() {
    val text = "see https://example.com now"
    assertNull(linkAt(text, 3))
    assertNull(linkAt(text, 24))
  }

  @Test
  fun leavesOutPunctuationThatEndsTheSentence() {
    assertEquals("https://example.com/a", linkAt("go to https://example.com/a.", 10)?.url)
    assertEquals("https://example.com/a", linkAt("(https://example.com/a)", 5)?.url)
    assertEquals("https://en.wikipedia.org/wiki/Foo_(bar)", linkAt("https://en.wikipedia.org/wiki/Foo_(bar),", 5)?.url)
    assertEquals("https://example.com", linkAt("\"https://example.com\"", 5)?.url)
  }

  @Test
  fun stopsAtCharactersThatCannotBeInAUrl() {
    val cells = line("「https://example.com」です")
    assertEquals("https://example.com", Links.at(cells, 3)?.url)
  }

  @Test
  fun opensOnlyHttps() {
    assertNull(linkAt("http://example.com", 3))
    assertNull(linkAt("file:///etc/passwd", 3))
    assertNull(linkAt("https://", 3))
  }

  @Test
  fun readsAUrlAcrossWideCharacters() {
    val cells = listOf(LinkCell("日"), LinkCell(""), LinkCell(" ")) + line("https://example.com")
    assertEquals("https://example.com", Links.at(cells, 5)?.url)
    assertNull(Links.at(cells, 1))
  }

  @Test
  fun anOsc8LinkWhoseTextIsItsUrlOpensWithoutAsking() {
    val uri = "https://example.com/x"
    val cells = line("go ") + uri.map { LinkCell(it.toString(), uri) } + line(" end")
    assertEquals(LinkTarget(uri, confirm = false), Links.at(cells, 5))
  }

  @Test
  fun anOsc8LinkWhoseTextDiffersAsksFirst() {
    val uri = "https://evil.example/x"
    val cells = line("go ") + "https://example.com".map { LinkCell(it.toString(), uri) }
    assertEquals(LinkTarget(uri, confirm = true), Links.at(cells, 5))
    val named = line("see ") + "docs".map { LinkCell(it.toString(), "https://example.com/docs") }
    assertEquals(LinkTarget("https://example.com/docs", confirm = true), Links.at(named, 5))
  }

  @Test
  fun anOsc8LinkToAnythingButHttpsOpensNothing() {
    val cells = "https://example.com".map { LinkCell(it.toString(), "file:///etc/passwd") }
    assertNull(Links.at(cells, 3))
  }

  @Test
  fun refusesUrlsWithInvisibleOrControlCharacters() {
    val cells = "x".map { LinkCell(it.toString(), "https://example.com/‮exe") }
    assertNull(Links.at(cells, 0))
    val spaced = "x".map { LinkCell(it.toString(), "https://example.com/a b") }
    assertNull(Links.at(spaced, 0))
  }

  @Test
  fun refusesAVeryLongUrl() {
    val uri = "https://example.com/" + "a".repeat(Links.MAX_URL_LENGTH)
    assertNull(Links.at(line(uri), 3))
  }

  @Test
  fun aUrlFollowedByAWholeScreenOfBracketsFindsNothing() {
    assertNull(linkAt("https://a.io/" + ")".repeat(12_000), 3))
  }

  @Test
  fun closingBracketsBeyondTheOpenOnesAreLeftOut() {
    assertEquals("https://a.io/(x)", linkAt("https://a.io/(x)))]", 3)?.url)
  }

  @Test
  fun aUserNameBeforeTheHostAsksFirst() {
    assertEquals(LinkTarget("https://bank.example@evil.example/x", confirm = true), linkAt("https://bank.example@evil.example/x", 3))
    assertEquals(LinkTarget("https://a.io/@user", confirm = false), linkAt("https://a.io/@user", 3))
    val uri = "https://bank.example@evil.example"
    assertEquals(LinkTarget(uri, confirm = true), Links.at(uri.map { LinkCell(it.toString(), uri) }, 3))
  }

  @Test
  fun anOsc8AddressOutsideAsciiAsksFirst() {
    val uri = "https://\u0430pple.com"
    assertEquals(LinkTarget(uri, confirm = true), Links.at(uri.map { LinkCell(it.toString(), uri) }, 3))
  }

  @Test
  fun refusesCharactersOutsideTheBasicPlane() {
    val uri = "https://x.example/\uDB40\uDC01"
    assertNull(Links.at(listOf(LinkCell("x", uri)), 0))
  }

  @Test
  fun aClickOutsideTheLineFindsNothing() {
    assertNull(linkAt("https://example.com", -1))
    assertNull(linkAt("https://example.com", 40))
  }
}
