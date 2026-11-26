package io.github.mataku.nikol.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.session.TerminalSession
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.vt.Autoscroll
import io.github.mataku.nikol.vt.GridPoint
import io.github.mataku.nikol.vt.KeyMods
import io.github.mataku.nikol.vt.MouseAction
import io.github.mataku.nikol.vt.MouseButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.floor

private const val FONT_SIZE = 14f
private const val AUTOSCROLL_INTERVAL_MS = 50L
private val INSET = 8.dp

@Composable
fun rememberGlyphs(): Glyphs {
  val density = LocalDensity.current.density
  return remember(density) { Glyphs(FONT_SIZE * density) }
}

@Composable
fun terminalInset(): Float = with(LocalDensity.current) { INSET.toPx() }

fun Glyphs.gridFor(size: IntSize, inset: Float) = GridSize(
  ((size.width - 2 * inset) / cellWidth).toInt().coerceAtLeast(2),
  ((size.height - 2 * inset) / cellHeight).toInt().coerceAtLeast(2),
)

/** The engine measures cells in whole pixels, so positions are scaled to its cell size. */
fun Glyphs.pointAt(position: Offset, inset: Float): GridPoint {
  val cols = (position.x - inset) / cellWidth
  val rows = (position.y - inset) / cellHeight
  return GridPoint(floor(cols).toInt(), floor(rows).toInt(), cols.toDouble() * cellWidth.toInt(), rows.toDouble() * cellHeight.toInt())
}

private fun PointerKeyboardModifiers.toKeyMods(): Int =
  (if (isShiftPressed) KeyMods.SHIFT else 0) or
    (if (isCtrlPressed) KeyMods.CTRL else 0) or
    (if (isAltPressed) KeyMods.ALT else 0) or
    (if (isMetaPressed) KeyMods.SUPER else 0)

private fun PointerButton?.toMouseButton(): MouseButton? = when (this) {
  PointerButton.Primary -> MouseButton.LEFT
  PointerButton.Secondary -> MouseButton.RIGHT
  PointerButton.Tertiary -> MouseButton.MIDDLE
  else -> null
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TerminalView(
  session: TerminalSession,
  glyphs: Glyphs,
  theme: Theme,
  probe: LatencyProbe?,
  onCommand: (Command) -> Unit,
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current.density
  val inset = terminalInset()
  val screen = remember(session, glyphs) { ScreenRows(glyphs) }
  val painter = remember(glyphs, theme, density) { TerminalPainter(glyphs, theme, density) }
  val keys = remember(session) { KeyTranslator() }
  val wheel = remember(session) { WheelRows() }
  val composition = remember(session) { Composition { session.input(it.toByteArray()) } }
  val focusRequester = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  var frames by remember { mutableLongStateOf(0L) }
  var viewSize by remember { mutableStateOf(IntSize.Zero) }

  DisposableEffect(screen) { onDispose { screen.close() } }
  LaunchedEffect(session) { focusRequester.requestFocus() }
  LaunchedEffect(session, glyphs, viewSize) {
    if (viewSize != IntSize.Zero) session.resize(glyphs.gridFor(viewSize, inset), glyphs.cellWidth.toInt(), glyphs.cellHeight.toInt())
  }
  LaunchedEffect(screen) {
    var all = true
    while (true) {
      withFrameNanos {
        val start = System.nanoTime()
        val changed = screen.update(session::readFrame, all)
        probe?.frameRead(start, changed)
        frames++
      }
      all = false
      session.changed.receive()
    }
  }

  Canvas(
    modifier
      .onSizeChanged { viewSize = it }
      .focusRequester(focusRequester)
      .onFocusChanged {
        focused = it.isFocused
        if (!it.isFocused) keys.reset()
      }
      .onKeyEvent { event ->
        val awt = event.awtEventOrNull ?: return@onKeyEvent false
        shortcut(awt)?.let {
          onCommand(it)
          return@onKeyEvent true
        }
        when (val result = keys.translate(awt)) {
          is KeyTranslator.Result.Send -> {
            probe?.keyArrived()
            session.key(result.input)
            true
          }

          KeyTranslator.Result.Consumed -> true

          KeyTranslator.Result.Ignored -> false
        }
      }
      .terminalIme(composition) {
        val frame = screen.frame
        Rect(
          Offset(inset + (frame?.cursorX ?: 0) * glyphs.cellWidth, inset + (frame?.cursorY ?: 0) * glyphs.cellHeight),
          Size(glyphs.cellWidth, glyphs.cellHeight),
        )
      }
      .focusable()
      .pointerInput(session, glyphs, inset) {
        coroutineScope {
          var selecting = false
          var reporting: MouseButton? = null
          var last = GridPoint(0, 0, 0.0, 0.0)
          var ticker: Job? = null
          awaitPointerEventScope {
            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull() ?: continue
              val point = glyphs.pointAt(change.position, inset)
              val mods = event.keyboardModifiers.toKeyMods()
              when (event.type) {
                PointerEventType.Scroll -> session.wheel(wheel.rows(event.changes.sumOf { it.scrollDelta.y.toDouble() }.toFloat()), point, mods)

                PointerEventType.Press -> {
                  focusRequester.requestFocus()
                  val button = event.button.toMouseButton()
                  if (button != null && reporting == null && session.isMouseTracking && mods and KeyMods.SHIFT == 0) {
                    reporting = button
                    session.mouse(MouseAction.PRESS, button, mods, point)
                  } else if (button == MouseButton.LEFT && !selecting && reporting == null) {
                    selecting = true
                    session.selectPress(point, System.nanoTime())
                  }
                }

                PointerEventType.Move, PointerEventType.Enter, PointerEventType.Exit -> {
                  val held = reporting
                  when {
                    held != null -> session.mouse(MouseAction.MOTION, held, mods, point, anyButtonPressed = true)

                    selecting -> {
                      last = point
                      session.selectDrag(point)
                      if (session.autoscroll != Autoscroll.NONE && ticker?.isActive != true) {
                        ticker = launch {
                          while (session.autoscroll != Autoscroll.NONE) {
                            delay(AUTOSCROLL_INTERVAL_MS)
                            session.selectAutoscroll(last)
                          }
                        }
                      }
                    }

                    event.type == PointerEventType.Move && session.isMouseTracking -> session.mouse(MouseAction.MOTION, null, mods, point)
                  }
                }

                PointerEventType.Release -> {
                  val held = reporting
                  if (held != null && held == event.button.toMouseButton()) {
                    reporting = null
                    session.mouse(MouseAction.RELEASE, held, mods, point)
                  } else if (selecting && !event.buttons.isPrimaryPressed) {
                    selecting = false
                    ticker?.cancel()
                    session.selectRelease(point)
                  }
                }
              }
              event.changes.forEach { it.consume() }
            }
          }
        }
      },
  ) {
    if (frames < 0) return@Canvas
    drawIntoCanvas { painter.paint(it.nativeCanvas, size.width, size.height, screen, composition.text, focused, inset) }
    probe?.drawn()
  }
}
