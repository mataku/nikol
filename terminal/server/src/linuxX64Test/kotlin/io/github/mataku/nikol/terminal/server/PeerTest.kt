@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import io.github.mataku.nikol.terminal.server.system.nikol_accept
import io.github.mataku.nikol.terminal.server.system.nikol_listen
import io.github.mataku.nikol.terminal.server.system.nikol_peer
import io.github.mataku.nikol.terminal.server.tries.nikol_mark
import io.github.mataku.nikol.terminal.server.tries.nikol_start_peer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.posix.POLLIN
import platform.posix.SIGKILL
import platform.posix.close
import platform.posix.getpid
import platform.posix.getuid
import platform.posix.kill
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.unlink
import platform.posix.waitpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val FOLDER = "/tmp"
private const val DEADLINE_MILLIS = 5000
private const val ADMITTED = 0
private const val SANDBOXED = 1
private const val UNKNOWN = -1

/** Which peers the server takes for sandboxed, from the marks a sandbox leaves in `/proc`. */
class PeerTest {
  private val name = "nikol-peer-${getpid()}"
  private val path = "$FOLDER/$name"
  private val listener = nikol_listen(path)

  @AfterTest
  fun close() {
    close(listener)
    unlink(path)
  }

  private fun answerFor(mark: nikol_mark): Int = memScoped {
    val peer = nikol_start_peer(FOLDER, name, mark)
    // Below, -1 would name every process there is.
    assertTrue(peer > 0, "cannot fork")
    try {
      val waiting = alloc<pollfd>()
      waiting.fd = listener
      waiting.events = POLLIN.toShort()
      assertEquals(1, poll(waiting.ptr, 1u, DEADLINE_MILLIS), "the peer did not connect")
      val fd = nikol_accept(listener)
      if (mark == nikol_mark.NIKOL_ENDED) waitpid(peer, null, 0)
      val pid = alloc<IntVar>()
      val answer = nikol_peer(fd, pid.ptr)
      close(fd)
      if (mark != nikol_mark.NIKOL_ENDED) assertEquals(peer, pid.value)
      answer
    } finally {
      if (mark != nikol_mark.NIKOL_ENDED) {
        kill(peer, SIGKILL)
        waitpid(peer, null, 0)
      }
    }
  }

  @Test
  fun aPeerWithoutAMarkIsNotSandboxed() {
    assertTrue(listener >= 0)
    assertEquals(ADMITTED, answerFor(nikol_mark.NIKOL_UNMARKED))
  }

  @Test
  fun aPeerUnderNoNewPrivsIsSandboxed() {
    assertEquals(SANDBOXED, answerFor(nikol_mark.NIKOL_NO_NEW_PRIVS))
  }

  @Test
  fun aPeerWithOneThreadUnderNoNewPrivsIsSandboxed() {
    assertEquals(SANDBOXED, answerFor(nikol_mark.NIKOL_NO_NEW_PRIVS_IN_A_THREAD))
  }

  @Test
  fun aPeerRootConfinedWithoutNoNewPrivsIsSandboxed() {
    if (getuid() != 0u) return println("skipped: only root can leave these marks without no_new_privs")
    for (mark in listOf(nikol_mark.NIKOL_FILTER, nikol_mark.NIKOL_MOUNT_NAMESPACE, nikol_mark.NIKOL_FEWER_CAPABILITIES, nikol_mark.NIKOL_ANOTHER_ROOT)) {
      assertEquals(SANDBOXED, answerFor(mark), "$mark")
    }
  }

  @Test
  fun aPeerInANamespaceOfItsOwnIsSandboxed() {
    assertEquals(SANDBOXED, answerFor(nikol_mark.NIKOL_USER_NAMESPACE))
  }

  // Nothing is left in /proc to read. That its number was not given to another process meanwhile is not tried here.
  @Test
  fun aPeerThatEndedIsUnknown() {
    assertEquals(UNKNOWN, answerFor(nikol_mark.NIKOL_ENDED))
  }
}
