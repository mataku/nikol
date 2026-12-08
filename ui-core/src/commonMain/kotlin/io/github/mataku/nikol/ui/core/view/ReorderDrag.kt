package io.github.mataku.nikol.ui.core.view

/** One item of a row or column that can be reordered: where it starts along the row and how long it is, in the row's own coordinates. */
data class ReorderSlot<K>(val key: K, val start: Float, val size: Float) {
  val end: Float get() = start + size
  val middle: Float get() = start + size / 2
}

/**
 * How far a list [length] long scrolls in one step while a drag holds the pointer at [at] along it: toward an edge the pointer is within [zone] of,
 * by up to [most] at the edge and beyond it, and not at all elsewhere.
 */
fun edgeScroll(at: Float, length: Float, zone: Float, most: Float): Float = when {
  at < zone -> -most * ((zone - at) / zone).coerceAtMost(1f)
  at > length - zone -> most * ((at - (length - zone)) / zone).coerceAtMost(1f)
  else -> 0f
}

/** A finished drag: [key] goes right before [before], or to the end without one. */
data class ReorderMove<K>(val key: K, val before: K?)

/**
 * The drag of one item along a row of [ReorderSlot]s, in one axis.
 * The dragged item follows the pointer, and every item whose middle the dragged one's leading edge passed gives way toward where the dragged one came from.
 * A pointer that moves less than [slop] from its press is a click, not a drag.
 */
// The leading edge rather than the dragged item's middle: held at the end of the row, a wide item's middle never passes a narrow last item's middle, which could then not be passed at all.
class ReorderDrag<K>(private val slop: Float) {
  private var slots: List<ReorderSlot<K>> = emptyList()
  private var pressed = -1
  private var pressAt = 0f
  private var offset = 0f
  /** The place among the other items the dragged one would take if let go now, or -1 without a drag. */
  var target = -1
    private set
  private var dropped = false

  var dragging: Boolean = false
    private set

  /** The key of the item being dragged, or of the one dropped and waiting for the row to change. */
  val dragged: K? get() = if (dragging || dropped) slots[pressed].key else null

  /** Starts following a press at [at]; false when no slot is under it. */
  fun press(slots: List<ReorderSlot<K>>, at: Float): Boolean {
    reset()
    val index = slots.indexOfFirst { at >= it.start && at < it.end }
    if (index < 0) return false
    this.slots = slots
    pressed = index
    pressAt = at
    target = index
    return true
  }

  /** Follows the pointer to [at]; true once it is a drag. */
  fun moveTo(at: Float): Boolean {
    if (pressed < 0 || dropped) return false
    if (!dragging && kotlin.math.abs(at - pressAt) < slop) return false
    dragging = true
    val own = slots[pressed]
    offset = (at - pressAt).coerceIn(slots.first().start - own.start, slots.last().end - own.end)
    val start = own.start + offset
    val end = own.end + offset
    target = pressed - (0 until pressed).count { start < slots[it].middle } + (pressed + 1 until slots.size).count { end > slots[it].middle }
    return true
  }

  /** How far the item [key] is drawn from its place. */
  fun shiftOf(key: K): Float = shiftAt(slots.indexOfFirst { it.key == key })

  /** How far every item of the row is drawn from its place, by key; empty without a drag. */
  fun shifts(): Map<K, Float> = if (!dragging && !dropped) emptyMap() else slots.indices.associate { slots[it].key to shiftAt(it) }

  private fun shiftAt(index: Int): Float {
    if ((!dragging && !dropped) || index < 0) return 0f
    if (index == pressed) return offset
    val step = stepOf(pressed)
    return when {
      index in (pressed + 1)..target -> -step
      index in target until pressed -> step
      else -> 0f
    }
  }

  /**
   * Ends the drag: the move it made, or null when the item is back where it started.
   * After a move every item keeps being drawn where the move puts it, until the row changes and a new drag starts from it.
   */
  fun release(): ReorderMove<K>? {
    if (!dragging || target == pressed) {
      reset()
      return null
    }
    val others = slots.filterIndexed { index, _ -> index != pressed }
    val move = ReorderMove(slots[pressed].key, others.getOrNull(target)?.key)
    offset = if (target > pressed) ((pressed + 1)..target).sumOf { stepOf(it).toDouble() }.toFloat() else -(target until pressed).sumOf { stepOf(it).toDouble() }.toFloat()
    dragging = false
    dropped = true
    return move
  }

  fun cancel() = reset()

  // An item's length with the gap after it, or before it for the last item, so that slots spaced apart keep their spacing as they give way.
  private fun stepOf(index: Int): Float {
    val slot = slots[index]
    val gap = slots.getOrNull(index + 1)?.let { it.start - slot.end } ?: slots.getOrNull(index - 1)?.let { slot.start - it.end } ?: 0f
    return slot.size + gap
  }

  private fun reset() {
    slots = emptyList()
    pressed = -1
    offset = 0f
    target = -1
    dragging = false
    dropped = false
  }
}
