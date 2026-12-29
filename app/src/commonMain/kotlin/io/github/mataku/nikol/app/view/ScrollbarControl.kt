package io.github.mataku.nikol.app.view

import io.github.mataku.nikol.terminal.runtime.engine.Scrollbar
import kotlin.math.roundToLong

/** Sizes in pixels: the strip at the right edge that takes the pointer, the thumb's width, the gap between the thumb and the right edge, the space kept above and below the track, and the shortest thumb. */
data class ScrollbarMetrics(val stripWidth: Float, val thumbWidth: Float, val edgeGap: Float, val margin: Float, val minThumb: Float)

data class ThumbRect(val left: Float, val top: Float, val width: Float, val height: Float)

class ScrollbarControl(
  private val metrics: ScrollbarMetrics,
  private val scrollTo: (row: Long) -> Unit,
  private val onChanged: () -> Unit = {},
) {
  private var width = 0f
  private var height = 0f
  private var position = Scrollbar.NONE
  private var hovered = false
  private var grab = 0f
  private var requested: Long? = null

  var dragging = false
    private set

  val active: Boolean get() = dragging || hovered

  private val trackTop: Float get() = metrics.margin
  private val trackLength: Float get() = height - 2 * metrics.margin

  fun resize(widthPx: Int, heightPx: Int) {
    width = widthPx.toFloat()
    height = heightPx.toFloat()
  }

  fun update(scrollbar: Scrollbar) {
    position = scrollbar
  }

  /** The bar takes the pointer only where it can show, so that without scrollback the strip selects and reports clicks like the rest of the view. */
  fun owns(x: Float, y: Float): Boolean = hasBar() && x >= width - metrics.stripWidth && x < width && y >= 0f && y < height

  /** Shown while the viewport is above the bottom or the pointer is on the bar; null when hidden. */
  fun thumb(): ThumbRect? {
    if (!hasBar()) return null
    if (!dragging && !hovered && position.offset >= position.lastOffset) return null
    val length = thumbLength()
    return ThumbRect(width - metrics.edgeGap - metrics.thumbWidth, thumbTop(length), metrics.thumbWidth, length)
  }

  fun hover(x: Float, y: Float) = setHovered(owns(x, y))

  fun leave() = setHovered(false)

  fun press(y: Float) {
    if (!hasBar()) return
    val length = thumbLength()
    val top = thumbTop(length)
    dragging = true
    requested = null
    if (y in top..top + length) {
      grab = y - top
    } else {
      grab = length / 2
      drag(y)
    }
    onChanged()
  }

  fun drag(y: Float) {
    if (!dragging || !hasBar()) return
    val travel = trackLength - thumbLength()
    val fraction = if (travel > 0) ((y - grab - trackTop) / travel).coerceIn(0f, 1f) else 0f
    val row = (fraction * position.lastOffset).roundToLong()
    if (row == requested) return
    requested = row
    scrollTo(row)
  }

  fun release() {
    if (!dragging) return
    dragging = false
    onChanged()
  }

  private fun hasBar(): Boolean = position.hasScrollback && trackLength >= metrics.minThumb

  private fun thumbLength(): Float = (trackLength * position.length / position.total).coerceIn(metrics.minThumb, trackLength)

  private fun thumbTop(length: Float): Float =
    trackTop + (trackLength - length) * (position.offset.coerceIn(0, position.lastOffset).toFloat() / position.lastOffset)

  private fun setHovered(value: Boolean) {
    if (hovered == value) return
    hovered = value
    onChanged()
  }
}
