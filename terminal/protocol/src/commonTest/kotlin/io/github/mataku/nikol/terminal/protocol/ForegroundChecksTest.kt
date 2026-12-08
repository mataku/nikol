package io.github.mataku.nikol.terminal.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ForegroundChecksTest {
  private fun asks(text: String) = asksForeground(text.encodeToByteArray())

  @Test
  fun returnAndTheKeysThatStopOrEndAProgramAsk() {
    listOf("ls\r", "\n", "\u0003", "\u0004", "\u001a", "\u001c", "fg\r").forEach { assertTrue(asks(it), it) }
  }

  @Test
  fun plainTypingDoesNotAsk() {
    listOf("ls", "\u001b[A", "\t", "\u007f", "").forEach { assertFalse(asks(it), it) }
  }

  @Test
  fun keysInTheKittyKeyboardProtocolAskAsTheirLegacyBytesWould() {
    assertTrue(asks("\u001b[13u"))
    assertTrue(asks("\u001b[13;1:1u"))
    assertTrue(asks("\u001b[122;5u"))
    assertTrue(asks("\u001b[99;5:1u"))
    assertFalse(asks("\u001b[122u"))
    assertFalse(asks("\u001b[97;5u"))
  }

  @Test
  fun onlyTheGivenLengthIsRead() {
    assertFalse(asksForeground("ls\r".encodeToByteArray(), 2))
  }

  @Test
  fun aLeaderThatExitedWhileItsGroupStaysInFrontNeedsTheFallback() {
    assertTrue(needsFallback(exitedLeader = 42, group = 42, isShell = false))
    assertFalse(needsFallback(exitedLeader = 42, group = 10, isShell = true))
    assertFalse(needsFallback(exitedLeader = 42, group = 50, isShell = false))
    assertFalse(needsFallback(exitedLeader = null, group = 42, isShell = false))
  }

  @Test
  fun checksComeAtOnceAndThenTwiceMore() {
    assertEquals(listOf(0L, 50L, 300L), FOREGROUND_SETTLE_MILLIS)
  }

  @Test
  fun aFirstEventIsLookedAtOnceAndThenTwiceMore() {
    assertEquals(listOf(1000L, 1050L, 1300L), lookTimes(now = 1000, lastLook = null))
    assertEquals(listOf(1000L, 1050L, 1300L), lookTimes(now = 1000, lastLook = 700))
  }

  @Test
  fun eventsInQuickSuccessionAreLookedAtNoCloserThanTheGap() {
    assertEquals(listOf(1150L, 1300L), lookTimes(now = 1000, lastLook = 950))
    assertEquals(listOf(1200L, 1300L), lookTimes(now = 1000, lastLook = 1000))
  }
}
