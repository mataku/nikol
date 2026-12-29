package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.NEEDS_MENLO
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.runtime.engine.GridPoint
import io.github.mataku.nikol.terminal.runtime.engine.TerminalEngine
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Surface
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@EnabledOnOs(OS.MAC, disabledReason = NEEDS_MENLO)
class TerminalPainterTest {
  private val theme = Theme.DEFAULT
  private val glyphs = Glyphs(28f)
  private val size = GridSize(40, 10)
  private val engine = TerminalEngine(
    size,
    theme,
    object : TerminalEngine.Events {
      override fun onReply(bytes: ByteArray) = Unit

      override fun onStatus(status: ProgramStatus) = Unit

      override fun onTitle(title: String) = Unit

      override fun onDirectory(reported: String) = Unit

      override fun onPromptStarted() = Unit
    },
  )
  private val screen = ScreenRows(glyphs)
  private val painter = TerminalPainter(glyphs, theme, 2f)

  @AfterTest
  fun close() {
    screen.close()
    engine.close()
  }

  private fun render(text: String, composing: String = "", focused: Boolean = true): Bitmap {
    text.toByteArray().let { engine.feed(it, it.size) }
    screen.update { engine.readFrame(true, it) }
    val width = (size.cols * glyphs.cellWidth).toInt()
    val height = (size.rows * glyphs.cellHeight).toInt()
    val surface = Surface.makeRasterN32Premul(width, height)
    painter.paint(surface.canvas, width.toFloat(), height.toFloat(), screen, composing, focused)
    System.getProperty("nikol.shots")?.let { directory ->
      File(directory, "painter.png").writeBytes(surface.makeImageSnapshot().encodeToData()!!.bytes)
    }
    return Bitmap().also {
      it.allocN32Pixels(width, height)
      surface.readPixels(it, 0, 0)
    }
  }

  private fun Bitmap.cell(x: Int, y: Int): Set<Int> = buildSet {
    val left = (x * glyphs.cellWidth).toInt() + 1
    val top = (y * glyphs.cellHeight).toInt() + 1
    for (px in left until left + glyphs.cellWidth.toInt() - 2) {
      for (py in top until top + glyphs.cellHeight.toInt() - 2) add(getColor(px, py) and 0xFFFFFF)
    }
  }

  @Test
  fun drawsTextBackgroundAndCursorInThemeColors() {
    val image = render("a\u001b[41m \u001b[0m")
    assertTrue(theme.foreground in image.cell(0, 0))
    assertEquals(setOf(theme.ansi[1]), image.cell(1, 0))
    assertEquals(setOf(theme.cursor), image.cell(2, 0))
    assertEquals(setOf(theme.background), image.cell(5, 5))
  }

  @Test
  fun aWideCharacterFillsBothCellsAndNotTheNext() {
    val image = render("漢\u001b[5;1H")
    assertTrue(image.cell(0, 0).size > 1)
    assertTrue(image.cell(1, 0).size > 1)
    assertEquals(setOf(theme.background), image.cell(2, 0))
  }

  // A combining mark makes the cell a cluster, which is drawn apart from the row's plain text.
  @Test
  fun aClusterUnderTheCursorIsDrawnInTheCursorTextColor() {
    val image = render("e\u0301\u001b[1;1H")
    assertTrue(theme.cursorText in image.cell(0, 0))
  }

  @Test
  fun theCursorIsHollowWithoutFocus() {
    val image = render("", focused = false)
    assertTrue(theme.background in image.cell(0, 0))
  }

  @Test
  fun composingTextReplacesTheCursor() {
    val image = render("", composing = "あ")
    assertTrue(theme.composing in image.cell(0, 0))
    assertTrue(theme.cursor !in image.cell(0, 0))
  }

  @Test
  fun aSmallerScreenDropsOldRows() {
    render("\u001b[10;1Hlast")
    engine.resize(GridSize(40, 4), 10, 20)
    screen.update { engine.readFrame(false, it) }
    assertEquals(4, screen.rows.size)
  }

  @Test
  fun selectedCellsSwapTheirColors() {
    engine.resize(size, 10, 20)
    "ab\u001b[41mc\u001b[0m\u001b[5;1H".toByteArray().let { engine.feed(it, it.size) }
    engine.selectPress(GridPoint(1, 0, 12.0, 5.0), 1)
    engine.selectDrag(GridPoint(2, 0, 28.0, 5.0))
    val image = render("")
    fun topOf(x: Int) = image.getColor(((x + 0.5f) * glyphs.cellWidth).toInt(), 1) and 0xFFFFFF
    assertEquals(theme.background, topOf(0))
    assertEquals(theme.foreground, topOf(1))
    assertEquals(theme.foreground, topOf(2))
    assertTrue(theme.background in image.cell(1, 0))
    assertTrue(theme.ansi[1] in image.cell(2, 0))
  }

