@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.lens.server

import io.github.mataku.nikol.lens.server.sandbox.nikol_enter_landlock
import io.github.mataku.nikol.lens.server.sandbox.nikol_enter_sandbox
import io.github.mataku.nikol.lens.server.sandbox.nikol_enter_seccomp
import io.github.mataku.nikol.lens.server.tries.NIKOL_CONNECTS
import io.github.mataku.nikol.lens.server.tries.NIKOL_FORKS
import io.github.mataku.nikol.lens.server.tries.NIKOL_REACHES_EXEC
import io.github.mataku.nikol.lens.server.tries.NIKOL_READS
import io.github.mataku.nikol.lens.server.tries.NIKOL_READS_MEMORY
import io.github.mataku.nikol.lens.server.tries.NIKOL_SIGNALS
import io.github.mataku.nikol.lens.server.tries.NIKOL_STARTS
import io.github.mataku.nikol.lens.server.tries.NIKOL_STARTS_THREAD
import io.github.mataku.nikol.lens.server.tries.NIKOL_WRITES
import io.github.mataku.nikol.lens.server.tries.nikol_free_shared_int
import io.github.mataku.nikol.lens.server.tries.nikol_listen
import io.github.mataku.nikol.lens.server.tries.nikol_shared_int
import io.github.mataku.nikol.lens.server.tries.nikol_try_all
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.linux.PR_SET_NO_NEW_PRIVS
import platform.linux.prctl
import platform.posix._exit
import platform.posix.alarm
import platform.posix.close
import platform.posix.fork
import platform.posix.getpid
import platform.posix.unlink
import platform.posix.waitpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val WHY_BYTES = 512
private const val NOT_ENTERED = -1
private const val DEADLINE_SECONDS = 10u
private val EVERYTHING =
  (NIKOL_READS or NIKOL_WRITES or NIKOL_CONNECTS or NIKOL_STARTS or NIKOL_FORKS or NIKOL_SIGNALS or NIKOL_READS_MEMORY or NIKOL_STARTS_THREAD or NIKOL_REACHES_EXEC).toInt()

/** What the kernel lets a process do in the sandbox, tried in a child of the test. */
class SandboxTest {
  private val written = "/tmp/nikol-lens-sandbox-${getpid()}"

  @AfterTest
  fun deleteWritten() {
    unlink(written)
  }

  // The result of nikol_try_all in a child that entered the sandbox with [enter], which returns 0 once it did.
  private fun tried(enter: (CPointer<ByteVar>) -> Int): Int = memScoped {
    val port = alloc<IntVar>()
    val listener = nikol_listen(port.ptr)
    assertTrue(listener >= 0)
    val why = allocArray<ByteVar>(WHY_BYTES)
    val readable = "/etc/passwd".cstr.ptr
    val writable = written.cstr.ptr
    val worked = assertNotNull(nikol_shared_int())
    val test = getpid()
    val child = fork()
    if (child == 0) {
      // The Kotlin that calls enter could wait for a thread of the runtime, which the child does not have.
      alarm(DEADLINE_SECONDS)
      worked.pointed.value = if (enter(why) == 0) nikol_try_all(readable, writable, port.value, test) else NOT_ENTERED
      _exit(0)
    }
    val status = alloc<IntVar>()
    assertEquals(child, waitpid(child, status.ptr, 0))
    close(listener)
    val result = worked.pointed.value
    nikol_free_shared_int(worked)
    assertEquals(0, status.value, "how the child ended")
    result
  }

  // Without it, the tests below would also pass if every try failed for a reason of its own.
  @Test
  fun aProcessOutsideTheSandboxMayDoItAll() {
    assertEquals(EVERYTHING, tried { 0 })
  }

  @Test
  fun theSandboxLeavesOnlyThreads() {
    assertEquals(NIKOL_STARTS_THREAD.toInt(), tried { nikol_enter_sandbox(it, WHY_BYTES.convert()) })
  }

  // Each half on its own: the other would hide what one of them lets through.
  @Test
  fun theFilterAloneLeavesOnlyThreads() {
    assertEquals(
      NIKOL_STARTS_THREAD.toInt(),
      tried { why -> if (prctl(PR_SET_NO_NEW_PRIVS, 1, 0, 0, 0) == 0) nikol_enter_seccomp(why, WHY_BYTES.convert()) else -1 },
    )
  }

  // execve is still reached, but no file may be run.
  @Test
  fun landlockAloneTakesFilesProgramsTheNetworkAndSignals() {
    assertEquals(
      (NIKOL_FORKS or NIKOL_STARTS_THREAD or NIKOL_REACHES_EXEC).toInt(),
      tried { why -> if (prctl(PR_SET_NO_NEW_PRIVS, 1, 0, 0, 0) == 0) nikol_enter_landlock(why, WHY_BYTES.convert()) else -1 },
    )
  }
}
