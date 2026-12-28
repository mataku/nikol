package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.test.support.macOnly
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The lens server is in a sandbox that takes files, programs, the network and other processes away from it, and says why when it cannot enter one. */
class LensServerSandboxTest {
  init {
    macOnly("it asks macOS what the sandbox it gives the server allows")
  }

  private val clients = mutableListOf<LensServerClient>()

  @AfterTest
  fun cleanUp() {
    clients.forEach { it.close() }
  }

  // Asks the kernel what the server's sandbox would answer, without the server trying: a server taken over would try, and this one never does.
  @Test
  fun theServerMayNotReachFilesProgramsTheNetworkOrOtherProcesses() {
    val client = TestLensServers.start().also { clients += it }
    val pid = client.pid.toInt()
    val home = System.getProperty("user.home")

    assertEquals(DENIED, Sandbox.check(pid, null))
    assertEquals(DENIED, Sandbox.check(pid, "file-read-data", "$home/.ssh/id_ed25519"))
    assertEquals(DENIED, Sandbox.check(pid, "file-read-data", "$home/.gitconfig"))
    assertEquals(DENIED, Sandbox.check(pid, "file-write-create", "/private/tmp/nikol-lens-server"))
    assertEquals(DENIED, Sandbox.check(pid, "process-exec*", "/bin/sh"))
    assertEquals(DENIED, Sandbox.check(pid, "process-fork", null))
    assertEquals(DENIED, Sandbox.check(pid, "network-outbound", null))
    assertEquals(DENIED, Sandbox.check(pid, "signal", null))
  }

  // Without it, the checks above would also pass if every answer were "denied".
  @Test
  fun aProcessOutsideASandboxIsAllowed() {
    val pid = ProcessHandle.current().pid().toInt()
    assertEquals(ALLOWED, Sandbox.check(pid, null))
    assertEquals(ALLOWED, Sandbox.check(pid, "file-read-data", "${System.getProperty("user.home")}/.gitconfig"))
  }

  // A process already in a sandbox may not enter another, which stands in for a macOS that refuses the call.
  @Test
  fun aServerThatCannotEnterItsSandboxSaysWhyAndIsNotUsed() {
    val failure = assertFailsWith<LensServerUnavailable> {
      LensServerClient(TestLensServers.process(listOf("/usr/bin/sandbox-exec", "-p", "(version 1)(allow default)"))).also { clients += it }
    }
    assertTrue("sandbox" in failure.message.orEmpty() && "Operation not permitted" in failure.message.orEmpty(), failure.message)
  }

  private object Sandbox {
    private val linker = Linker.nativeLinker()
    private val symbol = linker.defaultLookup().find("sandbox_check").orElseThrow()
    private val plain: MethodHandle = linker.downcallHandle(
      symbol,
      FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
    )
    private val withPath: MethodHandle = linker.downcallHandle(
      symbol,
      FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
      Linker.Option.firstVariadicArg(3),
    )

    /** 1 when the sandbox of [pid] denies [operation] (on [path], if given), 0 when it allows it; with no operation, whether [pid] is in a sandbox. */
    fun check(pid: Int, operation: String?, path: String? = null): Int = Arena.ofConfined().use { arena ->
      val name = operation?.let(arena::allocateFrom) ?: MemorySegment.NULL
      if (path == null) {
        plain.invoke(pid, name, FILTER_NONE or NO_REPORT) as Int
      } else {
        withPath.invoke(pid, name, FILTER_PATH or NO_REPORT, arena.allocateFrom(path)) as Int
      }
    }
  }

  private companion object {
    const val DENIED = 1
    const val ALLOWED = 0
    const val FILTER_NONE = 0
    const val FILTER_PATH = 1

    // Without it, every "denied" writes a report naming the path, such as the user's ssh key, to the system log.
    const val NO_REPORT = 0x40000000
  }
}
