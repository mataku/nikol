package io.github.mataku.nikol.ui.core

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.mataku.nikol.ui.core.view.ReorderDrag
import io.github.mataku.nikol.ui.core.view.ReorderMove
import io.github.mataku.nikol.ui.core.view.ReorderSlot
import io.github.mataku.nikol.ui.core.view.edgeScroll
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val REORDER_SLOP = 4.dp
private const val GIVE_WAY_MILLIS = 150

// Long enough for a lens to run the move and draw the new order; a lens that refused the move draws the old order meanwhile, which the hold would hide.
private const val HOLD_MILLIS = 1_000L
private val EDGE_ZONE = 32.dp
private val EDGE_STEP = 8.dp
private const val EDGE_STEP_MILLIS = 16L

/**
 * A drag to reorder a row or column, as state Compose draws from: the item following the pointer, and where the others give way to.
 * Remembered for one order of the items, so that a change of the items or their order ends a drag that a closed item or a new tree left behind.
 */
class ReorderState<K> internal constructor(slop: Float) {
  private val drag = ReorderDrag<K>(slop)

  var following by mutableStateOf<K?>(null)
    private set
  var pointerShift by mutableFloatStateOf(0f)
    private set
  var shifts by mutableStateOf<Map<K, Float>>(emptyMap())
    private set

  /** Whether the last drag ended in a move that the items have not taken yet. */
  var holding by mutableStateOf(false)
    private set

  /** The item just let go, still drawn at the pointer until its slide from there has taken over. */
  var landing by mutableStateOf<K?>(null)
    private set

  internal fun landed(key: K) {
    if (landing == key) landing = null
  }

  fun press(slots: List<ReorderSlot<K>>, at: Float): Boolean {
    landing = null
    return drag.press(slots, at)
  }

  /** The item that starts following the pointer with this move, if one does. */
  fun moveTo(at: Float): K? {
    val started = !drag.dragging
    val target = drag.target
    if (!drag.moveTo(at)) return null
    val key = drag.dragged ?: return null
    following = key
    pointerShift = drag.shiftOf(key)
    if (started || drag.target != target) shifts = drag.shifts() - key
    return key.takeIf { started }
  }

  fun release(): ReorderMove<K>? {
    val key = following ?: return drag.release()
    val move = drag.release()
    landing = key
    shifts = drag.shifts()
    following = null
    holding = move != null
    return move
  }

  fun cancel() {
    drag.cancel()
    shifts = emptyMap()
    following = null
    landing = null
    holding = false
  }
}

/** A [ReorderState] for [order], the keys of the items in the order they are drawn. */
@Composable
fun <K> rememberReorder(order: List<K>): ReorderState<K> {
  val slop = with(LocalDensity.current) { REORDER_SLOP.toPx() }
  val state = remember(order, slop) { ReorderState<K>(slop) }
  LaunchedEffect(state, state.holding) {
    if (!state.holding) return@LaunchedEffect
    delay(HOLD_MILLIS)
    state.cancel()
  }
  return state
}

/**
 * Draws the item [key] where the drag puts it: at the pointer while it follows it, above the others, and sliding to where it gives way otherwise.
 * [horizontal] says whether the items stand in a row rather than a column.
 */
@Composable
fun <K> Modifier.reorderItem(state: ReorderState<K>, key: K, horizontal: Boolean): Modifier {
  // Starting from where the item is meant to be, not 0, so that an item made again in the middle of a drag is not drawn back in its place for a frame.
  val shift = remember(state) { Animatable(state.shifts[key] ?: 0f) }
  val target = state.shifts[key] ?: 0f
  val follows = state.following == key
  val lands = state.landing == key
  LaunchedEffect(state, target, follows, lands) {
    if (follows) return@LaunchedEffect
    // The item stays drawn at the pointer through landing until the slide starts from there: an effect runs after the frame that a release recomposes, which would otherwise show the item back in its place.
    if (lands) {
      shift.snapTo(state.pointerShift)
      state.landed(key)
    }
    // animateTo asks for frames for its whole duration even when the value is already there, and each frame draws the whole window again.
    if (shift.value != target) shift.animateTo(target, tween(GIVE_WAY_MILLIS))
  }
  return zIndex(if (follows || lands) 1f else 0f).graphicsLayer {
    val at = if (state.following == key || state.landing == key) state.pointerShift else shift.value
    if (horizontal) translationX = at else translationY = at
  }
}

