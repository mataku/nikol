package io.github.mataku.nikol.terminal.runtime.server

/** Finds the terminal server an earlier launch left, or starts one, and remembers for the launch when neither can be used. */
class ServerLookup(
  private val find: () -> TerminalServerClient.Found,
  private val start: () -> TerminalServerClient,
  // The server tells no one when the earlier app has left it, nor when it lets go of the folder's lock, so a busy server and a held folder are asked again after a pause.
  @Suppress("SleepCall") private val pause: (Long) -> Unit = Thread::sleep,
) {
  private var client: TerminalServerClient? = null

  // Busy or of another version: asked once per launch rather than for each new tab, since each Welcome takes the server's list of ended terminals.
  @Volatile
  var unavailable = false
    private set

  // Not unavailable: no server listened, so none kept programs, and restoring must resume the agents rather than leave the tabs as saved.
  // Not tried again in the launch: restoring asks on the UI thread, and a server that did not greet would hold it for the whole Welcome timeout once more.
  private var startFailed = false

  @Synchronized
  fun alive(): TerminalServerClient? = client?.takeIf { it.isAlive }

  @Synchronized
  fun current(): TerminalServerClient? {
    alive()?.let { return it }
    if (unavailable || startFailed) return null
    // Busy for a moment after a quit that kept the programs, until the server sees the earlier app leave.
    // A held folder shares the busy server's budget of pauses rather than having its own, so that the UI thread waits no longer than before.
    var pauses = 0
    while (true) {
      when (val found = find()) {
        is TerminalServerClient.Found.Running -> return found.client.also { client = it }
        is TerminalServerClient.Found.OtherVersion -> {
          unavailable = true
          return null
        }
        TerminalServerClient.Found.None -> try {
          return start().also { client = it }
        } catch (_: TerminalServerClient.FolderHeld) {
          // Asked again from find: the server holding the folder may still be listening, with programs to keep.
        } catch (e: IllegalStateException) {
          System.err.println("nikol: cannot start the terminal server: ${e.message}")
          startFailed = true
          return null
        }
        TerminalServerClient.Found.Busy -> Unit
      }
      // Unavailable rather than failed: a server holds the folder, and may run programs kept from before that this launch cannot reach.
      if (pauses == BUSY_RETRIES) {
        unavailable = true
        return null
      }
      pauses++
      pause(BUSY_RETRY_MILLIS)
    }
  }

  private companion object {
    const val BUSY_RETRIES = 10
    const val BUSY_RETRY_MILLIS = 200L
  }
}
