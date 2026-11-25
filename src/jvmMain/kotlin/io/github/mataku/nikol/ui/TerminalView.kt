package io.github.mataku.nikol.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.session.TerminalSession
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.Theme

private const val FONT_SIZE = 14f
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

@Composable
fun TerminalView(
  session: TerminalSession,
  glyphs: Glyphs,
  theme: Theme,
  probe: LatencyProbe?,
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current.density
  val inset = terminalInset()
  val screen = remember(session, glyphs) { ScreenRows(glyphs) }
  val painter = remember(glyphs, theme, density) { TerminalPainter(glyphs, theme, density) }
  val keys = remember(session) { KeyTranslator() }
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
      .pointerInput(Unit) { detectTapGestures { focusRequester.requestFocus() } },
  ) {
    if (frames < 0) return@Canvas
    drawIntoCanvas { painter.paint(it.nativeCanvas, size.width, size.height, screen, composition.text, focused, inset) }
    probe?.drawn()
  }
}
