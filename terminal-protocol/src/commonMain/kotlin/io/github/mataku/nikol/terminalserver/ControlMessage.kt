package io.github.mataku.nikol.terminalserver

data class WindowSize(val cols: Int, val rows: Int, val cellWidth: Int, val cellHeight: Int)

class TerminalColors(val foreground: Int, val background: Int, val cursor: Int, val palette: IntArray) {
  init {
    require(palette.size == PALETTE_SIZE) { "a palette has $PALETTE_SIZE colors" }
  }

  override fun equals(other: Any?): Boolean =
    other is TerminalColors && foreground == other.foreground && background == other.background && cursor == other.cursor && palette.contentEquals(other.palette)

  override fun hashCode(): Int = ((foreground * 31 + background) * 31 + cursor) * 31 + palette.contentHashCode()

  companion object {
    const val PALETTE_SIZE = 256
  }
}

// Raised whenever a message changes shape. Hello, the first two fields of Welcome, Keep and Shutdown keep their shape in every version:
// an app that finds a server of another version must still learn its versions, and leave it running or end it.
const val PROTOCOL_VERSION = 2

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
