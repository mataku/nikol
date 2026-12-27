package io.github.mataku.nikol.app.input

import kotlin.test.Test
import kotlin.test.assertEquals

class ActionPressesTest {
  private var now = 0L
  private val presses = ActionPresses { now }

  private fun at(millis: Long, id: String = "new-branch"): Boolean {
    now = millis
    return presses.isPress(id)
  }

  @Test
  fun aKeyHeldDownIsOnePressHoweverLongItIsHeld() {
    assertEquals(true, at(0))
    assertEquals(false, at(375))
    assertEquals(listOf(false, false, false), listOf(465L, 555L, 645L).map { at(it) })
    assertEquals(false, at(1_200), "still within the reach of the repeat before")
  }

  @Test
  fun aPressAfterAPauseAndAPressOfAnotherActionAreTheirOwn() {
    assertEquals(true, at(0))
    assertEquals(true, at(100, "status"))
    assertEquals(false, at(300))
    assertEquals(true, at(900))
  }
}