  @Test
  fun aNewThemeRepaintsTheScreenInItsColors() {
    render("a\u001b[41m \u001b[0m")
    engine.setTheme(Theme.LIGHT)
    val light = TerminalPainter(glyphs, Theme.LIGHT, 2f)
    screen.update { engine.readFrame(false, it) }
    val width = (size.cols * glyphs.cellWidth).toInt()
    val height = (size.rows * glyphs.cellHeight).toInt()
    val surface = Surface.makeRasterN32Premul(width, height)
    light.paint(surface.canvas, width.toFloat(), height.toFloat(), screen, "", true)
    System.getProperty("nikol.shots")?.let { directory ->
      File(directory, "painter-light.png").writeBytes(surface.makeImageSnapshot().encodeToData()!!.bytes)
    }
    val image = Bitmap().also {
      it.allocN32Pixels(width, height)
      surface.readPixels(it, 0, 0)
    }
    assertTrue(Theme.LIGHT.foreground in image.cell(0, 0))
    assertEquals(setOf(Theme.LIGHT.ansi[1]), image.cell(1, 0))
    assertEquals(setOf(Theme.LIGHT.cursor), image.cell(2, 0))
    assertEquals(setOf(Theme.LIGHT.background), image.cell(5, 3))
  }

  @Test
  fun drawsTheLightThemeForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    engine.setTheme(Theme.LIGHT)
    val light = TerminalPainter(glyphs, Theme.LIGHT, 2f)
    val colors = (0..7).joinToString("") { "\u001b[3${it}m$it" } + "\u001b[0m " + (0..7).joinToString("") { "\u001b[9${it}m$it" } + "\u001b[0m\r\n"
    val text = "~/src/nikol\r\n\u001b[32m❯\u001b[0m git status\r\n" + colors + "\u001b[7minverse\u001b[0m \u001b[2mfaint\u001b[0m selected text\r\n"
    text.toByteArray().let { engine.feed(it, it.size) }
    engine.selectPress(GridPoint(14, 3, 14 * glyphs.cellWidth.toDouble(), 3.5 * glyphs.cellHeight), 1)
    engine.selectDrag(GridPoint(21, 3, 22 * glyphs.cellWidth.toDouble(), 3.5 * glyphs.cellHeight))
    engine.selectRelease(GridPoint(21, 3, 22 * glyphs.cellWidth.toDouble(), 3.5 * glyphs.cellHeight))
    screen.update { engine.readFrame(true, it) }
    val width = (size.cols * glyphs.cellWidth).toInt()
    val height = (size.rows * glyphs.cellHeight).toInt()
    val surface = Surface.makeRasterN32Premul(width, height)
    light.paint(surface.canvas, width.toFloat(), height.toFloat(), screen, "にほん", true)
    File(directory, "painter-light-review.png").writeBytes(surface.makeImageSnapshot().encodeToData()!!.bytes)
  }

  // A solid image sent as the simulators lens's viewer sends a frame: raw RGB, placed at the cursor.
  private fun image(id: Int, cols: Int, rows: Int, rgb: Int): String {
    val width = cols * glyphs.cellWidth.toInt()
    val height = rows * glyphs.cellHeight.toInt()
    val pixels = ByteArray(width * height * 3) { index -> (rgb shr (16 - 8 * (index % 3)) and 0xFF).toByte() }
    val encoded = java.util.Base64.getEncoder().encodeToString(pixels)
    val chunks = encoded.chunked(4096)
    return chunks.mapIndexed { index, chunk ->
      val keys = if (index == 0) "a=T,f=24,i=$id,p=1,C=1,s=$width,v=$height,c=$cols,r=$rows," else ""
      "\u001b_G${keys}m=${if (index < chunks.lastIndex) 1 else 0};$chunk\u001b\\"
    }.joinToString("")
  }

  @Test
  fun drawsAKittyImageOverItsCellsAboveTheText() {
    engine.resize(size, glyphs.cellWidth.toInt(), glyphs.cellHeight.toInt())
    val red = 0xE02020
    // The cursor hidden, as the viewer hides it, since a cursor is drawn over images.
    val drawn = render("\u001b[?25l\u001b[2;3HXXXX\u001b[2;3H" + image(1, cols = 2, rows = 2, rgb = red))
    assertEquals(setOf(red), drawn.cell(2, 1))
    assertEquals(setOf(red), drawn.cell(3, 2))
    assertEquals(setOf(theme.background), drawn.cell(6, 1))
    assertEquals(setOf(theme.background), drawn.cell(2, 4))
    val cleared = render("\u001b_Ga=d,d=A,q=2\u001b\\")
    assertTrue(theme.foreground in cleared.cell(2, 1))
    assertEquals(setOf(theme.background), cleared.cell(3, 2))
  }
}
