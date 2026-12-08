package io.github.mataku.nikol.ui.core.view

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReorderDragTest {
  // Tabs a, b and c, 100 wide each and side by side, and d, 50 wide, after them.
  private val slots = listOf(ReorderSlot("a", 0f, 100f), ReorderSlot("b", 100f, 100f), ReorderSlot("c", 200f, 100f), ReorderSlot("d", 300f, 50f))

  private fun drag(from: Float, to: Float) = ReorderDrag<String>(slop = 4f).apply {
    assertTrue(press(slots, from))
    moveTo(to)
  }

  @Test
  fun aPressOutsideEverySlotStartsNothing() {
    assertFalse(ReorderDrag<String>(4f).press(slots, 400f))
  }

  @Test
  fun aMoveWithinTheSlopIsNoDragAndItsReleaseMovesNothing() {
    val drag = drag(50f, 53f)
    assertFalse(drag.dragging)
    assertNull(drag.release())
  }

  @Test
  fun theDraggedSlotFollowsThePointer() {
    val drag = drag(50f, 80f)
    assertTrue(drag.dragging)
    assertEquals("a", drag.dragged)
    assertEquals(30f, drag.shiftOf("a"))
  }

  @Test
  fun aSlotGivesWayOnceTheDraggedOnesLeadingEdgePassesItsMiddle() {
    val before = drag(50f, 99f)
    assertEquals(0f, before.shiftOf("b"))
    val after = drag(50f, 101f)
    assertEquals(-100f, after.shiftOf("b"))
    assertEquals(0f, after.shiftOf("c"))
  }

  @Test
  fun slotsGiveWayByTheDraggedOnesWidthTowardWhereItCameFrom() {
    val drag = drag(325f, 120f)
    assertEquals(50f, drag.shiftOf("b"))
    assertEquals(50f, drag.shiftOf("c"))
    assertEquals(0f, drag.shiftOf("a"))
  }

  @Test
  fun theDraggedSlotStaysWithinTheRow() {
    assertEquals(-100f, drag(150f, -500f).shiftOf("b"))
    assertEquals(250f, drag(50f, 900f).shiftOf("a"))
  }

  @Test
  fun aReleaseNamesTheSlotTheDraggedOneNowSitsBefore() {
    assertEquals(ReorderMove("a", "d"), drag(50f, 251f).release())
    assertEquals(ReorderMove("d", "b"), drag(325f, 120f).release())
  }

  @Test
  fun aWideSlotHeldAtTheEndPassesANarrowLastOne() {
    assertEquals(-100f, drag(50f, 900f).shiftOf("d"))
  }

  @Test
  fun aReleasePastTheLastSlotNamesNone() {
    assertEquals(ReorderMove("a", null), drag(50f, 900f).release())
  }

  @Test
  fun aReleaseWhereTheDragStartedMovesNothingAndPutsEverySlotBack() {
    val drag = drag(50f, 90f)
    assertNull(drag.release())
    assertFalse(drag.dragging)
    assertEquals(0f, drag.shiftOf("a"))
  }

  @Test
  fun afterAMovingReleaseTheDraggedSlotSitsInItsNewPlaceUntilTheRowChanges() {
    val drag = drag(50f, 260f)
    drag.release()
    assertEquals(200f, drag.shiftOf("a"))
    assertEquals(-100f, drag.shiftOf("b"))
    assertEquals(-100f, drag.shiftOf("c"))
  }

  @Test
  fun slotsWithGapsGiveWayByTheDraggedOnesWidthAndTheGap() {
    val spaced = listOf(ReorderSlot("a", 0f, 40f), ReorderSlot("b", 44f, 40f), ReorderSlot("c", 88f, 40f))
    val drag = ReorderDrag<String>(4f).apply {
      press(spaced, 20f)
      moveTo(60f)
    }
    assertEquals(-44f, drag.shiftOf("b"))
    drag.release()
    assertEquals(44f, drag.shiftOf("a"))
  }

  @Test
  fun theShiftsOfTheWholeRowAreEachSlotsShift() {
    val drag = drag(50f, 260f)
    assertEquals(slots.associate { it.key to drag.shiftOf(it.key) }, drag.shifts())
    assertEquals(emptyMap(), ReorderDrag<String>(4f).shifts())
  }

  @Test
  fun theTargetIsThePlaceAmongTheOthersTheDraggedSlotWouldTake() {
    assertEquals(2, drag(50f, 260f).target)
    assertEquals(0, drag(50f, 80f).target)
    assertEquals(-1, ReorderDrag<String>(4f).target)
  }

  @Test
  fun aPointerAwayFromTheEdgesScrollsNothing() {
    assertEquals(0f, edgeScroll(at = 150f, length = 300f, zone = 30f, most = 10f))
  }

  @Test
  fun aPointerNearAnEdgeScrollsTowardItFasterTheCloserItIs() {
    assertEquals(-5f, edgeScroll(at = 15f, length = 300f, zone = 30f, most = 10f))
    assertEquals(10f, edgeScroll(at = 300f, length = 300f, zone = 30f, most = 10f))
  }

  @Test
  fun aPointerPastAnEdgeScrollsAtMost() {
    assertEquals(-10f, edgeScroll(at = -80f, length = 300f, zone = 30f, most = 10f))
    assertEquals(10f, edgeScroll(at = 500f, length = 300f, zone = 30f, most = 10f))
  }

  @Test
  fun aCancelPutsEverySlotBack() {
    val drag = drag(50f, 260f)
    drag.cancel()
    assertFalse(drag.dragging)
    assertEquals(0f, drag.shiftOf("a"))
    assertEquals(0f, drag.shiftOf("b"))
    assertNull(drag.release())
  }
}
