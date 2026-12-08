package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import java.util.concurrent.CopyOnWriteArrayList

/** Starts the lens server that `jvmTest` builds, as the app will: with an empty environment, but for malloc's checks. */
object TestLensServers {
  val path: String = checkNotNull(System.getProperty("nikol.lensServer")) { "nikol.lensServer is not set" }

  /** Starts the server, after [wrapper] when given, a command that runs the server as its last arguments. */
  fun process(wrapper: List<String> = emptyList()): Process {
    val builder = ProcessBuilder(wrapper + listOf(path, "--parent", ProcessHandle.current().pid().toString())).redirectError(ProcessBuilder.Redirect.INHERIT)
    builder.environment().clear()
    // Under macOS's malloc checks, which stop the server on a heap overrun that would otherwise go unseen, such as quickjs-kt's with an object result.
    // MallocStackLogging, though it costs every allocation a stack record: with MallocGuardEdges and MallocScribble instead, or with neither, the tests passed with that overrun back in.
    builder.environment()["MallocStackLogging"] = "1"
    return builder.start()
  }

  fun start(): LensServerClient = LensServerClient(process())
}

/**
 * Lens servers started through LensServers, as the app starts them, so that a server killed for a lens's sake is started again for the next lens.
 * A server that ended for any other reason crashed: the app ends one only by SIGKILL (exit 137), and one ends on its own with 0.
 */
class TestServerPool : AutoCloseable {
  private val started = CopyOnWriteArrayList<Process>()
  val servers = LensServers(start = { TestLensServers.process().also(started::add) }, log = {})

  /** The exit values of the servers that crashed so far. */
  fun crashes(): List<Int> = started.filterNot { it.isAlive }.map { it.exitValue() }.filterNot { it == 0 || it == KILLED_BY_THE_APP }

  fun engine(host: LensHost, limits: LensLimits): LensEngine = servers.create(host, limits, bundled = false, ownServer = null) {}

  override fun close() = servers.close()

  private companion object {
    const val KILLED_BY_THE_APP = 128 + 9
  }
}
