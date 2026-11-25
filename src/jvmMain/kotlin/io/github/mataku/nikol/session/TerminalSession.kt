package io.github.mataku.nikol.session

import io.github.mataku.nikol.state.TerminalEvent
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.TerminalProcess
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.vt.Frame
import io.github.mataku.nikol.vt.KeyInput
import io.github.mataku.nikol.vt.RowData
import io.github.mataku.nikol.vt.TerminalEngine
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel

class TerminalSession(
  private val process: TerminalProcess,
  initialSize: GridSize,
  theme: Theme,
  private val events: (TerminalEvent) -> Unit,
) : AutoCloseable {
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

  fun input(bytes: ByteArray) = process.write(bytes)

  fun key(input: KeyInput): Boolean {
    val bytes = engine.encode(input)
    process.write(bytes)
    return bytes.isNotEmpty()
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

  private fun release() {
    engine.close()
    isReleased = true
  }
}
