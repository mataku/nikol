package io.github.mataku.nikol.app.view

import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.engine.GridPoint
import kotlin.math.floor

data class CellRect(val x: Float, val y: Float, val width: Float, val height: Float)

data class CellMetrics(val width: Float, val height: Float, val inset: Float) {
  fun gridFor(widthPx: Int, heightPx: Int) = GridSize(
    ((widthPx - 2 * inset) / width).toInt().coerceAtLeast(2),
    ((heightPx - 2 * inset) / height).toInt().coerceAtLeast(2),
  )

  /** The engine measures cells in whole pixels, so positions are scaled to its cell size. */
  fun pointAt(x: Float, y: Float): GridPoint {
    val cols = (x - inset) / width
    val rows = (y - inset) / height
    return GridPoint(floor(cols).toInt(), floor(rows).toInt(), cols.toDouble() * width.toInt(), rows.toDouble() * height.toInt())
  }

  fun cellRect(col: Int, row: Int) = CellRect(inset + col * width, inset + row * height, width, height)
}
