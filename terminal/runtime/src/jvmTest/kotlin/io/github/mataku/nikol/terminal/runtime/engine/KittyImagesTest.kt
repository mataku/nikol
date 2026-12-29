package io.github.mataku.nikol.terminal.runtime.engine

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertSame

class KittyImagesTest {
  @Test
  fun rgbaIsKeptAsSent() {
    val source = byteArrayOf(1, 2, 3, 4)
    assertSame(source, KittyImages.rgbaOf(source, 4, 1))
  }

  @Test
  fun grayAndGrayWithAlphaAreWidenedToRgba() {
    assertContentEquals(byteArrayOf(9, 9, 9, -1, 5, 5, 5, -1), KittyImages.rgbaOf(byteArrayOf(9, 5), 1, 2))
    assertContentEquals(byteArrayOf(9, 9, 9, 3), KittyImages.rgbaOf(byteArrayOf(9, 3), 2, 1))
  }
}
