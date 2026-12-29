package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.session.TerminalSession
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.LocalAlerts
import io.github.mataku.nikol.ui.core.mac.openLink
import io.github.mataku.nikol.ui.core.opaque
import io.github.mataku.nikol.terminal.runtime.engine.KeyMods
import io.github.mataku.nikol.terminal.runtime.engine.MouseButton
import io.github.mataku.nikol.app.view.CellMetrics
import io.github.mataku.nikol.app.view.ScrollbarMetrics
import io.github.mataku.nikol.app.view.TerminalViewState
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val AUTOSCROLL_INTERVAL_MS = 50L
internal const val UNFOCUSED_PANE_DIM = 0.4f
private val INSET = 8.dp

@Composable
fun rememberGlyphs(settings: Settings = Settings()): Glyphs {
  val density = LocalDensity.current.density
  return remember(density, settings.fontFamily, settings.fontSize) { Glyphs(settings.fontSize * density, settings.fontFamily) }
}

@Composable
fun terminalInset(): Float = with(LocalDensity.current) { INSET.toPx() }

fun Glyphs.cells(inset: Float) = CellMetrics(cellWidth, cellHeight, inset)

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
  takesFocus: Boolean = true,
  keyMap: KeyMap = KeyMap.DEFAULT,
  focusedPane: Boolean = true,
  dimmed: Boolean = false,
  onFocusPane: () -> Unit = {},
  onDropFiles: ((paths: List<String>) -> Unit)? = null,
  onTyped: () -> Unit = {},
  pressNanos: () -> Long = System::nanoTime,
) {
  val currentKeyMap by rememberUpdatedState(keyMap)
  val currentProbe by rememberUpdatedState(probe)
  val focusPane by rememberUpdatedState(onFocusPane)
  val dropFiles by rememberUpdatedState(onDropFiles)
  val typed by rememberUpdatedState(onTyped)
  val currentPressNanos by rememberUpdatedState(pressNanos)
  val dropTarget = remember { FileDropTarget { dropFiles?.invoke(it) } }
  val density = LocalDensity.current.density
  val alerts = LocalAlerts.current
  val cells = glyphs.cells(terminalInset())
  val screen = remember(session, glyphs) { ScreenRows(glyphs) }
  val painter = remember(glyphs, theme, density) { TerminalPainter(glyphs, theme, density) }
  var frames by remember { mutableLongStateOf(0L) }
  // The thumb stays clear of the half of a right pane's resize handle that lies over the terminal, so that a pane opened beside it does not take the thumb's drag.
  val scrollbar = with(LocalDensity.current) { ScrollbarMetrics(INSET.toPx(), Spacing.xs.toPx(), (PANE_HANDLE_WIDTH / 2).toPx(), Spacing.xs.toPx(), Spacing.xxl.toPx()) }
  val state = remember(session, cells, onCommand, scrollbar) {
    TerminalViewState(
      session,
      cells,
      onCommand,
      onKeySent = { currentProbe?.keyArrived() },
      onCompositionChanged = { frames++ },
      keyMap = { currentKeyMap },
      scrollbar = scrollbar,
      onScrollbarChanged = { frames++ },
      onFocusPane = { focusPane() },
      onOpenLink = { openLink(it.url, alerts, confirm = it.confirm) },
      onTyped = { typed() },
    )
  }
  SideEffect { state.focusedPane = focusedPane }
  val dim = remember(theme) { Color(opaque(theme.background)).copy(alpha = UNFOCUSED_PANE_DIM) }
  val focusRequester = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  var viewSize by remember { mutableStateOf(IntSize.Zero) }

  DisposableEffect(screen) { onDispose { screen.close() } }
  DisposableEffect(state) { onDispose { state.detach() } }
  LaunchedEffect(session, takesFocus) { if (takesFocus) focusRequester.requestFocus() }
  LaunchedEffect(state, viewSize) {
    if (viewSize != IntSize.Zero) state.resize(viewSize.width, viewSize.height)
  }
  LaunchedEffect(state, screen) {
    while (true) {
      withFrameNanos {
        val start = System.nanoTime()
        val changed = screen.update(state::readFrame)
        currentProbe?.frameRead(start, changed)
        frames++
      }
      state.changed.receive()
    }
  }

  Canvas(
    modifier
      .then(if (onDropFiles != null) Modifier.fileDropTarget(dropTarget) else Modifier)
      .onSizeChanged { viewSize = it }
      .focusRequester(focusRequester)
      .onFocusChanged {
        focused = it.isFocused
        if (!it.isFocused) state.focusLost()
      }
      .onKeyEvent { event -> event.awtEventOrNull?.let(state.keys::key) ?: false }
      .terminalIme(state.composition) { state.imeCursor().let { Rect(Offset(it.x, it.y), Size(it.width, it.height)) } }
      .focusable()
      .pointerInput(state) {
        val pointer = state.pointer
        coroutineScope {
          var ticker: Job? = null
          awaitPointerEventScope {
            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull() ?: continue
              val (x, y) = change.position
              val mods = event.keyboardModifiers.toKeyMods()
              when (event.type) {
                PointerEventType.Scroll -> pointer.scroll(event.changes.sumOf { it.scrollDelta.y.toDouble() }.toFloat(), cells.pointAt(x, y), mods)

                PointerEventType.Press -> {
                  focusRequester.requestFocus()
                  state.press(event.button.toMouseButton(), x, y, mods, currentPressNanos())
                }

                PointerEventType.Move -> state.move(x, y, mods)

                PointerEventType.Enter -> state.move(x, y, mods, crossingEdge = true)

                PointerEventType.Exit -> state.exit(x, y, mods)

                PointerEventType.Release -> state.release(event.button.toMouseButton(), x, y, mods)
              }
              if (pointer.needsAutoscroll && ticker?.isActive != true) {
                ticker = launch {
                  while (pointer.needsAutoscroll) {
                    delay(AUTOSCROLL_INTERVAL_MS)
                    pointer.autoscrollTick()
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
    drawIntoCanvas {
      painter.paint(it.skiaCanvas, size.width, size.height, screen, state.composition.text, focused, cells.inset)
      state.scrollbar.thumb()?.let { thumb -> painter.paintThumb(it.skiaCanvas, screen, thumb, state.scrollbar.active) }
    }
    if (dimmed) drawRect(dim)
    probe?.drawn()
  }
}
