package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.test.support.macOnly
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals

internal const val NEEDS_LENS_SERVER = "nikol-lens-server is built for macOS alone"

/** Starts the lens server that `jvmTest` builds, as the app will: with an empty environment, but for malloc's checks. */
object TestLensServers {
  val path: String
    get() {
      macOnly(NEEDS_LENS_SERVER)
      return checkNotNull(System.getProperty("nikol.lensServer")) { "nikol.lensServer is not set" }
    }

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

  /** Waits for the server started last to be gone, once its pipe closed, so that [crashes] knows how it ended. */
  fun awaitLastEnd() {
    started.lastOrNull()?.waitFor(5, TimeUnit.SECONDS)
  }

  fun engine(host: LensHost, limits: LensLimits): LensEngine = servers.create(host, limits, bundled = false, ownServer = null) {}

  override fun close() = servers.close()

  private companion object {
    const val KILLED_BY_THE_APP = 128 + 9
  }
}

/**
 * One [TestServerPool] for the tests of a class, as the app keeps one server for every lens without permissions: a server for each test would be started
 * and entered into its sandbox some seventy times for calls that take milliseconds. A test that stops or freezes the server itself starts one of its own instead.
 */
class SharedServerPool : AutoCloseable {
  private var pool = TestServerPool()
  private var used = false

  fun engine(host: LensHost, limits: LensLimits): LensEngine {
    used = true
    return pool.engine(host, limits)
  }

  /** Fails when a server crashed since the last check, and gives the tests after it new servers. */
  fun assertNoCrash() {
    val crashes = pool.crashes()
    // Servers that cannot be used stay so for good, and every later test would fail for the first one's reason.
    if (crashes.isNotEmpty() || pool.servers.reason != null) {
      pool.close()
      pool = TestServerPool()
    }
    // The server drops a closed lens on a thread of its own, so its crash there can come after the check of the test that closed it.
    assertEquals(emptyList(), crashes, "lens servers that crashed, by exit value, in this test or as the lenses of the one before were closed")
  }

  /** Checks once more, for the lenses the last test closed: one more lens takes the thread of a closed one, so its answer comes after that one was dropped. */
  override fun close() {
    // No lens was made where every test of the class was skipped.
    if (!used) return pool.close()
    try {
      val last = engine(QuietHost, LensLimits(loadMillis = 10_000))
      val answer = last.load("nikol.register({ render() { return null; } });")
      last.close()
      if ((answer as? LensResult.Failed)?.serverEnded == true) pool.awaitLastEnd()
      assertNoCrash()
    } finally {
      pool.close()
    }
  }
}
