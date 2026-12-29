package io.github.mataku.nikol.terminal.runtime.process

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/** Wakes a test waiting in [await] each time [ring] is called, after what it waits for may have changed. */
class Bell {
  private val lock = ReentrantLock()
  private val rung = lock.newCondition()
  private var rings = 0L

  fun ring() = lock.withLock {
    rings++
    rung.signalAll()
  }

  /** Whether [done] holds within [seconds]. */
  // [done] runs outside the lock, so that a slow check never holds up the thread that rings, and rings that come during one check wake it once.
  fun await(seconds: Long, done: () -> Boolean): Boolean {
    val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
    while (true) {
      val seen = lock.withLock { rings }
      if (done()) return true
      lock.withLock {
        while (rings == seen) {
          val left = until - System.nanoTime()
          if (left <= 0) return false
          rung.awaitNanos(left)
        }
      }
    }
  }
}

/** What a program wrote, collected on the thread that reads it, for a test to wait on until it holds a text. */
class AwaitedOutput {
  private val output = ByteArrayOutputStream()
  private val bell = Bell()

  val bytes: ByteArray get() = synchronized(output) { output.toByteArray() }
  val text: String get() = bytes.toString(Charsets.UTF_8)

  fun write(buffer: ByteArray, length: Int) {
    synchronized(output) { output.write(buffer, 0, length) }
    bell.ring()
  }

  /** Whether [done] holds for the text within [seconds]. */
  fun await(seconds: Long = 5, done: (String) -> Boolean): Boolean = bell.await(seconds) { done(text) }
}

/** Whether the process [pid] has ended within [seconds], or there was none. */
fun awaitGone(pid: Long, seconds: Long = 6): Boolean =
  ProcessHandle.of(pid).map { runCatching { it.onExit().get(seconds, TimeUnit.SECONDS) }.isSuccess }.orElse(true)

/** Makes a FIFO at [path], for a program to tell the test it reached a point: its write waits for the test's [readFifo], which waits for the write. */
fun makeFifo(path: Path) {
  check(ProcessBuilder("mkfifo", path.toString()).start().onExit().get(5, TimeUnit.SECONDS).exitValue() == 0) { "mkfifo $path failed" }
}

/** What a program writes to the FIFO [path], within [seconds]. */
// Read on a thread of its own rather than a pool's: a read nobody writes to stays blocked after the timeout and would take the pool's thread from later tests.
fun readFifo(path: Path, seconds: Long = 10): String {
  val read = CompletableFuture<String>()
  thread(name = "fifo-read", isDaemon = true) {
    val _ = runCatching { Files.readString(path) }.fold(read::complete, read::completeExceptionally)
  }
  return read.get(seconds, TimeUnit.SECONDS)
}

/** Lets a program that reads the FIFO [path], such as `: < path`, go on, once it has come to it within [seconds]. */
// Opened on a thread of its own for the reason [readFifo] reads on one.
fun releaseFifo(path: Path, seconds: Long = 10) {
  val opened = CompletableFuture<Unit>()
  thread(name = "fifo-release", isDaemon = true) {
    val _ = runCatching { Files.newOutputStream(path).close() }.fold(opened::complete, opened::completeExceptionally)
  }
  opened.get(seconds, TimeUnit.SECONDS)
}
