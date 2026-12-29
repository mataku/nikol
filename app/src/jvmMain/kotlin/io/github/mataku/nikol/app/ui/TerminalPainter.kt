package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.opaque
import io.github.mataku.nikol.app.view.RowSpan
import io.github.mataku.nikol.app.view.ThumbRect
import io.github.mataku.nikol.app.view.matchSpans
import io.github.mataku.nikol.terminal.runtime.engine.Frame
import io.github.mataku.nikol.terminal.runtime.engine.ImageLayer
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode

class TerminalPainter(private val glyphs: Glyphs, private val theme: Theme, private val density: Float) {
  private val paint = Paint()
  private val matchColor = MATCH_ALPHA or (theme.ansi[YELLOW] and 0xFFFFFF)
  private val selectedColor = opaque(theme.ansi[BRIGHT_YELLOW])
  private val selectedText = opaque(if (brightness(theme.ansi[BRIGHT_YELLOW]) > HALF) 0x000000 else 0xFFFFFF)

  private class Marks(val matches: Map<Int, List<RowSpan>>, val selected: Map<Int, List<RowSpan>>)

  fun paint(canvas: Canvas, width: Float, height: Float, screen: ScreenRows, composing: String, focused: Boolean, inset: Float = 0f) {
    val frame = screen.frame
    fill(canvas, Rect.makeWH(width, height), opaque(frame?.background ?: theme.background))
    if (frame == null) return
    canvas.save()
    canvas.translate(inset, inset)
    val marks = marks(frame, screen)
    if (frame.images.isEmpty()) {
      screen.rows.forEachIndexed { y, row -> if (row != null) drawRow(canvas, row, y, marks) }
    } else {
      // Images go between the passes that libghostty-vt's layers name: under the cell colors, between them and the text, and over the text.
      drawImages(canvas, frame, screen, ImageLayer.BELOW_BACKGROUND)
      screen.rows.forEachIndexed { y, row ->
        if (row != null) {
          drawFills(canvas, row, y * glyphs.cellHeight)
          drawMarks(canvas, y, marks)
        }
      }
      drawImages(canvas, frame, screen, ImageLayer.BELOW_TEXT)
      screen.rows.forEachIndexed { y, row ->
        if (row != null) {
          drawText(canvas, row, y * glyphs.cellHeight)
          drawSelectedText(canvas, row, y, marks)
        }
      }
      drawImages(canvas, frame, screen, ImageLayer.ABOVE_TEXT)
    }
    if (composing.isNotEmpty()) {
      drawComposing(canvas, frame, composing)
    } else if (frame.cursorVisible) {
      drawCursor(canvas, frame, screen.rows.getOrNull(frame.cursorY), focused)
    }
    canvas.restore()
  }

  fun paintThumb(canvas: Canvas, screen: ScreenRows, thumb: ThumbRect, active: Boolean) {
    val color = (if (active) ACTIVE_THUMB_ALPHA else THUMB_ALPHA) or ((screen.frame?.foreground ?: theme.foreground) and 0xFFFFFF)
    val radius = thumb.width / 2
    canvas.drawRRect(RRect.makeXYWH(thumb.left, thumb.top, thumb.width, thumb.height, radius), colored(color))
  }

  private fun drawRow(canvas: Canvas, row: DrawnRow, y: Int, marks: Marks?) {
    val top = y * glyphs.cellHeight
    drawFills(canvas, row, top)
    drawMarks(canvas, y, marks)
    drawText(canvas, row, top)
    drawSelectedText(canvas, row, y, marks)
  }

  private fun marks(frame: Frame, screen: ScreenRows): Marks? {
    val found = frame.found ?: return null
    val cellsAt = { row: Int, col: Int -> screen.rows.getOrNull(row)?.cellsAt(col) ?: 1 }
    val selected = found.selected?.let { matchSpans(it, frame.cols, cellsAt) }.orEmpty()
    val matches = found.matches.filter { it != found.selected }.flatMap { matchSpans(it, frame.cols, cellsAt) }
    return Marks(matches.groupBy { it.row }, selected.groupBy { it.row })
  }

  private fun spanRect(span: RowSpan): Rect =
    Rect.makeLTRB(span.from * glyphs.cellWidth, span.row * glyphs.cellHeight, span.to * glyphs.cellWidth, (span.row + 1) * glyphs.cellHeight)

  private fun drawMarks(canvas: Canvas, y: Int, marks: Marks?) {
    if (marks == null) return
    marks.matches[y]?.forEach { fill(canvas, spanRect(it), matchColor) }
    marks.selected[y]?.forEach { fill(canvas, spanRect(it), selectedColor) }
  }

  // Drawn again in one color rather than in the cells' own, which may be as light as the selected match's fill.
  private fun drawSelectedText(canvas: Canvas, row: DrawnRow, y: Int, marks: Marks?) {
    val spans = marks?.selected?.get(y) ?: return
    val top = y * glyphs.cellHeight
    for (span in spans) {
      canvas.save()
      canvas.clipRect(spanRect(span))
      for ((blob, _) in row.texts) canvas.drawTextBlob(blob, 0f, top, colored(selectedText))
      for (cluster in row.clusters) canvas.drawTextLine(cluster.line, cluster.x * glyphs.cellWidth, top + glyphs.ascent, colored(selectedText))
      canvas.restore()
    }
  }

