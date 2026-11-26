package io.github.mataku.nikol.input

import io.github.mataku.nikol.vt.Autoscroll
import io.github.mataku.nikol.vt.GridPoint
import io.github.mataku.nikol.vt.KeyMods
import io.github.mataku.nikol.vt.MouseAction
import io.github.mataku.nikol.vt.MouseButton
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PointerRouterTest {
  private class FakeTarget : PointerTarget {
    val calls = ArrayList<String>()
    override var isMouseTracking = false
    override var autoscroll = Autoscroll.NONE

    override fun mouse(action: MouseAction, button: MouseButton?, mods: Int, at: GridPoint, anyButtonPressed: Boolean): Boolean {
      calls += "mouse $action $button ${at.col} held=$anyButtonPressed"
      return true
    }

    override fun wheel(rows: Int, at: GridPoint, mods: Int) {
      calls += "wheel $rows"
    }

    override fun selectPress(at: GridPoint, timeNanos: Long) {
      calls += "selectPress ${at.col}"
    }

    override fun selectDrag(at: GridPoint) {
      calls += "selectDrag ${at.col}"
    }

    override fun selectRelease(at: GridPoint) {
      calls += "selectRelease ${at.col}"
    }

    override fun selectAutoscroll(at: GridPoint) {
      calls += "selectAutoscroll ${at.col}"
    }
  }

  private val target = FakeTarget()
  private val router = PointerRouter(target) { target.calls += "finished" }

  private fun at(col: Int) = GridPoint(col, 0, col * 10.0, 5.0)

  @Test
  fun dragSelectsWhenTheProgramDoesNotTrackTheMouse() {
    router.press(MouseButton.LEFT, at(1), 0, 1)
    router.move(at(3), 0)
    router.release(MouseButton.LEFT, at(3), 0)
    assertEquals(listOf("selectPress 1", "selectDrag 3", "selectRelease 3", "finished"), target.calls)
  }

  @Test
  fun aSelectionCutShortIsNotReportedAsFinished() {
    router.press(MouseButton.LEFT, at(1), 0, 1)
    router.move(at(3), 0)
    router.cancel()
    assertEquals(listOf("selectPress 1", "selectDrag 3", "selectRelease 3"), target.calls)
  }

  @Test
  fun aReleaseReportedToTheProgramIsNotASelection() {
    target.isMouseTracking = true
    router.press(MouseButton.LEFT, at(1), 0, 1)
    router.release(MouseButton.LEFT, at(1), 0)
    assertFalse("finished" in target.calls)
  }

  @Test
  fun aTrackingProgramGetsThePressTheDragAndTheRelease() {
    target.isMouseTracking = true
    router.press(MouseButton.LEFT, at(1), 0, 1)
    router.move(at(3), 0)
    router.release(MouseButton.LEFT, at(3), 0)
    assertEquals(
      listOf("mouse PRESS LEFT 1 held=false", "mouse MOTION LEFT 3 held=true", "mouse RELEASE LEFT 3 held=false"),
      target.calls,
    )
  }

  @Test
  fun shiftSelectsEvenWhenTheProgramTracksTheMouse() {
    target.isMouseTracking = true
    router.press(MouseButton.LEFT, at(1), KeyMods.SHIFT, 1)
    router.move(at(2), KeyMods.SHIFT)
    assertEquals(listOf("selectPress 1", "selectDrag 2"), target.calls)
  }

  @Test
  fun otherButtonsDoNothingWithoutTracking() {
    router.press(MouseButton.RIGHT, at(1), 0, 1)
    router.release(MouseButton.RIGHT, at(1), 0)
    assertTrue(target.calls.isEmpty())
  }

  @Test
  fun releasingAnotherButtonKeepsTheReportGoing() {
    target.isMouseTracking = true
    router.press(MouseButton.LEFT, at(1), 0, 1)
    router.release(MouseButton.RIGHT, at(1), 0)
    router.move(at(2), 0)
    assertEquals("mouse MOTION LEFT 2 held=true", target.calls.last())
  }

  @Test
  fun hoverIsReportedOnlyToATrackingProgramAndNotWhenCrossingTheEdge() {
    router.move(at(1), 0)
    assertTrue(target.calls.isEmpty())
    target.isMouseTracking = true
    router.move(at(1), 0, crossingEdge = true)
    assertTrue(target.calls.isEmpty())
    router.move(at(2), 0)
    assertEquals(listOf("mouse MOTION null 2 held=false"), target.calls)
  }

  @Test
  fun aDragPastTheEdgeAsksForAutoscrollUntilReleased() {
    router.press(MouseButton.LEFT, at(1), 0, 1)
    router.move(at(4), 0, crossingEdge = true)
    assertFalse(router.needsAutoscroll)
    target.autoscroll = Autoscroll.UP
    assertTrue(router.needsAutoscroll)
    router.autoscrollTick()
    assertEquals("selectAutoscroll 4", target.calls.last())
    router.release(MouseButton.LEFT, at(4), 0)
    assertFalse(router.needsAutoscroll)
  }

  @Test
  fun theWheelSendsWholeRows() {
    router.scroll(0.5f, at(0), 0)
    router.scroll(0.5f, at(0), 0)
    router.scroll(-2f, at(0), 0)
    assertEquals(listOf("wheel 1", "wheel -2"), target.calls)
  }

  @Test
  fun cancellingEndsASelectionWhereTheDragLastWas() {
    router.press(MouseButton.LEFT, at(1), 0, 1)
    router.move(at(4), 0)
    router.cancel()
    router.release(MouseButton.LEFT, at(6), 0)
    assertEquals(listOf("selectPress 1", "selectDrag 4", "selectRelease 4"), target.calls)
  }

  @Test
  fun cancellingReleasesAReportedButton() {
    target.isMouseTracking = true
    router.press(MouseButton.LEFT, at(2), 0, 1)
    router.cancel()
    router.release(MouseButton.LEFT, at(2), 0)
    assertEquals(listOf("mouse PRESS LEFT 2 held=false", "mouse RELEASE LEFT 2 held=false"), target.calls)
  }

  @Test
  fun cancellingWithNothingPressedDoesNothing() {
    router.cancel()
    assertEquals(emptyList(), target.calls)
  }
}
