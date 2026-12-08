package io.github.mataku.nikol.terminal.protocol

import kotlin.math.pow

data class WindowSize(val cols: Int, val rows: Int, val cellWidth: Int, val cellHeight: Int) {
  // Applied where the server decodes a size: a PTY takes 16 bits a side, and libghostty-vt would allocate a grid of whatever it is given.
  fun bounded(): WindowSize =
    WindowSize(cols.coerceIn(1, MAX_CELLS), rows.coerceIn(1, MAX_CELLS), cellWidth.coerceIn(0, MAX_CELL_PIXELS), cellHeight.coerceIn(0, MAX_CELL_PIXELS))

  companion object {
    const val MAX_CELLS = 4096
    const val MAX_CELL_PIXELS = 1024
  }
}

class TerminalColors(val foreground: Int, val background: Int, val cursor: Int, val palette: IntArray) {
  init {
    require(palette.size == PALETTE_SIZE) { "a palette has $PALETTE_SIZE colors" }
  }

  override fun equals(other: Any?): Boolean =
    other is TerminalColors && foreground == other.foreground && background == other.background && cursor == other.cursor && palette.contentEquals(other.palette)

  override fun hashCode(): Int = ((foreground * 31 + background) * 31 + cursor) * 31 + palette.contentHashCode()

  // Not a field the app sends: a new field would change the protocol's version, and an updated app would then leave a server that still runs programs kept from before.
  // The same rule as Theme.isDark in settings-core, which this module cannot reach; a test in the app checks the two agree.
  val isDark: Boolean get() = luminance(background) < DARK_BELOW

  companion object {
    const val PALETTE_SIZE = 256
    private const val DARK_BELOW = 0.5
  }
}

// Raised whenever a message changes shape. Hello, the first two fields of Welcome, Keep and Shutdown keep their shape in every version:
// an app that finds a server of another version must still learn its versions, and leave it running or end it.
const val PROTOCOL_VERSION = 2

const val FOLDER_HELD_EXIT = 3

data class RunningTerminal(val live: String, val pid: Int)

data class EndedTerminal(val live: String, val code: Int)

// Output and input are not messages here but a socket per terminal, handed over with Opened: on one shared stream a busy terminal would hold up every other.
sealed interface ControlMessage {
  data class Open(
    val id: Int,
    val size: WindowSize,
    val argv: List<String>,
    val environment: List<String>,
    val directory: String?,
    val fallbackDirectory: String?,
    val colors: TerminalColors,
  ) : ControlMessage

  data class Resize(val id: Int, val size: WindowSize) : ControlMessage

  data class Close(val id: Int) : ControlMessage

  /** The app holds terminal [id]'s socket from Opened or Attached, so the server may let go of its own copy. */
  data class Received(val id: Int) : ControlMessage

  data class ForegroundQuery(val request: Int, val id: Int) : ControlMessage

  data class Colors(val id: Int, val colors: TerminalColors) : ControlMessage

  data class Hello(val protocol: Int, val vtVersion: String) : ControlMessage

  data class Attach(val id: Int, val live: String, val size: WindowSize, val colors: TerminalColors) : ControlMessage

  data class Keep(val keep: Boolean) : ControlMessage

  data object Shutdown : ControlMessage

  /** Ends the kept terminal [live] that no app is attached to, for a tab that does not come back. */
  data class Discard(val live: String) : ControlMessage

  data class Welcome(val protocol: Int, val vtVersion: String, val running: List<RunningTerminal>, val ended: List<EndedTerminal>) : ControlMessage

  data class Opened(val id: Int, val pid: Int, val live: String) : ControlMessage

  // The terminal's snapshot comes first on its socket, [snapshotBytes] long, then its EventLog, [eventBytes] long, and then its output.
  data class Attached(val id: Int, val pid: Int, val snapshotBytes: Int, val eventBytes: Int) : ControlMessage

  data class Exited(val id: Int, val code: Int) : ControlMessage

  data class ForegroundAnswer(val request: Int, val group: Int, val name: String?, val isShell: Boolean) : ControlMessage
}

class ProtocolException(message: String) : Exception(message)

private fun luminance(rgb: Int): Double {
  fun linear(shift: Int): Double {
    val c = ((rgb shr shift) and 0xFF) / 255.0
    return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
  }
  return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
}
