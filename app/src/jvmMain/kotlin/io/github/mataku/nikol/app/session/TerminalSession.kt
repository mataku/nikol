package io.github.mataku.nikol.app.session

import io.github.mataku.nikol.terminal.runtime.engine.LinkTarget
import io.github.mataku.nikol.terminal.runtime.engine.Links
import io.github.mataku.nikol.app.delegation.SeenShell
import io.github.mataku.nikol.app.delegation.liveShellId
import io.github.mataku.nikol.app.delegation.seenShell
import io.github.mataku.nikol.platform.process.ProcessPlatform
import io.github.mataku.nikol.app.state.TerminalEvent
import io.github.mataku.nikol.app.state.TerminalProbe
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.PasteResult
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.protocol.asksForeground
import io.github.mataku.nikol.terminal.runtime.engine.Autoscroll
import io.github.mataku.nikol.terminal.runtime.engine.FindCount
import io.github.mataku.nikol.terminal.runtime.engine.Frame
import io.github.mataku.nikol.terminal.runtime.engine.GhosttyKey
import io.github.mataku.nikol.terminal.runtime.engine.MouseAction
import io.github.mataku.nikol.terminal.runtime.engine.MouseButton
import io.github.mataku.nikol.terminal.runtime.engine.GridPoint
import io.github.mataku.nikol.terminal.runtime.engine.KeyInput
import io.github.mataku.nikol.terminal.runtime.engine.RowData
import io.github.mataku.nikol.terminal.runtime.engine.TerminalEngine
import io.github.mataku.nikol.app.view.ViewedTerminal
import io.github.mataku.nikol.terminal.runtime.engine.SynchronizedOutput
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs
import kotlinx.coroutines.channels.ReceiveChannel