  private fun drawFills(canvas: Canvas, row: DrawnRow, top: Float) {
    for (fill in row.fills) {
      fill(canvas, Rect.makeLTRB(fill.from * glyphs.cellWidth, top, fill.to * glyphs.cellWidth, top + glyphs.cellHeight), fill.color)
    }
  }

  // Sized in the pixels libghostty-vt gives, not stretched to the cells, so that an image sent at its cells' size stays sharp.
  private fun drawImages(canvas: Canvas, frame: Frame, screen: ScreenRows, layer: ImageLayer) {
    val placed = frame.images.filter { it.layer == layer }
    if (placed.isEmpty()) return
    canvas.save()
    canvas.clipRect(Rect.makeWH(frame.cols * glyphs.cellWidth, frame.rows * glyphs.cellHeight))
    for (placement in placed) {
      val image = screen.images[placement.image] ?: continue
      val source = Rect.makeXYWH(placement.sourceX.toFloat(), placement.sourceY.toFloat(), placement.sourceWidth.toFloat(), placement.sourceHeight.toFloat())
      val left = placement.col * glyphs.cellWidth + placement.offsetX
      val top = placement.row * glyphs.cellHeight + placement.offsetY
      canvas.drawImageRect(image, source, Rect.makeXYWH(left, top, placement.width.toFloat(), placement.height.toFloat()), SamplingMode.LINEAR, null, true)
    }
    canvas.restore()
  }

  private fun drawText(canvas: Canvas, row: DrawnRow, top: Float) {
    for ((blob, color) in row.texts) canvas.drawTextBlob(blob, 0f, top, colored(color))
    for (cluster in row.clusters) {
      canvas.drawTextLine(cluster.line, cluster.x * glyphs.cellWidth, top + glyphs.ascent, colored(cluster.color))
    }
    for (stroke in row.strokes) {
      val y = if (stroke.strikethrough) top + glyphs.ascent * 0.65f else top + glyphs.ascent + 2f * density
      fill(canvas, Rect.makeXYWH(stroke.from * glyphs.cellWidth, y, (stroke.to - stroke.from) * glyphs.cellWidth, density), stroke.color)
    }
  }

  private fun drawCursor(canvas: Canvas, frame: Frame, row: DrawnRow?, focused: Boolean) {
    val left = frame.cursorX * glyphs.cellWidth
    val top = frame.cursorY * glyphs.cellHeight
    val box = Rect.makeXYWH(left, top, glyphs.cellWidth * (row?.cellsAt(frame.cursorX) ?: 1), glyphs.cellHeight)
    if (!focused) {
      colored(opaque(theme.cursor)).apply {
        mode = PaintMode.STROKE
        strokeWidth = density
      }
      canvas.drawRect(box.inflate(-density / 2), paint)
      paint.mode = PaintMode.FILL
      return
    }
    fill(canvas, box, opaque(theme.cursor))
    if (row == null) return
    canvas.save()
    canvas.clipRect(box)
    val text = opaque(theme.cursorText)
    for ((blob, _) in row.texts) canvas.drawTextBlob(blob, 0f, top, colored(text))
    for (cluster in row.clusters) {
      canvas.drawTextLine(cluster.line, cluster.x * glyphs.cellWidth, top + glyphs.ascent, colored(text))
    }
    canvas.restore()
  }

  private fun drawComposing(canvas: Canvas, frame: Frame, composing: String) {
    var x = frame.cursorX * glyphs.cellWidth
    val top = frame.cursorY * glyphs.cellHeight
    composing.codePoints().forEach { codepoint ->
      val width = glyphs.cellWidth * (if (codepoint < FIRST_WIDE) 1 else 2)
      fill(canvas, Rect.makeXYWH(x, top, width, glyphs.cellHeight), opaque(frame.background))
      val (font, _) = glyphs.resolve(codepoint, false)
      canvas.drawString(String(Character.toChars(codepoint)), x, top + glyphs.ascent, font, colored(opaque(theme.composing)))
      fill(canvas, Rect.makeXYWH(x, top + glyphs.cellHeight - density, width, density), opaque(theme.composing))
      x += width
    }
  }

  private fun fill(canvas: Canvas, rect: Rect, color: Int) {
    canvas.drawRect(rect, colored(color))
  }

  private fun colored(color: Int): Paint = paint.also { it.color = color }

  private fun brightness(rgb: Int): Float =
    (((rgb shr 16) and 0xFF) * RED_WEIGHT + ((rgb shr 8) and 0xFF) * GREEN_WEIGHT + (rgb and 0xFF) * BLUE_WEIGHT) / 255f

  private companion object {
    const val FIRST_WIDE = 0x1100
    const val YELLOW = 3
    const val BRIGHT_YELLOW = 11
    const val MATCH_ALPHA = 0x66000000
    const val THUMB_ALPHA = 0x59000000
    const val ACTIVE_THUMB_ALPHA = 0x99000000.toInt()
    const val HALF = 0.5f
    const val RED_WEIGHT = 0.299f
    const val GREEN_WEIGHT = 0.587f
    const val BLUE_WEIGHT = 0.114f
  }
}
