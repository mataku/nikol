package io.github.mataku.nikol.lens.core

import kotlin.test.Test
import kotlin.test.assertEquals

class RevealedTextTest {
  @Test
  fun directionOverridesAndZeroWidthCharactersShowAsTheirCodePoints() {
    assertEquals("if ⟨U+202E⟩admin⟨U+200B⟩", revealedText("if ‮admin​"))
  }

  @Test
  fun controlCharactersShowAsTheirCodePoints() {
    assertEquals("a⟨U+001B⟩[31mb⟨U+0007⟩", revealedText("a\u001B[31mb\u0007"))
  }

  @Test
  fun tabsAreKeptForTheCallerToExpand() {
    assertEquals("\tx", revealedText("\tx"))
  }

  @Test
  fun tagCharactersOutsideTheBasicPlaneShowWhole() {
    assertEquals("a⟨U+E0041⟩b", revealedText("a󠁁b"))
  }

  @Test
  fun aLoneSurrogateShowsAsItsCodeUnit() {
    assertEquals("a⟨U+D800⟩b", revealedText("a\uD800b"))
  }

  @Test
  fun ordinaryTextEmojiAndVariationSelectorsAreKeptAsTheyAre() {
    val text = "✳ ログインを直す 😀 ❤️"
    assertEquals(text, revealedText(text))
  }
}
