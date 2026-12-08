@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package io.github.mataku.nikol.lens.server

import io.github.mataku.nikol.lens.protocol.Frame
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.convert
import kotlinx.cinterop.free
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.value
import platform.posix.pthread_attr_init
import platform.posix.pthread_attr_setstacksize
import platform.posix.pthread_attr_t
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
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.createCleaner

/** The stack of a worker thread. QuickJS's maxStackSize stays well below it: above it, deep recursion in a lens would overflow the thread and end the server instead of throwing. */
const val WORKER_STACK_BYTES = 16L * 1024 * 1024

/** Starts a detached thread with a stack of [stackBytes]; false when it could not start. A body that throws ends the server, since its state is then unknown. */
fun startThread(stackBytes: Long, body: () -> Unit): Boolean {
  val ref = StableRef.create(body)
  return memScoped {
    val attr = alloc<pthread_attr_t>()
    pthread_attr_init(attr.ptr)
    pthread_attr_setstacksize(attr.ptr, stackBytes.convert())
    val thread = alloc<pthread_tVar>()
    val created = pthread_create(
      thread.ptr,
      attr.ptr,
      staticCFunction { argument ->
        val stable = argument!!.asStableRef<() -> Unit>()
        val run = stable.get()
        stable.dispose()
        run()
        null
      },
      ref.asCPointer(),
    )
    if (created != 0) {
      ref.dispose()
      return@memScoped false
    }
    pthread_detach(thread.value)
    true
  }
}

class Monitor {
  private val mutex = nativeHeap.alloc<pthread_mutex_t>().also { pthread_mutex_init(it.ptr, null) }
  private val condition = nativeHeap.alloc<pthread_cond_t>().also { pthread_cond_init(it.ptr, null) }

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

// A blocking queue rather than a coroutine channel: a worker waits for an answer inside a host function, which cannot suspend, and a runBlocking per wait would keep memory on Kotlin/Native.
class FrameQueue {
  private val monitor = Monitor()
  private val frames = ArrayDeque<Frame>()

  fun put(frame: Frame) = monitor.locked {
    frames.addLast(frame)
    monitor.wakeAll()
  }

  fun take(): Frame = monitor.locked {
    while (frames.isEmpty()) monitor.await()
    frames.removeFirst()
  }
}
