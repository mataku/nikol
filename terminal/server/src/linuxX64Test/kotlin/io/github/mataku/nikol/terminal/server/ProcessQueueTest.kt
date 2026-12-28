@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.SIGKILL
import platform.posix._exit
import platform.posix.fork
import platform.posix.kill
import platform.posix.pause
import platform.posix.waitpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val DEADLINE_MILLIS = 5000L

class ProcessQueueTest {
  private val queue = ProcessQueue().also { assertTrue(it.open()) }
  private val children = ArrayList<Int>()

  @AfterTest
  fun reap() = children.forEach {
    kill(it, SIGKILL)
    waitpid(it, null, 0)
  }

  private fun child(): Int {
    val pid = fork()
    if (pid == 0) {
      pause()
      _exit(0)
    }
    return pid.also { children += it }
  }

  private fun heard(): List<Pair<Int, Boolean>> = buildList { queue.await(DEADLINE_MILLIS) { pid, ended -> add(pid to ended) } }

  @Test
  fun anEndIsReportedOnce() {
    val pid = child()
    assertTrue(queue.watchProgram(pid))
    kill(pid, SIGKILL)
    assertEquals(listOf(pid to true), heard())
    queue.wake()
    assertEquals(emptyList(), heard())
  }

  @Test
  fun aForgottenProcessIsNotReported() {
    val forgotten = child()
    val watched = child()
    assertTrue(queue.watchShell(forgotten))
    assertTrue(queue.watchShell(watched))
    queue.forget(forgotten)
    kill(forgotten, SIGKILL)
    kill(watched, SIGKILL)
    assertEquals(listOf(watched to true), heard())
  }

  // Watched again each time it is looked at, a shell that ended but was not waited for would otherwise wake the server over and over.
  @Test
  fun aProcessThatEndedCannotBeWatchedEvenBeforeItIsWaitedFor() {
    val pid = child()
    assertTrue(queue.watchShell(pid))
    kill(pid, SIGKILL)
    assertEquals(listOf(pid to true), heard())
    assertFalse(queue.watchShell(pid))
  }
}
