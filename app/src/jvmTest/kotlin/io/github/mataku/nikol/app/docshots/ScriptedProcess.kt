package io.github.mataku.nikol.app.docshots

import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import java.util.concurrent.Executors

/**
 * A program that only draws [screen] for the size it is given, as a TUI redraws itself on a resize, and ignores what is typed.
 * It draws again on every resize rather than once, since the window settles its size after the first frame and libghostty-vt would rewrap the first drawing.
 */
class ScriptedProcess(private val program: String, private val directory: String, private val screen: (GridSize) -> String) : TerminalProcess {
  private val output = Executors.newSingleThreadExecutor { Thread(it, "doc-shots-output").apply { isDaemon = true } }

  @Volatile
  private var listener: TerminalProcess.Listener? = null

  override fun start(size: GridSize, listener: TerminalProcess.Listener) {
    this.listener = listener
    draw(size)
  }

  override fun resize(size: GridSize) = draw(size)

  private fun draw(size: GridSize) {
    val bytes = (CLEAR + screen(size)).toByteArray()
    output.execute { listener?.onOutput(bytes, bytes.size) }
  }

  override fun write(bytes: ByteArray) = Unit

  override fun close() {
    output.shutdownNow()
  }

  override fun foreground(): Foreground = Foreground(0, program, isShell = program == SHELL)

  override fun directory(): String = directory

  override fun processId(): Int? = null

  companion object {
    const val SHELL = "fish"
    private const val CLEAR = "\u001b[H\u001b[2J\u001b[3J"
  }
}