/**
 * Follows a drag with the primary button over the items that [slotsAt] gives for the place pressed, in the items' own coordinates.
 * Place it on the row or column that holds the items and before a [scroll] of it, which it adds to the pointer, and scrolls while the pointer is near an end.
 * [onStart] gets the item that starts following the pointer, and [onMove] the move a release makes.
 */
// One handler on the row rather than one per item: an item moved with graphicsLayer carries its own pointer coordinates along, so the pointer would seem to stand still over it.
fun <K> Modifier.reorderGesture(
  state: ReorderState<K>,
  horizontal: Boolean,
  scroll: ScrollState?,
  slotsAt: (Float) -> List<ReorderSlot<K>>,
  onStart: (K) -> Unit,
  onMove: (ReorderMove<K>) -> Unit,
): Modifier = pointerInput(state) {
  fun along(at: Offset) = if (horizontal) at.x else at.y
  val offset = { scroll?.value?.toFloat() ?: 0f }
  coroutineScope {
    val edge = scroll?.let { EdgeScroll(state, it, EDGE_ZONE.toPx(), EDGE_STEP.toPx(), this) }
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false)
      val pressed = along(down.position) + offset()
      if (!currentEvent.buttons.isPrimaryPressed || !state.press(slotsAt(pressed), pressed)) return@awaitEachGesture
      try {
        followDrag(down.id, state, ::along, offset, onStart, onMove) { pointer -> edge?.follow(pointer, (if (horizontal) size.width else size.height).toFloat()) }
      } finally {
        edge?.stop()
        if (state.following != null) state.cancel()
      }
    }
  }
}

/** Follows the pointer [id] until it is let go, which ends the drag with the move it made; [dragged] gets the pointer along the row on each move of a drag. */
private suspend fun <K> AwaitPointerEventScope.followDrag(
  id: PointerId,
  state: ReorderState<K>,
  along: (Offset) -> Float,
  offset: () -> Float,
  onStart: (K) -> Unit,
  onMove: (ReorderMove<K>) -> Unit,
  dragged: (Float) -> Unit,
) {
  while (true) {
    val change = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return
    if (!change.pressed) {
      if (state.following != null) change.consume()
      state.release()?.let(onMove)
      return
    }
    val pointer = along(change.position)
    state.moveTo(pointer + offset())?.let(onStart)
    if (state.following == null) continue
    change.consume()
    dragged(pointer)
  }
}

/** Scrolls [scroll] in steps while a drag holds the pointer near one of its ends, and moves the drag along with what scrolls under the pointer. */
private class EdgeScroll<K>(
  private val state: ReorderState<K>,
  private val scroll: ScrollState,
  private val zone: Float,
  private val step: Float,
  private val scope: kotlinx.coroutines.CoroutineScope,
) {
  private var pointer = 0f
  private var length = 0f
  private var job: Job? = null

  fun follow(pointer: Float, length: Float) {
    this.pointer = pointer
    this.length = length
    if (job?.isActive == true || edgeScroll(pointer, length, zone, step) == 0f) return
    job = scope.launch {
      while (state.following != null) {
        val by = edgeScroll(this@EdgeScroll.pointer, this@EdgeScroll.length, zone, step)
        if (by == 0f || scroll.scrollBy(by) == 0f) break
        state.moveTo(this@EdgeScroll.pointer + scroll.value)
        delay(EDGE_STEP_MILLIS)
      }
    }
  }

  fun stop() {
    job?.cancel()
  }
}
