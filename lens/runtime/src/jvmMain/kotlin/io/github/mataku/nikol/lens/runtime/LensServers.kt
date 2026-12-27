package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import java.io.IOException
import java.util.concurrent.TimeUnit

/** How many times a lens server may end within [RESTART_WINDOW_NANOS] before Nikol stops starting it again. */
private const val MAX_ENDS = 3
private val RESTART_WINDOW_NANOS = TimeUnit.MINUTES.toNanos(1)

/**
 * The lens servers lenses run in, each started when a lens first needs it and again after it ends: one for every lens without permissions,
 * and one for each lens with them, which ends with the last of that lens's engines.
 * A lens number is no boundary inside one process, so a lens with permissions runs alone, and a server taken over gets only the permissions of the lenses in it.
 * When a server cannot be used (it does not start, speaks another version, or ended [MAX_ENDS] times within a minute),
 * Nikol's own lenses run in the app as before, so that the sidebar stays, and the user's lenses that would run in it stop and say why:
 * a lens that keeps the server crashing must not take the app with it.
 */
class LensServers(
  private val start: () -> Process,
  private val log: (String) -> Unit = System.err::println,
  private val nanos: () -> Long = System::nanoTime,
  private val inApp: LensEngines = InAppEngines,
) : LensEngines, AutoCloseable {
  private val shared = Server(null)

  // Kept after a lens's server is closed, so that a lens that keeps ending its own server is still given up on; a key is one lens and its permissions, so the map grows only with the lenses the user has.
  // A server for one run of an action is forgotten with its engine, since each run has a key of its own and the map would grow with every run.
  private val own = HashMap<String, Server>()

  internal val ownServers: Int get() = synchronized(own) { own.size }

  // Read outside the locks: closing must not wait behind a server that is still starting, which may take up to its hello's limit, on the UI thread at Quit.
  @Volatile private var closed = false

  /** Why the server of the lenses without permissions is not used, or null while it is. */
  val reason: String? get() = shared.reason

  /** Starts the server of the lenses without permissions ahead of the first lens, on a thread of its own, so that the first lens does not wait for it to start. */
  fun startEarly() {
    Thread({ shared.current() }, "nikol-lens-server-start").apply { isDaemon = true }.start()
  }

  override fun create(host: LensHost, limits: LensLimits, bundled: Boolean, ownServer: String?, onServerEnded: () -> Unit): LensEngine {
    if (closed) return UnavailableEngine("Nikol is quitting")
    val server = if (ownServer == null) shared else synchronized(own) { own.getOrPut(ownServer) { Server(ownServer) } }
    return server.engine(host, limits, onServerEnded) ?: when {
      bundled -> inApp.create(host, limits, bundled = true, ownServer = null, onServerEnded = {})
      else -> UnavailableEngine("Nikol could not run the lens server, so only its own lenses run: ${server.reason}")
    }
  }

  override fun close() {
    closed = true
    shared.close()
    synchronized(own) { own.values.toList() }.forEach(Server::close)
  }

  // Each locked on its own, so that a lens's server waiting for its hello does not hold the loads of lenses in other servers.
  private inner class Server(private val key: String?) {
    // Written under the lock, read by close() without it.
    @Volatile private var client: LensServerClient? = null
    private val ends = ArrayDeque<Long>()
    private var unavailable: String? = null
    private var lastFailure: String? = null
    private var engines = 0

    val reason: String? @Synchronized get() = unavailable ?: lastFailure

    // The engine is made outside the lock, counted first, so that the server cannot be closed under it in between.
    fun engine(host: LensHost, limits: LensLimits, onServerEnded: () -> Unit): LensEngine? {
      val server = synchronized(this) { current()?.also { if (key != null) engines++ } } ?: return null
      var made = false
      try {
        return LensServerEngine(server, host, limits, onServerEnded, onReleased = ::released).also { made = true }
      } finally {
        if (!made) released()
      }
    }

    @Synchronized
    fun current(): LensServerClient? {
      client?.takeUnless { it.isEnded }?.let { return it }
      if (closed || unavailable != null) return null
      // An end the app explains, ended for one lens's sake, stopped that lens and is not counted: it does not say the server itself is broken.
      if (client?.endedForALens == true) {
        client = null
      } else if (client != null) {
        client = null
        if (countEnd()) return giveUp("the lens server ended $MAX_ENDS times within a minute")
      }
      return try {
        LensServerClient(start(), log).also { started ->
          client = started
          lastFailure = null
          if (closed) started.close()
        }
      } catch (e: LensServerUnavailable) {
        failedToStart(e.message ?: "the lens server did not start")
      } catch (e: IOException) {
        failedToStart("the lens server did not start: ${e.message}")
      }
    }

    // The shared server starts once, so a server that fails to start or speaks another version would do the same again and is not tried again.
    // A lens's own server starts each time its popup opens, where a hello late once on a busy machine would otherwise take the lens away for the rest of the launch.
    private fun failedToStart(why: String): LensServerClient? {
      if (key == null || countEnd()) return giveUp(why)
      lastFailure = why
      log("lens server: $why")
      return null
    }

    private fun countEnd(): Boolean {
      val now = nanos()
      ends.addLast(now)
      while (ends.isNotEmpty() && now - ends.first() > RESTART_WINDOW_NANOS) ends.removeFirst()
      return ends.size >= MAX_ENDS
    }

    // The shared server is never closed for want of lenses, so its count is not kept and its lock, which a start holds for up to the hello's limit, is not taken.
    private fun released() {
      if (key != null) synchronized(this) { releasedOwn() }
    }

    // Forgotten before it is closed, so that the next lens starts a new server rather than counting this end as a crash; one that already ended is left for the next lens to count.
    private fun releasedOwn() {
      engines--
      if (engines > 0) return
      if (key?.startsWith(ONE_RUN_SERVER) == true) synchronized(own) { own.remove(key) }
      val idle = client?.takeUnless { it.isEnded } ?: return
      client = null
      idle.close()
    }

    private fun giveUp(why: String): LensServerClient? {
      unavailable = why
      log("lens server: $why; Nikol's own lenses run in the app and the user's lenses that would run in it stop")
      return null
    }

    fun close() {
      // A client that a start under the lock makes after this point is closed there, as it sees closed set.
      client?.close()
    }
  }
}

/** The engine of a user's lens while the lens server cannot be used: it loads nothing and says why. */
private class UnavailableEngine(private val reason: String) : LensEngine {
  override val isStopped: Boolean = true

  override fun load(source: String, module: (String) -> String?): LensResult = LensResult.Failed(reason, stopped = true)

  override fun dispatch(message: String, millis: Long?): LensResult = LensResult.Failed(reason, stopped = true)

  override fun close() {}
}
