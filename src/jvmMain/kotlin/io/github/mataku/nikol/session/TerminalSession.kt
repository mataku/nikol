package io.github.mataku.nikol.session

import io.github.mataku.nikol.input.PointerTarget
import io.github.mataku.nikol.state.TerminalEvent
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.PasteResult
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.TerminalProcess
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.vt.Autoscroll
import io.github.mataku.nikol.vt.Frame
import io.github.mataku.nikol.vt.GhosttyKey
import io.github.mataku.nikol.vt.MouseAction
import io.github.mataku.nikol.vt.MouseButton
import io.github.mataku.nikol.vt.GridPoint
import io.github.mataku.nikol.vt.KeyInput
import io.github.mataku.nikol.vt.RowData
import io.github.mataku.nikol.vt.TerminalEngine
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs
import kotlinx.coroutines.channels.ReceiveChannel

class TerminalSession(
  private val process: TerminalProcess,
  initialSize: GridSize,
  theme: Theme,
  private val events: (TerminalEvent) -> Unit,
) : PointerTarget,
  AutoCloseable {
  private val lock = Any()
  private val changes = Channel<Unit>(Channel.CONFLATED)
  private var size = initialSize
  private var exited = false
  private var closing = false

  private val engine = TerminalEngine(
    initialSize,
    theme,
    object : TerminalEngine.Events {
      override fun onReply(bytes: ByteArray) = process.write(bytes)

      override fun onStatus(status: ProgramStatus) = events(TerminalEvent.StatusReported(status))

      override fun onTitle(title: String) = events(TerminalEvent.TitleChanged(title))
    },
  )

  /** Only one view at a time may receive from it: a second receiver would steal signals. */
  val changed: ReceiveChannel<Unit> get() = changes

  @Volatile
  var isReleased = false
    private set

  fun start() = process.start(
    size,
    object : TerminalProcess.Listener {
      override fun onOutput(buffer: ByteArray, length: Int) {
        engine.feed(buffer, length)
        changes.trySend(Unit)
      }

      override fun onExit(code: Int) {
        val release = synchronized(lock) {
          exited = true
          closing
        }
        events(TerminalEvent.Exited(code))
        if (release) release()
      }
    },
  )

  fun input(bytes: ByteArray) {
    typed()
    process.write(bytes)
  }

  fun key(input: KeyInput): Boolean {
    val bytes = engine.encode(input)
    if (bytes.isNotEmpty()) typed()
    process.write(bytes)
    return bytes.isNotEmpty()
  }

  override val isMouseTracking: Boolean get() = engine.isMouseTracking

  /** Positive [rows] scroll down, toward newer output. */
  override fun wheel(rows: Int, at: GridPoint, mods: Int) {
    if (rows == 0) return
    when {
      engine.isMouseTracking -> {
        val button = if (rows < 0) MouseButton.WHEEL_UP else MouseButton.WHEEL_DOWN
        repeat(abs(rows)) { mouse(MouseAction.PRESS, button, mods, at) }
      }

      engine.isAlternateScroll -> repeat(abs(rows)) { key(KeyInput(if (rows < 0) GhosttyKey.ARROW_UP else GhosttyKey.ARROW_DOWN)) }

      else -> scroll(rows)
    }
  }

  override fun mouse(action: MouseAction, button: MouseButton?, mods: Int, at: GridPoint, anyButtonPressed: Boolean): Boolean {
    val bytes = engine.encodeMouse(action, button, mods, at, anyButtonPressed)
    if (bytes.isEmpty()) return false
    process.write(bytes)
    return true
  }

  override fun selectPress(at: GridPoint, timeNanos: Long) = changed { engine.selectPress(at, timeNanos) }

  override fun selectDrag(at: GridPoint) = changed { engine.selectDrag(at) }

  override fun selectRelease(at: GridPoint) = changed { engine.selectRelease(at) }

  override fun selectAutoscroll(at: GridPoint) = changed { engine.selectAutoscroll(at) }

  override val autoscroll: Autoscroll get() = engine.autoscroll

  fun selectedText(): String? = engine.selectedText()

  fun paste(text: String, allowUnsafe: Boolean): PasteResult =
    engine.paste(text, allowUnsafe).also { if (it == PasteResult.PASTED) typed() }

  /** Negative [rows] scroll up into the scrollback. */
  fun scroll(rows: Int) {
    if (rows == 0) return
    engine.scroll(rows)
    changes.trySend(Unit)
  }

  fun resize(newSize: GridSize, cellWidth: Int, cellHeight: Int) {
    val sizeChanged = synchronized(lock) { (newSize != size).also { size = newSize } }
    engine.resize(newSize, cellWidth, cellHeight)
    if (sizeChanged) process.resize(newSize)
    changes.trySend(Unit)
  }

  fun readFrame(all: Boolean, onRow: (y: Int, row: RowData) -> Unit): Frame = engine.readFrame(all, onRow)

  override fun close() {
    val release = synchronized(lock) {
      closing = true
      exited
    }
    if (release) release() else process.close()
  }

  private fun typed() {
    var moved = engine.clearSelection()
    if (!engine.isAtBottom) {
      engine.scrollToBottom()
      moved = true
    }
    if (moved) changes.trySend(Unit)
  }

  private fun changed(action: () -> Unit) {
    action()
    changes.trySend(Unit)
  }

  private fun release() {
    engine.close()
    isReleased = true
  }
}
