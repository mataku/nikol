package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.state.SplitNode.Branch
import io.github.mataku.nikol.app.state.SplitNode.Leaf
import io.github.mataku.nikol.terminal.runtime.GridSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SplitsTest {
  private val a = TabId(1)
  private val b = TabId(2)
  private val c = TabId(3)
  private val d = TabId(4)

  // a | (b / c): a on the left, b above c on the right.
  private val three = Branch(Axis.HORIZONTAL, 0.5f, Leaf(a), Branch(Axis.VERTICAL, 0.5f, Leaf(b), Leaf(c)))

  @Test
  fun splittingPutsTheNewPaneRightOfOrBelowTheTarget() {
    assertEquals(Branch(Axis.HORIZONTAL, 0.5f, Leaf(a), Leaf(b)), split(Leaf(a), a, Axis.HORIZONTAL, b))
    assertEquals(
      Branch(Axis.HORIZONTAL, 0.5f, Leaf(a), Branch(Axis.VERTICAL, 0.5f, Leaf(b), Branch(Axis.VERTICAL, 0.5f, Leaf(c), Leaf(d)))),
      split(three, c, Axis.VERTICAL, d),
    )
  }

  @Test
  fun leavesAreInReadingOrder() {
    assertEquals(listOf(a, b, c), three.leaves)
  }

  @Test
  fun removingALeafLiftsItsSibling() {
    assertEquals(Branch(Axis.HORIZONTAL, 0.5f, Leaf(a), Leaf(c)), removed(three, b))
    assertEquals(Branch(Axis.VERTICAL, 0.5f, Leaf(b), Leaf(c)), removed(three, a))
  }

  @Test
  fun removingTheLastLeafLeavesNothing() {
    assertNull(removed(Leaf(a), a))
  }

  @Test
  fun removingAnAbsentLeafChangesNothing() {
    assertEquals(three, removed(three, d))
  }

  @Test
  fun focusAfterRemovingGoesToThePaneThatTouchedTheRemovedOne() {
    // Removing a (first) goes to the first leaf of its sibling, b; removing the right side (second) goes to its sibling's last leaf.
    assertEquals(b, focusAfterRemoving(three, a))
    assertEquals(c, focusAfterRemoving(three, b))
    assertEquals(b, focusAfterRemoving(three, c))
    val nested = Branch(Axis.HORIZONTAL, 0.5f, Branch(Axis.VERTICAL, 0.5f, Leaf(a), Leaf(b)), Leaf(c))
    assertEquals(b, focusAfterRemoving(nested, c))
  }

  @Test
  fun rectsFollowTheRatios() {
    val rects = Branch(Axis.HORIZONTAL, 0.25f, Leaf(a), Branch(Axis.VERTICAL, 0.5f, Leaf(b), Leaf(c))).rects()
    assertEquals(SplitRect(0f, 0f, 0.25f, 1f), rects[a])
    assertEquals(SplitRect(0.25f, 0f, 1f, 0.5f), rects[b])
    assertEquals(SplitRect(0.25f, 0.5f, 1f, 1f), rects[c])
  }

  @Test
  fun neighborIsThePaneAcrossTheEdgeThatTheCentreLineMeets() {
    assertEquals(a, neighbor(three, c, Direction.LEFT))
    assertEquals(a, neighbor(three, b, Direction.LEFT))
    assertEquals(c, neighbor(three, b, Direction.DOWN))
    assertEquals(b, neighbor(three, c, Direction.UP))
  }

  @Test
  fun neighborAtTheEdgeIsNone() {
    assertNull(neighbor(three, a, Direction.LEFT))
    assertNull(neighbor(three, a, Direction.UP))
    assertNull(neighbor(three, b, Direction.RIGHT))
  }

  @Test
  fun neighborIsChosenByTheCentreNotByTheFirstPaneAlongTheEdge() {
    // Left: a over d at 0.3. Right: b over c at 0.1. a's centre (0.15) is beside c, not b.
    val tree = Branch(
      Axis.HORIZONTAL, 0.5f,
      Branch(Axis.VERTICAL, 0.3f, Leaf(a), Leaf(d)),
      Branch(Axis.VERTICAL, 0.1f, Leaf(b), Leaf(c)),
    )
    assertEquals(c, neighbor(tree, a, Direction.RIGHT))
    assertEquals(d, neighbor(tree, c, Direction.LEFT))
  }

  @Test
  fun aCentreOnABorderGoesToThePaneAfterIt() {
    val tree = Branch(Axis.HORIZONTAL, 0.5f, Leaf(a), Branch(Axis.VERTICAL, 0.5f, Leaf(b), Leaf(c)))
    assertEquals(c, neighbor(tree, a, Direction.RIGHT))
  }

  @Test
  fun resizingChangesTheRatioOfTheBranchOnThePath() {
    assertEquals(Branch(Axis.HORIZONTAL, 0.3f, Leaf(a), Branch(Axis.VERTICAL, 0.5f, Leaf(b), Leaf(c))), resized(three, emptyList(), 0.3f))
    assertEquals(Branch(Axis.HORIZONTAL, 0.5f, Leaf(a), Branch(Axis.VERTICAL, 0.7f, Leaf(b), Leaf(c))), resized(three, listOf(SplitSide.SECOND), 0.7f))
  }

  @Test
  fun resizingRefusesRatiosOutsideTheOpenRangeAndPathsToALeaf() {
    assertEquals(three, resized(three, emptyList(), 0f))
    assertEquals(three, resized(three, emptyList(), 1f))
    assertEquals(three, resized(three, emptyList(), Float.NaN))
    assertEquals(three, resized(three, listOf(SplitSide.FIRST), 0.3f))
  }

  @Test
  fun equalizingGivesPanesSplitTheSameWayTheSameShare() {
    // a | b | c, made by splitting a then b: a gets a third, not a half.
    val row = Branch(Axis.HORIZONTAL, 0.8f, Leaf(a), Branch(Axis.HORIZONTAL, 0.2f, Leaf(b), Leaf(c)))
    val equal = equalized(row) as Branch
    assertEquals(1f / 3, equal.ratio, 0.0001f)
    assertEquals(0.5f, (equal.second as Branch).ratio, 0.0001f)
    // A split the other way counts as one pane along the row.
    assertEquals(0.5f, (equalized(Branch(Axis.HORIZONTAL, 0.8f, Leaf(a), Branch(Axis.VERTICAL, 0.2f, Leaf(b), Leaf(c)))) as Branch).ratio, 0.0001f)
  }

  @Test
  fun aSplitNeedsRoomForTheMinimumOnBothSides() {
    val minimum = GridSize(20, 5)
    assertTrue(canSplit(GridSize(40, 10), Axis.HORIZONTAL, minimum))
    assertFalse(canSplit(GridSize(39, 10), Axis.HORIZONTAL, minimum))
    assertTrue(canSplit(GridSize(40, 10), Axis.VERTICAL, minimum))
    assertFalse(canSplit(GridSize(40, 9), Axis.VERTICAL, minimum))
    assertFalse(canSplit(GridSize(40, 4), Axis.HORIZONTAL, minimum))
  }

  @Test
  fun aBranchRatioMustBeInsideTheOpenRange() {
    assertFailsWith<IllegalArgumentException> { Branch(Axis.HORIZONTAL, 1f, Leaf(a), Leaf(b)) }
    assertFailsWith<IllegalArgumentException> { Branch(Axis.HORIZONTAL, 0f, Leaf(a), Leaf(b)) }
  }
}
