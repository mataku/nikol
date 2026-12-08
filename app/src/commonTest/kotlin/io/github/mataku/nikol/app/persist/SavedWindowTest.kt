package io.github.mataku.nikol.app.persist

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SavedWindowTest {
  private val laptop = ScreenArea(0, 0, 1512, 945)
  private val external = ScreenArea(1512, -200, 2560, 1440)
  private val default = WindowSizeDp(1290, 720)

  @Test
  fun encodedWindowDecodesBackUnchanged() {
    val window = SavedWindow(x = 100, y = 80, width = 1200, height = 800)
    assertEquals(window, WindowCodec.decode(WindowCodec.encode(window)))
  }

  @Test
  fun aFileThatIsNotAWindowDecodesToNothing() {
    assertNull(WindowCodec.decode(null))
    assertNull(WindowCodec.decode("not json"))
    assertNull(WindowCodec.decode("[1, 2]"))
    assertNull(WindowCodec.decode("""{"x": 1}"""))
    assertNull(WindowCodec.decode("""{"version": 99, "x": 0, "y": 0, "width": 800, "height": 600}"""))
  }

  @Test
  fun withNothingSavedTheWindowOpensAtTheDefaultSizeWhereTheSystemPutsIt() {
    assertEquals(WindowBounds(null, null, default), restoredBounds(null, listOf(laptop), default))
  }

  @Test
  fun aSavedWindowOnAScreenOpensWhereItWas() {
    val saved = SavedWindow(x = 1600, y = 0, width = 1400, height = 900)
    assertEquals(WindowBounds(1600, 0, WindowSizeDp(1400, 900)), restoredBounds(saved, listOf(laptop, external), default))
  }

  @Test
  fun aWindowLeftOnAScreenThatIsGoneKeepsItsSizeButNotItsPlace() {
    val saved = SavedWindow(x = 1600, y = 0, width = 1400, height = 900)
    assertEquals(WindowBounds(null, null, WindowSizeDp(1400, 900)), restoredBounds(saved, listOf(laptop), default))
  }

  @Test
  fun aWindowWhoseTitleBarIsOffEveryScreenLosesItsPlace() {
    val aboveTheScreen = SavedWindow(x = 100, y = -600, width = 800, height = 600)
    val barelyShowing = SavedWindow(x = 1500, y = 100, width = 800, height = 600)
    assertEquals(WindowBounds(null, null, WindowSizeDp(800, 600)), restoredBounds(aboveTheScreen, listOf(laptop), default))
    assertEquals(WindowBounds(null, null, WindowSizeDp(800, 600)), restoredBounds(barelyShowing, listOf(laptop), default))
  }

  @Test
  fun aSizeIsClampedBetweenTheSmallestUsefulWindowAndTheLargestScreen() {
    val tiny = SavedWindow(x = 0, y = 0, width = 10, height = 10)
    val huge = SavedWindow(x = 1600, y = 0, width = 100_000, height = 100_000)
    assertEquals(WindowSizeDp(MIN_WINDOW_WIDTH, MIN_WINDOW_HEIGHT), restoredBounds(tiny, listOf(laptop), default).size)
    assertEquals(WindowSizeDp(2560, 1440), restoredBounds(huge, listOf(laptop, external), default).size)
  }

  @Test
  fun aWindowSavedLargerThanTheScreenItOpensOnShrinksToThatScreen() {
    val saved = SavedWindow(x = 0, y = 0, width = 2400, height = 1300)
    assertEquals(WindowBounds(0, 0, WindowSizeDp(1512, 945)), restoredBounds(saved, listOf(laptop, external), default))
  }

  @Test
  fun withoutScreensTheSavedSizeIsKeptWithinTheLimitAndTheSystemPlacesIt() {
    val saved = SavedWindow(x = 0, y = 0, width = 100_000, height = 900)
    assertEquals(WindowBounds(null, null, WindowSizeDp(MAX_WINDOW_SIDE, 900)), restoredBounds(saved, emptyList(), default))
  }
}
