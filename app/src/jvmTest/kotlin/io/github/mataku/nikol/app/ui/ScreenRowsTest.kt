package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.NEEDS_MENLO
import io.github.mataku.nikol.terminal.runtime.engine.Frame
import io.github.mataku.nikol.terminal.runtime.engine.RowData
import io.github.mataku.nikol.terminal.runtime.engine.StyleFlags
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

@EnabledOnOs(OS.MAC, disabledReason = NEEDS_MENLO)
class ScreenRowsTest {
  private val glyphs = Glyphs(28f)
  private val screen = ScreenRows(glyphs)
  private val frame = Frame(cols = 8, rows = 1, cursorX = 0, cursorY = 0, cursorVisible = false, foreground = 0xFFFFFF, background = 0)

  @AfterTest
  fun close() {
    screen.close()
  }

  private fun row(text: String, flags: (Int) -> Int = { 0 }, fg: (Int) -> Int = { RowData.NO_COLOR }): RowData = RowData(frame.cols).apply {
    bg.fill(RowData.NO_COLOR)
    text.forEachIndexed { x, char ->
      codepoints[x] = char.code
      this.flags[x] = flags(x)
      this.fg[x] = fg(x)
    }
  }

  private fun draw(row: RowData): DrawnRow {
    screen.update { onRow ->
      onRow(0, row)
      frame
    }
    return screen.rows.single()!!
  }

  @Test
  fun neighbouringUnderlinedCellsShareOneLine() {
    val drawn = draw(row("abc de", flags = { if (it in 0..4) StyleFlags.UNDERLINE_MASK else 0 }))
    assertEquals(listOf(0 to 5), drawn.strokes.map { it.from to it.to })
  }

  @Test
  fun aLineEndsWhereItsColourOrItsCellsEnd() {
    val drawn = draw(
      row(
        "abcdefg",
        flags = { if (it == 3) StyleFlags.STRIKETHROUGH else StyleFlags.UNDERLINE_MASK },
        fg = { if (it < 2) 0xFF0000 else 0x00FF00 },
      ),
    )
    val underlines = drawn.strokes.filterNot { it.strikethrough }.map { it.from to it.to }
    val through = drawn.strokes.filter { it.strikethrough }.map { it.from to it.to }
    assertEquals(listOf(0 to 2, 2 to 3, 4 to 7), underlines)
    assertEquals(listOf(3 to 4), through)
  }

  @Test
  fun cellsOfOneFontAndColourAreDrawnAsOneRunWhereverTheyAre() {
    val drawn = draw(row("abcdefg", fg = { if (it % 2 == 0) 0xFF0000 else 0x00FF00 }))
    assertEquals(2, drawn.texts.size)
  }

  @Test
  fun anAsciiCharacterResolvesToTheSameGlyphEachTime() {
    assertSame(glyphs.resolve('a'.code, false), glyphs.resolve('a'.code, false))
    assertSame(glyphs.resolve('a'.code, true), glyphs.resolve('a'.code, true))
    assertNotSame(glyphs.resolve('a'.code, false).first, glyphs.resolve('a'.code, true).first)
  }
}