class TerminalSession(
  private val process: TerminalProcess,
  initialSize: GridSize,
  @Volatile private var theme: Theme,
  private val onResized: (size: GridSize, cellWidth: Int, cellHeight: Int) -> Unit = { _, _, _ -> },
  snapshot: ByteArray? = null,
  private val startMillis: (Int) -> Long? = { ProcessPlatform.current.startMillis(it) },
  private val mayChangeForeground: () -> Unit = {},
  private var cellWidth: Int = 0,
  private var cellHeight: Int = 0,
  private val events: (TerminalEvent) -> Unit,
) : ViewedTerminal,
  AutoCloseable {
  private val lock = Any()
  private val changes = Channel<Unit>(Channel.CONFLATED)

  // Touched only by the reader thread, which calls onOutput.
  private val synchronizedOutput = SynchronizedOutput()
  private var heldUntil: Long? = null
  private var heldOutputShown: ScheduledFuture<*>? = null
  var size = initialSize
    private set
  private var exited = false

  private val engine = TerminalEngine(
    initialSize,
    theme,
    object : TerminalEngine.Events {
      override fun onReply(bytes: ByteArray) = process.reply(bytes)

      override fun onPasted(bytes: ByteArray) = write(bytes)

      override fun onStatus(status: ProgramStatus) = emit(TerminalEvent.StatusReported(status))

      override fun onTitle(title: String) = emit(TerminalEvent.TitleChanged(title))

      override fun onDirectory(reported: String) = emit(TerminalEvent.DirectoryChanged(reported))

      override fun onPromptStarted() = emit(TerminalEvent.PromptStarted)
    },
    snapshot,
  ).also { if (cellWidth > 0 && cellHeight > 0) it.resize(initialSize, cellWidth, cellHeight) }

  @Volatile
  private var foreground: Pair<String, Boolean>? = null

  // Events of the output being fed, sent once it is fed, so that whether the shell is in front is asked once per chunk on the reader thread rather than by the store on the UI thread for each report, where it is a round trip to the terminal server.
  private var feedingThread: Thread? = null
  private val fed = ArrayList<TerminalEvent>()

  private fun emit(event: TerminalEvent) {
    if (Thread.currentThread() === feedingThread) fed += event else events(event)
  }

  private fun feed(buffer: ByteArray, length: Int) {
    feedingThread = Thread.currentThread()
    try {
      engine.feed(buffer, length)
    } finally {
      feedingThread = null
    }
    if (fed.isEmpty()) return
    val reports = fed.any { it is TerminalEvent.StatusReported && it.status.state != ProgramStatus.State.CLEAR }
    val shellInFront = reports && process.foreground()?.isShell == true
    fed.forEach { events(if (it is TerminalEvent.StatusReported) it.copy(shellInFront = shellInFront) else it) }
    fed.clear()
  }

  private val finding = AtomicBoolean(false)
  private val findWanted = AtomicBoolean(false)
  private var reportedCount: FindCount? = null

  override val changed: ReceiveChannel<Unit> get() = changes

  /** Call from one thread at a time. */
  fun checkForeground(): Foreground? {
    rememberShell()
    val current = process.foreground() ?: return null
    val shown = current.name to current.isShell
    if (shown == foreground) return current
    foreground = shown
    events(TerminalEvent.ForegroundChanged(current.name, current.isShell))
    return current
  }

  @Volatile
  private var shell: SeenShell? = null

  // Taken by the foreground check within a second of the shell starting, so that it is the shell's start time and not that of a process given its id later.
  private fun rememberShell(): SeenShell? {
    val pid = process.processId() ?: return null
    return seenShell(shell, pid, startMillis).also { shell = it }
  }

  /** The shell's process id, without asking the system for anything but the start time of that process; null once the id belongs to another process. */
  fun shellProcessId(): Int? = liveShellId(rememberShell(), startMillis)

  fun currentForeground(): Foreground? = process.foreground()

  fun directory(): String? = process.directory()

  fun probe(): TerminalProbe = TerminalProbe(process.directory(), process.foreground(), process.processId(), process.liveId())

  fun titleAndDirectory(): Pair<String, String> = engine.titleAndDirectory()

  @Volatile
  var isReleased = false
    private set

  // The cell size goes before the start, so that the server opens the terminal with it: a program that asks for the size in pixels at once would get it computed from 1x1 cells.
  fun start() = process.also {
    it.setTheme(theme)
    if (cellWidth > 0 && cellHeight > 0) it.resize(size, cellWidth, cellHeight)
  }.start(
    size,
    object : TerminalProcess.Listener {
      override fun onOutput(buffer: ByteArray, length: Int) {
        feed(buffer, length)
        if (synchronizedOutput.output(engine.isSynchronizedOutput, System.nanoTime())) {
          heldUntil = null
          // An update that ended in time needs no frame at its deadline: left to run, each update of an agent's screen would draw one more a second later, with nothing changed.
          heldOutputShown?.cancel(false)
          heldOutputShown = null
          changes.trySend(Unit)
        } else {
          showHeldOutputAtDeadline()
        }
      }

      override fun onExit(code: Int) {
        synchronized(lock) { exited = true }
        events(TerminalEvent.Exited(code))
      }
    },
  )

  override fun input(bytes: ByteArray) {
    typed()
    write(bytes)
  }

  override fun key(input: KeyInput): Boolean {
    val bytes = engine.encode(input)
    if (bytes.isNotEmpty()) typed()
    write(bytes)
    return bytes.isNotEmpty()
  }

  private fun write(bytes: ByteArray) {
    process.write(bytes)
    if (asksForeground(bytes)) mayChangeForeground()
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

  override fun linkAt(at: GridPoint): LinkTarget? = engine.linkCells(at)?.let { (cells, index) -> Links.at(cells, index) }

  fun setTheme(theme: Theme) = changed {
    this.theme = theme
    engine.setTheme(theme)
    process.setTheme(theme)
  }

  /** A null or empty [query] ends the search. */
  fun find(query: String?) {
    engine.find(query)
    synchronized(lock) { reportedCount = null }
    if (!query.isNullOrEmpty()) advanceFind()
    changes.trySend(Unit)
  }

  fun findStep(older: Boolean): Boolean = engine.findStep(older).also { if (it) changes.trySend(Unit) }

  fun selectedText(): String? = engine.selectedText()

  fun paste(text: String, allowUnsafe: Boolean): PasteResult =
    engine.paste(text, allowUnsafe).also { if (it == PasteResult.PASTED) typed() }

  /** Negative [rows] scroll up into the scrollback. */
  fun scroll(rows: Int) {
    if (rows == 0) return
    engine.scroll(rows)
    changes.trySend(Unit)
  }

  override fun scrollToRow(row: Long) {
    engine.scrollToRow(row)
    changes.trySend(Unit)
  }

  fun gridSize(): GridSize = synchronized(lock) { size }

  override fun resize(size: GridSize, cellWidth: Int, cellHeight: Int) {
    val sizeChanged = synchronized(lock) { (size != this.size).also { this.size = size } }
    engine.resize(size, cellWidth, cellHeight)
    if (sizeChanged || cellWidth != this.cellWidth || cellHeight != this.cellHeight) process.resize(size, cellWidth, cellHeight)
    this.cellWidth = cellWidth
    this.cellHeight = cellHeight
    onResized(size, cellWidth, cellHeight)
    changes.trySend(Unit)
  }

  override fun readFrame(all: Boolean, onRow: (y: Int, row: RowData) -> Unit): Frame = engine.readFrame(all, onRow).also { frame ->
    frame.found?.count?.let { count ->
      report(count)
      if (count.searching) advanceFind()
    }
  }

  override fun close() {
    if (synchronized(lock) { !exited }) process.close()
  }

  fun release() {
    close()
    engine.close()
    isReleased = true
  }

  private fun showHeldOutputAtDeadline() {
    val deadline = synchronizedOutput.deadline ?: return
    if (heldUntil == deadline) return
    heldUntil = deadline
    heldOutputShown?.cancel(false)
    heldOutputShown = HELD_OUTPUT.schedule({ changes.trySend(Unit) }, deadline - System.nanoTime(), TimeUnit.NANOSECONDS)
  }

  // Asked for again while it runs, it goes round once more, so that work a frame's feed found just as it stopped is not left undone.
  private fun advanceFind() {
    findWanted.set(true)
    if (finding.compareAndSet(false, true)) FIND.execute(::advanceFindUntilCaughtUp)
  }

  // While the scrollback is searched the total changes on nearly every step, so counts go out at most every FIND_REPORT_NANOS and once more at the end.
  private fun advanceFindUntilCaughtUp() {
    do {
      findWanted.set(false)
      try {
        var reportedAt = 0L
        while (true) {
          val count = engine.advanceFind() ?: break
          val now = System.nanoTime()
          if ((!count.searching || now - reportedAt >= FIND_REPORT_NANOS) && report(count)) {
            reportedAt = now
            changes.trySend(Unit)
          }
          if (!count.searching) break
        }
      } finally {
        finding.set(false)
      }
    } while (findWanted.get() && finding.compareAndSet(false, true))
  }

  private fun report(count: FindCount): Boolean {
    val changed = synchronized(lock) { (count != reportedCount).also { reportedCount = count } }
    if (changed) events(TerminalEvent.FindCounted(count))
    return changed
  }

  private fun typed() {
    if (engine.typed()) changes.trySend(Unit)
  }

  private fun changed(action: () -> Unit) {
    action()
    changes.trySend(Unit)
  }
}

private const val FIND_REPORT_NANOS = 100_000_000L

private val FIND: ExecutorService = Executors.newSingleThreadExecutor { task ->
  Thread(task, "nikol-find").apply { isDaemon = true }
}

private val HELD_OUTPUT = ScheduledThreadPoolExecutor(1) { task ->
  Thread(task, "nikol-held-output").apply { isDaemon = true }
}.apply { removeOnCancelPolicy = true }
