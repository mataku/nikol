package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.protocol.FRAME_HEADER_BYTES
import io.github.mataku.nikol.lens.protocol.Frame
import io.github.mataku.nikol.lens.protocol.FrameException
import io.github.mataku.nikol.lens.protocol.FrameKind
import io.github.mataku.nikol.lens.protocol.Hello
import io.github.mataku.nikol.lens.protocol.LENS_SERVER_PROTOCOL_VERSION
import io.github.mataku.nikol.lens.protocol.MAX_FRAME_BODY_BYTES
import io.github.mataku.nikol.lens.protocol.SERVER_LENS
import io.github.mataku.nikol.lens.protocol.decodeFrameHeader
import io.github.mataku.nikol.lens.protocol.decodeMessage
import io.github.mataku.nikol.lens.protocol.encodeFrame
import java.io.DataInputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** The lens server could not be used: it did not start, did not say hello in time, or speaks another version. */
class LensServerUnavailable(message: String) : Exception(message)

/** A frame for a lens, or the end of the server, which every waiting lens is told of. */
internal sealed interface Incoming {
  class Received(val frame: Frame) : Incoming

  data object Ended : Incoming

  /** The server was ended for this lens's sake, such as when it piled up frames for it: the lens stops rather than loads again. */
  data object Blamed : Incoming
}

/**
 * The frames waiting for one lens, bounded by their bytes: the reader runs ahead of a lens that handles each host function in turn,
 * and a lens posting large arguments in a loop, or a server taken over, would otherwise fill the app's memory.
 */
internal class Inbox(private val maxBytes: Long) {
  private val queue = LinkedBlockingQueue<Incoming>()
  private val bytes = AtomicLong()

  /** False when the frame would put the lens over its bound, which only a misbehaving server reaches. */
  fun put(frame: Frame): Boolean {
    if (bytes.addAndGet(cost(frame)) > maxBytes) return false
    queue.put(Incoming.Received(frame))
    return true
  }

  fun end() = queue.put(Incoming.Ended)

  fun blame() = queue.put(Incoming.Blamed)

  fun take(): Incoming = queue.take().also(::taken)

  fun poll(millis: Long): Incoming? = queue.poll(millis, TimeUnit.MILLISECONDS)?.also(::taken)

  /** Drops what waits, so that nothing a stopped lens asked for runs after it stopped. */
  fun clear() {
    queue.clear()
    bytes.set(0)
  }

  private fun taken(incoming: Incoming) {
    if (incoming is Incoming.Received) bytes.addAndGet(-cost(incoming.frame))
  }

  // A frame costs memory of its own beside its body: counted by bodies alone, frames without one would pile up without end.
  private fun cost(frame: Frame): Long = FRAME_COST + frame.body.size

  companion object {
    const val FRAME_COST = 128L
  }
}

/**
 * The app's connection to one lens server: a reader thread routes its frames to each lens's queue, and a writer thread sends the frames lenses put in [send].
 * The server is untrusted, since a lens could take it over: a frame it should not send ends it.
 */
