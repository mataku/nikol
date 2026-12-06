package io.github.mataku.nikol.lens

import java.io.IOException
import java.util.concurrent.TimeUnit

/** How many times the lens server may end within [RESTART_WINDOW_NANOS] before Nikol stops starting it again. */
private const val MAX_ENDS = 3
private val RESTART_WINDOW_NANOS = TimeUnit.MINUTES.toNanos(1)

/**
 * The lens server every lens runs in, started at once and again after it ends.
 * When it cannot be used (it does not start, speaks another version, or ended [MAX_ENDS] times within a minute),
 * Nikol's own lenses run in the app as before, so that the sidebar stays, and the user's lenses stop and say why:
 * a lens that keeps the server crashing must not take the app with it.
 */
class LensServers(
  private val start: () -> Process,
  private val log: (String) -> Unit = System.err::println,
  private val nanos: () -> Long = System::nanoTime,
  private val inApp: LensEngines = InAppEngines,
) : LensEngines, AutoCloseable {
  // Written under the lock, read by close() without it.
  @Volatile private var client: LensServerClient? = null
  private val ends = ArrayDeque<Long>()
  private var unavailable: String? = null

  // Read outside the lock: closing must not wait behind a server that is still starting, which may take up to its hello's limit, on the UI thread at Quit.
  @Volatile private var closed = false

  /** Why the lens server is not used, or null while it is. */
  val reason: String? @Synchronized get() = unavailable

  /** Starts the server ahead of the first lens, on a thread of its own, so that the first lens does not wait for it to start. */
  fun startEarly() {
    Thread({ current() }, "nikol-lens-server-start").apply { isDaemon = true }.start()
  }

  override fun create(host: LensHost, limits: LensLimits, bundled: Boolean, onServerEnded: () -> Unit): LensEngine {
    if (closed) return UnavailableEngine("Nikol is quitting")
    val server = current()
    return when {
      server != null -> LensServerEngine(server, host, limits, onServerEnded)
      bundled -> inApp.create(host, limits, bundled = true, onServerEnded = {})
      else -> UnavailableEngine("Nikol could not run the lens server, so only its own lenses run: $reason")
    }
  }

  @Synchronized
  private fun current(): LensServerClient? {
    client?.takeUnless { it.isEnded }?.let { return it }
    if (closed || unavailable != null) return null
    // An end the app explains, ended for one lens's sake, stopped that lens and is not counted: it does not say the server itself is broken.
    if (client?.endedForALens == true) {
      client = null
    } else if (client != null) {
      val now = nanos()
      ends.addLast(now)
      while (ends.isNotEmpty() && now - ends.first() > RESTART_WINDOW_NANOS) ends.removeFirst()
      client = null
      if (ends.size >= MAX_ENDS) return giveUp("the lens server ended $MAX_ENDS times within a minute")
    }
    // A server that fails to start or speaks another version would do the same again, so it is not tried again.
    return try {
      LensServerClient(start(), log).also { started ->
        client = started
        if (closed) started.close()
      }
    } catch (e: LensServerUnavailable) {
      giveUp(e.message ?: "the lens server did not start")
    } catch (e: IOException) {
      giveUp("the lens server did not start: ${e.message}")
    }
  }

  private fun giveUp(why: String): LensServerClient? {
    unavailable = why
    log("lens server: $why; Nikol's own lenses run in the app and the user's lenses stop")
    return null
  }

  override fun close() {
    closed = true
    // A client that a start under the lock makes after this point is closed there, as it sees closed set.
    client?.close()
  }
}

/** The engine of a user's lens while the lens server cannot be used: it loads nothing and says why. */
private class UnavailableEngine(private val reason: String) : LensEngine {
  override val isStopped: Boolean = true

  override fun load(source: String, module: (String) -> String?): LensResult = LensResult.Failed(reason, stopped = true)

  override fun dispatch(message: String, millis: Long?): LensResult = LensResult.Failed(reason, stopped = true)

  override fun close() {}
}
