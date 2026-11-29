package io.github.mataku.nikol.terminal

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
}