class LensServerClient(
  private val process: Process,
  private val log: (String) -> Unit = System.err::println,
  helloMillis: Long = HELLO_MILLIS,
  private val maxQueuedBytes: Long = MAX_QUEUED_BYTES,
) : AutoCloseable {
  private val input = DataInputStream(process.inputStream.buffered())
  private val output = process.outputStream.buffered()

  // Unbounded, so that a lens sending to a server that stopped reading waits on its own deadline rather than on a full pipe, which would hold every lens behind it.
  private val writes = LinkedBlockingQueue<ByteArray>()
  private val lenses = ConcurrentHashMap<Int, Registered>()

  private class Registered(val inbox: Inbox, val onEnded: () -> Unit)
  private val nextLens = AtomicInteger(SERVER_LENS)
  private val ended = AtomicBoolean(false)
  private val endListeners = CopyOnWriteArrayList<() -> Unit>()
  private val hello = LinkedBlockingQueue<Result<Hello>>(1)

  val pid: Long get() = process.pid()

  val isEnded: Boolean get() = ended.get()

  @Volatile private var blamedLens: Int? = null

  /** Whether the server was ended for one lens's sake, which stops that lens: an end the app can explain does not say the server itself is broken. */
  val endedForALens: Boolean get() = ended.get() && blamedLens != null

  init {
    Thread(::readFrames, "nikol-lens-server-reader").apply { isDaemon = true }.start()
    Thread(::writeFrames, "nikol-lens-server-writer").apply { isDaemon = true }.start()
    val said = hello.poll(helloMillis, TimeUnit.MILLISECONDS)
    val version = said?.getOrNull()?.version
    val sandboxFailure = said?.getOrNull()?.sandboxFailure
    if (version != LENS_SERVER_PROTOCOL_VERSION || sandboxFailure != null) {
      kill()
      throw LensServerUnavailable(
        when {
          said == null -> "the lens server did not start within $helloMillis ms"
          version == null -> "the lens server did not start: ${said.exceptionOrNull()?.message}"
          version != LENS_SERVER_PROTOCOL_VERSION -> "the lens server speaks version $version, not $LENS_SERVER_PROTOCOL_VERSION"
          else -> "the lens server could not enter its sandbox: ${sandboxFailure.orEmpty().take(MAX_SANDBOX_FAILURE_CHARS)}"
        },
      )
    }
  }

  /** Runs [listener] once the server ends, at once if it has. */
  fun onEnded(listener: () -> Unit) {
    endListeners += listener
    if (ended.get() && endListeners.remove(listener)) listener()
  }

  /** [onEnded] runs once if the server ends while the lens is registered, so that a lens that is not waiting on a call learns of it too. */
  internal fun register(onEnded: () -> Unit = {}): Pair<Int, Inbox> {
    val lens = nextLens.incrementAndGet()
    val inbox = Inbox(maxQueuedBytes)
    lenses[lens] = Registered(inbox, onEnded)
    if (ended.get()) inbox.end()
    return lens to inbox
  }

  internal fun unregister(lens: Int) {
    lenses.remove(lens)
  }

  internal fun send(kind: FrameKind, lens: Int, body: ByteArray) {
    if (!ended.get()) writes.put(encodeFrame(kind, lens, body))
  }

  /** Ends the server, such as when a lens in it stopped answering: every lens in it then fails with [LensResult.Failed.serverEnded]. */
  fun kill(reason: String? = null) = kill(reason, blame = null)

  /** Ends the server for [blame]'s sake: that lens stops, and every other lens loads again. */
  internal fun kill(reason: String?, blame: Int?) {
    if (blame != null && !ended.get()) blamedLens = blame
    reason?.let { log("lens server: $it") }
    process.destroyForcibly()
    end()
  }

  override fun close() = kill()

  private fun end() {
    if (!ended.compareAndSet(false, true)) return
    process.destroyForcibly()
    writes.put(ByteArray(0))
    val blamed = blamedLens
    for ((number, lens) in lenses) {
      if (number == blamed) {
        lens.inbox.blame()
        continue
      }
      lens.inbox.end()
      val _ = runCatching(lens.onEnded)
    }
    for (listener in endListeners) if (endListeners.remove(listener)) { val _ = runCatching(listener) }
  }

  private fun readFrames() {
    try {
      var first = true
      while (true) {
        val header = ByteArray(FRAME_HEADER_BYTES)
        input.readFully(header)
        val head = decodeFrameHeader(header, readByApp = true)
        val body = ByteArray(head.length)
        input.readFully(body)
        val frame = Frame(head.kind, head.lens, body)
        if (first != (frame.kind == FrameKind.HELLO)) throw FrameException("a ${frame.kind} frame ${if (first) "before" else "after"} hello")
        if (first) {
          hello.offer(Result.success(decodeMessage<Hello>(body)))
          first = false
          continue
        }
        // A frame for a lens already closed, such as a line it logged as it was closed, is dropped.
        val inbox = lenses[frame.lens]?.inbox ?: continue
        if (!inbox.put(frame)) {
          kill("piled up more than $maxQueuedBytes bytes for one lens", blame = frame.lens)
          return
        }
      }
    } catch (e: FrameException) {
      hello.offer(Result.failure(e))
      kill("sent what it should not: ${e.message}")
    } catch (e: IOException) {
      hello.offer(Result.failure(e))
      end()
    } catch (e: RuntimeException) {
      // Anything else the reader did not expect would otherwise end it quietly, and every lens would wait for its deadline.
      hello.offer(Result.failure(e))
      kill("could not be read: $e")
    }
  }

  private fun writeFrames() {
    try {
      while (true) {
        val bytes = writes.take()
        if (ended.get()) return
        output.write(bytes)
        if (writes.isEmpty()) output.flush()
      }
    } catch (e: IOException) {
      end()
    } catch (e: InterruptedException) {
      end()
    }
  }

  private companion object {
    const val HELLO_MILLIS = 5_000L
    const val MAX_SANDBOX_FAILURE_CHARS = 500

    // Two frames of the largest size, so that one large reply behind one large post still fits.
    const val MAX_QUEUED_BYTES = 2L * (MAX_FRAME_BODY_BYTES + Inbox.FRAME_COST)
  }
}
