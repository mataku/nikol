@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package io.github.mataku.nikol.server

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.free
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.createCleaner
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.value
import kotlinx.cinterop.StableRef
import platform.posix.pthread_cond_broadcast
import platform.posix.pthread_cond_destroy
import platform.posix.pthread_cond_init
import platform.posix.pthread_cond_t
import platform.posix.pthread_cond_wait
import platform.posix.pthread_create
import platform.posix.pthread_detach
import platform.posix.pthread_mutex_destroy
import platform.posix.pthread_mutex_init
import platform.posix.pthread_mutex_lock
import platform.posix.pthread_mutex_t
import platform.posix.pthread_mutex_unlock
import platform.posix.pthread_tVar

// A thread of its own for each blocking read: Dispatchers.IO caps its threads at 64, and every terminal blocks three.
// Returns whether the thread started. A body that throws ends its own thread only: uncaught, the exception would end the server, and every program with it.
fun startThread(body: () -> Unit): Boolean {
  val ref = StableRef.create(body)
  return memScoped {
    val thread = alloc<pthread_tVar>()
    val created = pthread_create(
      thread.ptr,
      null,
      staticCFunction { argument ->
        val stable = argument!!.asStableRef<() -> Unit>()
        val run = stable.get()
        stable.dispose()
        try {
          run()
        } catch (e: Throwable) {
          println("nikol-terminal-server: a thread failed: $e")
        }
        null
      },
      ref.asCPointer(),
    )
    if (created != 0) {
      ref.dispose()
      println("nikol-terminal-server: pthread_create failed: $created")
      return@memScoped false
    }
    pthread_detach(thread.value)
    true
  }
}

class Monitor {
  private val mutex = nativeHeap.alloc<pthread_mutex_t>().also { pthread_mutex_init(it.ptr, null) }
  private val condition = nativeHeap.alloc<pthread_cond_t>().also { pthread_cond_init(it.ptr, null) }

  // Freed once the monitor is collected rather than when its owner closes: the threads of a terminal are detached and may still be inside lock or await after close, and a monitor is collected only once no thread holds it.
  @Suppress("unused")
  private val cleaner = createCleaner(mutex to condition) { (mutex, condition) ->
    pthread_cond_destroy(condition.ptr)
    pthread_mutex_destroy(mutex.ptr)
    nativeHeap.free(condition)
    nativeHeap.free(mutex)
  }

  inline fun <T> locked(action: () -> T): T {
    lock()
    try {
      return action()
    } finally {
      unlock()
    }
  }

  fun lock() {
    pthread_mutex_lock(mutex.ptr)
  }

  fun unlock() {
    pthread_mutex_unlock(mutex.ptr)
  }

  fun await() {
    pthread_cond_wait(condition.ptr, mutex.ptr)
  }

  fun wakeAll() {
    pthread_cond_broadcast(condition.ptr)
  }
}

class WriteQueue(private val maxReplyBytes: Long) {
  private val monitor = Monitor()
  private val chunks = ArrayDeque<ByteArray>()
  private var pendingBytes = 0L
  private var stopped = false

  fun put(bytes: ByteArray) = monitor.locked {
    if (stopped || bytes.isEmpty()) return@locked
    chunks.addLast(bytes)
    pendingBytes += bytes.size
    monitor.wakeAll()
  }

  // Dropped while earlier bytes wait: output can ask faster than the program reads, and answers would pile up without end.
  fun reply(bytes: ByteArray) = monitor.locked {
    if (stopped || bytes.isEmpty() || pendingBytes + bytes.size > maxReplyBytes) return@locked
    chunks.addLast(bytes)
    pendingBytes += bytes.size
    monitor.wakeAll()
  }

  fun take(): ByteArray? = monitor.locked {
    while (chunks.isEmpty() && !stopped) monitor.await()
    if (stopped) return@locked null
    chunks.removeFirst()
  }

  fun written(count: Int) = monitor.locked { pendingBytes -= count }

  fun stop() = monitor.locked {
    stopped = true
    chunks.clear()
    monitor.wakeAll()
  }
}
