package io.github.mataku.nikol.ui.core.view

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TitleBarRegionsTest {
  private val regions = TitleBarRegions()

  @Test
  fun aPointInsideARegionIsTheApps() {
    regions.update("tab", Region(200f, 0f, 300f, 32f))
    assertTrue(regions.isClientArea(250f, 10f))
    assertFalse(regions.isClientArea(350f, 10f))
    assertFalse(regions.isClientArea(250f, 40f))
  }

  @Test
  fun theRightAndBottomEdgesAreOutside() {
    regions.update("tab", Region(200f, 0f, 300f, 32f))
    assertTrue(regions.isClientArea(200f, 0f))
    assertFalse(regions.isClientArea(300f, 10f))
    assertFalse(regions.isClientArea(250f, 32f))
  }

  @Test
  fun aRemovedRegionIsTheTitleBarAgain() {
    regions.update("tab", Region(200f, 0f, 300f, 32f))
    regions.remove("tab")
    assertFalse(regions.isClientArea(250f, 10f))
  }

  @Test
  fun anUpdateMovesTheRegion() {
    regions.update("tab", Region(200f, 0f, 300f, 32f))
    regions.update("tab", Region(400f, 0f, 500f, 32f))
    assertFalse(regions.isClientArea(250f, 10f))
    assertTrue(regions.isClientArea(450f, 10f))
  }
}
