package io.github.mataku.nikol.ui

import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.vt.Frame
import io.github.mataku.nikol.vt.ImageLayer
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode

class TerminalPainter(private val glyphs: Glyphs, private val theme: Theme, private val density: Float) {
  private val paint = Paint()

  fun paint(canvas: Canvas, width: Float, height: Float, screen: ScreenRows, composing: String, focused: Boolean, inset: Float = 0f) {
    val frame = screen.frame
    fill(canvas, Rect.makeWH(width, height), opaque(frame?.background ?: theme.background))
    if (frame == null) return
    canvas.save()
    canvas.translate(inset, inset)
    if (frame.images.isEmpty()) {
      screen.rows.forEachIndexed { y, row -> if (row != null) drawRow(canvas, row, y * glyphs.cellHeight) }
    } else {
      // Images go between the passes that libghostty-vt's layers name: under the cell colors, between them and the text, and over the text.
      drawImages(canvas, frame, screen, ImageLayer.BELOW_BACKGROUND)
      screen.rows.forEachIndexed { y, row -> if (row != null) drawFills(canvas, row, y * glyphs.cellHeight) }
      drawImages(canvas, frame, screen, ImageLayer.BELOW_TEXT)
      screen.rows.forEachIndexed { y, row -> if (row != null) drawText(canvas, row, y * glyphs.cellHeight) }
      drawImages(canvas, frame, screen, ImageLayer.ABOVE_TEXT)
    }
    if (composing.isNotEmpty()) {
      drawComposing(canvas, frame, composing)
    } else if (frame.cursorVisible) {
      drawCursor(canvas, frame, screen.rows.getOrNull(frame.cursorY), focused)
    }
    canvas.restore()
  }

  private fun drawRow(canvas: Canvas, row: DrawnRow, top: Float) {
    drawFills(canvas, row, top)
    drawText(canvas, row, top)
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
      fill(canvas, Rect.makeXYWH(stroke.x * glyphs.cellWidth, y, glyphs.cellWidth, density), stroke.color)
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
    for ((blob, _) in row.texts) canvas.drawTextBlob(blob, 0f, top, colored(opaque(theme.cursorText)))
    for (cluster in row.clusters) {
      canvas.drawTextLine(cluster.line, cluster.x * glyphs.cellWidth, top + glyphs.ascent, paint)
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

  private companion object {
    const val FIRST_WIDE = 0x1100
  }
}
