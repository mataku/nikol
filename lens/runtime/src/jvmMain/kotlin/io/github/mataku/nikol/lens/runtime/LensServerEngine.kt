package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.lens.protocol.ANSWERED_HOST_FUNCTIONS
import io.github.mataku.nikol.lens.protocol.Answer
import io.github.mataku.nikol.lens.protocol.Failure
import io.github.mataku.nikol.lens.protocol.FrameException
import io.github.mataku.nikol.lens.protocol.FrameKind
import io.github.mataku.nikol.lens.protocol.HostCall
import io.github.mataku.nikol.lens.protocol.MODULE_CALL
import io.github.mataku.nikol.lens.protocol.OpenLens
import io.github.mataku.nikol.lens.protocol.decodeMessage
import io.github.mataku.nikol.lens.protocol.dispatchBody
import io.github.mataku.nikol.lens.protocol.encodeMessage
import io.github.mataku.nikol.lens.protocol.longAt
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs one lens in a lens server. Calls run on a thread of this engine and are waited for with a deadline, as in [QuickJsEngine]:
 * the host functions a lens calls run on that thread too, so that one that never returns, such as a read on a network mount that stopped answering, cannot hold the caller.
 */
class LensServerEngine(
  private val client: LensServerClient,
  host: LensHost,
  private val limits: LensLimits = LensLimits(),
  onServerEnded: () -> Unit = {},
  /** Runs once the lens has left the server, stopped or closed. */
  private val onReleased: () -> Unit = {},
) : LensEngine {
  private val calls = HostCalls(host)
  private val lens: Int
  private val incoming: Inbox

  @Volatile private var worker: Thread? = null
  private val thread = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "nikol-lens").apply { isDaemon = true }.also { worker = it }
  }

  // Set while a host function of the app runs, so that a call past its deadline tells an app that is stuck from a server that is.
  @Volatile private var inHostCall = false
  @Volatile private var stopped = false
  private val released = AtomicBoolean(false)
  private var modules: (String) -> String? = { null }

  override val isStopped: Boolean get() = stopped

  init {
    val (number, queue) = client.register { if (!stopped) onServerEnded() }
    lens = number
    incoming = queue
    val open = OpenLens(
      loadMillis = limits.loadMillis,
      memoryBytes = limits.memoryBytes,
      replyChars = limits.replyChars,
      outputChars = limits.outputChars,
      home = calls.answer("home", emptyList()) as? String,
      place = calls.answer("place", emptyList()) as? String,
    )
    client.send(FrameKind.OPEN, lens, encodeMessage(open))
  }

  /** Whether the lens's thread has ended and the server dropped the lens. */
  internal fun awaitReleased(millis: Long): Boolean = thread.awaitTermination(millis, TimeUnit.MILLISECONDS)

  fun memoryBytes(): Long = onThread(limits.callMillis) { awaitMemory() }.getOrDefault(0)

  private fun awaitMemory(): Long {
    client.send(FrameKind.MEMORY, lens, ByteArray(0))
    while (true) {
      val next = incoming.poll(limits.callMillis) ?: return 0
      val frame = (next as? Incoming.Received)?.frame ?: return 0
      if (frame.kind == FrameKind.MEMORY_USED && frame.body.size == 8) return longAt(frame.body, 0)
    }
  }

  override fun load(source: String, module: (String) -> String?): LensResult {
    if (stopped) return LensResult.Failed("the lens was stopped", stopped = true)
    modules = module
    return call(limits.loadMillis, failureStops = true) {
      client.send(FrameKind.LOAD, lens, source.encodeToByteArray())
      awaitReply()
    }
  }

  override fun dispatch(message: String, millis: Long?): LensResult {
    if (stopped) return LensResult.Failed("the lens was stopped", stopped = true)
    val limit = millis ?: limits.callMillis
    return call(limit, failureStops = false) {
      client.send(FrameKind.DISPATCH, lens, dispatchBody(limit, message))
      awaitReply()
    }
  }

  override fun close() {
    stopped = true
    release()
  }

  // Runs on the lens's thread: answers the host functions the lens calls until its reply comes.
  private fun awaitReply(): LensResult {
    while (true) {
      val next: Incoming = incoming.take()
      val frame = when (next) {
        Incoming.Ended -> return LensResult.Failed(SERVER_ENDED, stopped = true, serverEnded = true)
        Incoming.Blamed -> return LensResult.Failed(BLAMED, stopped = true)
        is Incoming.Received -> next.frame
      }
      // A lens stopped while this thread was held by a host function: nothing it asked for after that runs.
      if (released.get()) return LensResult.Failed("the lens was stopped", stopped = true)
      try {
        when (frame.kind) {
          FrameKind.OK -> {
            val reply = frame.body.decodeToString()
            return if (reply.length > limits.replyChars) {
              LensResult.Failed("the reply is larger than ${limits.replyChars} characters", stopped = false)
            } else {
              LensResult.Reply(reply)
            }
          }
          FrameKind.FAIL -> {
            val failure = decodeMessage<Failure>(frame.body)
            return LensResult.Failed(failure.message.take(limits.outputChars), failure.stopped)
          }
          FrameKind.CALL -> answer(decodeMessage<HostCall>(frame.body))
          FrameKind.POST -> {
            val post = decodeMessage<HostCall>(frame.body)
            if (post.name in ANSWERED_HOST_FUNCTIONS || post.name == MODULE_CALL) throw FrameException("a ${post.name} posted")
            inHost { calls.post(post.name, post.args) }
          }
          // A memory answer that came after its wait ran out.
          FrameKind.MEMORY_USED -> Unit
          else -> throw FrameException("a ${frame.kind} for a lens")
        }
      } catch (e: FrameException) {
        // Sent for this lens, so this lens stops while the others load again.
        stopped = true
        client.kill("sent what it should not for a lens: ${e.message}", blame = lens)
        return LensResult.Failed(BLAMED, stopped = true)
      }
    }
  }

  private fun answer(call: HostCall) {
    if (call.name != MODULE_CALL && call.name !in ANSWERED_HOST_FUNCTIONS) throw FrameException("a call of ${call.name.take(40)}")
    val value = inHost {
      if (call.name == MODULE_CALL) call.args.firstOrNull()?.let { runCatching { modules(it) }.getOrNull() } else calls.answer(call.name, call.args)
    }
    val json = when (value) {
      is String -> JsonPrimitive(value)
      is Boolean -> JsonPrimitive(value)
      else -> JsonNull
    }
    client.send(FrameKind.ANSWER, lens, encodeMessage(Answer(json)))
  }

  // A host function of the app, posted or answered, may not return, such as one that watches a folder on a network mount that stopped answering: that is not the server's fault.
  private inline fun <T> inHost(body: () -> T): T {
    inHostCall = true
    try {
      return body()
    } finally {
      inHostCall = false
    }
  }

  private fun call(millis: Long, failureStops: Boolean, body: () -> LensResult): LensResult {
    val result = onThread(millis + WATCHDOG_SLACK_MILLIS) {
      calls.startCall()
      body()
    }
    val outcome = result.getOrElse { error ->
      stopped = true
      if (error is TimeoutException) {
        val held = inHostCall
        // Released first, so that a thread woken from the host function finds the lens stopped before it takes what the lens posted after.
        release()
        if (held) {
          // The app's own host function does not return; the server is fine, so only this lens goes.
          worker?.interrupt()
        } else {
          client.kill("a lens did not answer within ${millis + WATCHDOG_SLACK_MILLIS} ms", blame = lens)
        }
        return LensResult.Failed("the lens ran longer than $millis ms and was stopped", stopped = true)
      }
      release()
      return LensResult.Failed("Nikol could not run the lens: $error".take(limits.outputChars), stopped = true)
    }
    if (outcome is LensResult.Failed && (outcome.stopped || failureStops)) {
      stopped = true
      release()
      return if (outcome.stopped) outcome else outcome.copy(stopped = true)
    }
    return outcome
  }

  // The server drops the lens, its frames are no longer routed here, and the thread ends once what runs on it returns.
  private fun release() {
    if (!released.compareAndSet(false, true)) return
    client.send(FrameKind.CLOSE, lens, ByteArray(0))
    client.unregister(lens)
    incoming.clear()
    incoming.end()
    thread.shutdown()
    onReleased()
  }

  private fun <T> onThread(millis: Long, body: () -> T): Result<T> {
    val future = try {
      thread.submit<T> { body() }
    } catch (e: RejectedExecutionException) {
      return Result.failure(e)
    }
    return try {
      Result.success(future.get(millis, TimeUnit.MILLISECONDS))
    } catch (e: TimeoutException) {
      Result.failure(e)
    } catch (e: ExecutionException) {
      Result.failure(e.cause ?: e)
    }
  }

  private companion object {
    const val WATCHDOG_SLACK_MILLIS = 1_000L
    const val SERVER_ENDED = "the lens server ended, so the lens will be loaded again"
    const val BLAMED = "the lens made its lens server misbehave, so Nikol ended the server and stopped the lens"
  }
}
