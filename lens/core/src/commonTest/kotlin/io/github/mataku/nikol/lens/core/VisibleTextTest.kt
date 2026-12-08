package io.github.mataku.nikol.lens.core

import kotlin.test.Test
import kotlin.test.assertEquals

class VisibleTextTest {
  @Test
  fun directionOverridesAndZeroWidthCharactersAreRemoved() {
    assertEquals("evil.txt", visibleText("evil‮.txt​﻿"))
  }

  @Test
  fun ordinaryTextIsKept() {
    assertEquals("✳ ログインを直す", visibleText("✳ ログインを直す"))
  }

  @Test
  fun fillersSoftHyphensAndLineSeparatorsAreRemoved() {
    assertEquals("agent", visibleText("\u3164a\u00ADg\u115Fent\u2028"))
  }

  @Test
  fun tagCharactersOutsideTheBasicPlaneAreRemovedWhole() {
    assertEquals("ab", visibleText("a\uDB40\uDC41\uDB40\uDC7Fb"))
  }

  @Test
  fun charactersOutsideTheBasicPlaneThatDrawAreKept() {
    assertEquals("ok 😀", visibleText("ok 😀"))
  }

  @Test
  fun aLoneSurrogateIsRemoved() {
    assertEquals("ab", visibleText("a\uD800b"))
  }
}
