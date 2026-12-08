package io.github.mataku.nikol.terminal.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

class DepartureTest {
  // After an app leaves with its programs kept, keep is reset; a peer that connects and goes without a word must not then end them.
  @Test
  fun aPeerThatNeverSaidHelloEndsNothing() {
    assertEquals(Departure.NONE, departure(greeted = false, keep = false, stopping = false))
    assertEquals(Departure.NONE, departure(greeted = false, keep = true, stopping = false))
  }

  @Test
  fun anAppThatKeptItsProgramsLeavesThemRunning() {
    assertEquals(Departure.DETACH, departure(greeted = true, keep = true, stopping = false))
  }

  @Test
  fun anAppThatDidNotKeepThemEndsThem() {
    assertEquals(Departure.CLOSE, departure(greeted = true, keep = false, stopping = false))
  }

  @Test
  fun aShutdownEndsThemEvenWhenKept() {
    assertEquals(Departure.CLOSE, departure(greeted = true, keep = true, stopping = true))
  }
}
