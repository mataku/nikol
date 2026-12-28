package io.github.mataku.nikol.lens.server

import com.dokar.quickjs.ModuleContent
import com.dokar.quickjs.ModuleImportType
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import com.dokar.quickjs.binding.define
import com.dokar.quickjs.moduleLoader
import io.github.mataku.nikol.lens.core.LENS_BOOTSTRAP
import io.github.mataku.nikol.lens.core.LENS_HOST_FUNCTIONS
import io.github.mataku.nikol.lens.core.LENS_HOST_GLOBAL
import io.github.mataku.nikol.lens.core.LENS_JS_STACK_BYTES
import io.github.mataku.nikol.lens.core.LENS_MAIN_NAME
import io.github.mataku.nikol.lens.core.NIKOL_EXPORTS
import io.github.mataku.nikol.lens.core.NIKOL_MODULE
import io.github.mataku.nikol.lens.core.isRefusedModule
import io.github.mataku.nikol.lens.core.lensModuleName
import io.github.mataku.nikol.lens.protocol.ANSWERED_HOST_FUNCTIONS
import io.github.mataku.nikol.lens.protocol.Answer
import io.github.mataku.nikol.lens.protocol.Failure
import io.github.mataku.nikol.lens.protocol.Frame
import io.github.mataku.nikol.lens.protocol.FrameException
import io.github.mataku.nikol.lens.protocol.FrameKind
import io.github.mataku.nikol.lens.protocol.HostCall
import io.github.mataku.nikol.lens.protocol.LENS_SERVER_JSON
import io.github.mataku.nikol.lens.protocol.MODULE_CALL
import io.github.mataku.nikol.lens.protocol.OpenLens
import io.github.mataku.nikol.lens.protocol.SERVER_LENS
import io.github.mataku.nikol.lens.protocol.decodeDispatch
import io.github.mataku.nikol.lens.protocol.decodeMessage
import io.github.mataku.nikol.lens.protocol.encodeMessage
import io.github.mataku.nikol.lens.protocol.longBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

// quickjs-kt 1.1.x on Kotlin/Native writes a pointer into a zero-length array when it turns an object result into Kotlin (allocArrayOfPointersTo in jsValueToKtValue.kt), and the bootstrap's last value is the nikol object: it must end on a value that is not an object.
private const val BOOTSTRAP = "$LENS_BOOTSTRAP\nundefined;\n"

private const val DISPATCH_CODE = "nikol.__dispatch(nikol_host.message())"
private const val ERROR_PREFIX = "{\"error\":"
private const val MAX_LOG_LINES_PER_CALL = 100
private const val MAX_LOG_LINE_CHARS = 1_000

// Posts are sent without waiting, so a lens posting in a loop would otherwise send frames as fast as it runs, far faster than the app handles them.
private const val MAX_POSTS_PER_CALL = 1_000

// quickjs-kt puts the Kotlin/Native stack into the message of a failed load, which says nothing about the lens.
private val NATIVE_FRAME = Regex("""\d+\s+\S+\s+0x[0-9a-f]+\s.*""")

/** Thrown from a host function when the app closed the lens while it waited for an answer, after the evaluation was interrupted. */
private class LensClosed : Exception("the lens was closed")

/**
 * Runs one lens at a time on a thread of its own, from the frames the reader routes to it.
 * Everything runs inside one runBlocking for the thread's whole life: on Kotlin/Native each runBlocking keeps about 32 bytes after a full collection.
 */
class LensWorker(private val output: FrameOutput) {
  val queue = FrameQueue()

  private var lens = SERVER_LENS
  private var open: OpenLens? = null
  private var js: QuickJs? = null
  private var dispatchCode: ByteArray? = null
  private var pendingMessage = ""
  private var linesThisCall = 0
  private var postsThisCall = 0
  private var closing = false

  fun run() {
    try {
      runBlocking {
        while (true) handle(queue.take())
      }
    } catch (e: PipeEnded) {
      platform.posix.exit(0)
    }
  }

  private suspend fun handle(frame: Frame) {
    if (frame.kind == FrameKind.OPEN) return open(frame)
    // Frames for a lens this worker no longer runs, such as an answer that crossed a close.
    if (frame.lens != lens) return
    when (frame.kind) {
      FrameKind.LOAD -> load(frame.body.decodeToString())
      FrameKind.DISPATCH -> {
        val (millis, message) = try {
          decodeDispatch(frame.body)
        } catch (e: FrameException) {
          return fail(e.message ?: "a malformed dispatch", stopped = false)
        }
        dispatch(millis, message)
      }
      FrameKind.CLOSE -> {
        drop()
        lens = SERVER_LENS
      }
      FrameKind.MEMORY -> output.write(FrameKind.MEMORY_USED, lens, longBytes(js?.memoryUsage?.memoryUsedSize ?: 0L))
      else -> Unit
    }
  }

  private fun open(frame: Frame) {
    drop()
    lens = frame.lens
    val settings = try {
      decodeMessage<OpenLens>(frame.body)
    } catch (e: FrameException) {
      return fail(e.message ?: "a malformed open", stopped = true)
    }
    open = settings
    js = try {
      create(settings)
    } catch (e: QuickJsException) {
      return fail("Nikol could not start the lens: ${e.message?.take(settings.outputChars)}", stopped = true)
    }
  }

  private suspend fun load(source: String) {
    val js = js ?: return fail("the lens was stopped", stopped = true)
    val settings = open ?: return
    val failed = evaluate(js, settings.loadMillis) {
      js.evaluate<Any?>(BOOTSTRAP, filename = "nikol-bootstrap.js")
      js.evaluate<Any?>(source, filename = LENS_MAIN_NAME, asModule = true)
      dispatchCode = js.compile(DISPATCH_CODE, filename = "nikol-dispatch.js")
    }
    if (closed()) return
    if (failed == null) {
      output.write(FrameKind.OK, lens, "{}".encodeToByteArray())
    } else {
      drop()
      fail(if (failed == STOPPED_FOR_TIME) "the lens took longer than ${settings.loadMillis} ms to load and was stopped" else failed, stopped = true)
    }
  }

  private suspend fun dispatch(millis: Long, message: String) {
    val js = js ?: return fail("the lens was stopped", stopped = true)
    val settings = open ?: return
    val code = dispatchCode ?: return fail("the lens is not loaded", stopped = false)
    pendingMessage = message
    var reply = ""
    val failed = evaluate(js, millis) { reply = js.evaluate<String>(code) }
    if (closed()) return
    when {
      failed == STOPPED_FOR_TIME -> {
        drop()
        fail("the lens ran longer than $millis ms and was stopped", stopped = true)
      }
      failed != null -> fail(failed, stopped = false)
      postsThisCall > MAX_POSTS_PER_CALL -> fail("the lens called Nikol more than $MAX_POSTS_PER_CALL times in one call, and the calls after those were left out", stopped = false)
      reply.length > settings.replyChars -> fail("the reply is larger than ${settings.replyChars} characters", stopped = false)
      reply.startsWith(ERROR_PREFIX) -> fail(errorText(reply, settings.outputChars), stopped = false)
      else -> output.write(FrameKind.OK, lens, reply.encodeToByteArray())
    }
  }

  // Null on success, STOPPED_FOR_TIME when the engine's own limit stopped the lens, or the error's text.
  private suspend fun evaluate(js: QuickJs, millis: Long, body: suspend () -> Unit): String? {
    linesThisCall = 0
    postsThisCall = 0
    js.evaluationTimeoutMillis = millis
    return try {
      body()
      null
    } catch (e: QuickJsInterruptedException) {
      STOPPED_FOR_TIME
    } catch (e: QuickJsException) {
      withoutNativeFrames((e.message ?: e.toString()).take(open?.outputChars ?: MAX_LOG_LINE_CHARS))
    }
  }

  // A lens closed while it waited for an answer ends here, without a reply: the app no longer waits for one.
  private fun closed(): Boolean {
    if (!closing) return false
    closing = false
    drop()
    lens = SERVER_LENS
    return true
  }

  private fun create(settings: OpenLens): QuickJs {
    val loader = moduleLoader {
      normalize { baseName, requested -> lensModuleName(baseName, requested) }
      load { name, type ->
        when {
          type != ModuleImportType.Js -> null
          name == NIKOL_MODULE -> ModuleContent.Source(NIKOL_EXPORTS)
          isRefusedModule(name) -> null
          else -> (ask(MODULE_CALL, listOf(name)) as? String)?.let(ModuleContent::Source)
        }
      }
    }
    return QuickJs.create(Dispatchers.Default, loader).apply {
      memoryLimit = settings.memoryBytes
      maxStackSize = LENS_JS_STACK_BYTES
      define(LENS_HOST_GLOBAL) {
        for (name in LENS_HOST_FUNCTIONS) {
          when (name) {
            "message" -> function(name) { pendingMessage }
            "home" -> function(name) { settings.home }
            "place" -> function(name) { settings.place }
            "log" -> function(name) { args -> log(args.joinToString(" ") { it.toString() }) }
            in ANSWERED_HOST_FUNCTIONS -> function(name) { args -> ask(name, args.strings()) }
            else -> function(name) { args -> post(name, args.strings()) }
          }
        }
      }
    }
  }

  private fun Array<Any?>.strings(): List<String?> = map { it as? String }

  private fun post(name: String, args: List<String?>) {
    if (++postsThisCall > MAX_POSTS_PER_CALL) return
    output.write(FrameKind.POST, lens, encodeMessage(HostCall(name, args)))
  }

  private fun ask(name: String, args: List<String?>): Any? {
    // A lens that caught the close and calls again: no answer would come, and the worker would wait for ever.
    if (closing) throw LensClosed()
    output.write(FrameKind.CALL, lens, encodeMessage(HostCall(name, args)))
    while (true) {
      val frame = queue.take()
      if (frame.lens != lens) continue
      when (frame.kind) {
        FrameKind.ANSWER -> {
          val value = decodeMessage<Answer>(frame.body).value as? JsonPrimitive ?: return null
          return if (value.isString) value.content else value.booleanOrNull
        }
        FrameKind.CLOSE -> {
          closing = true
          js?.interruptEvaluation()
          throw LensClosed()
        }
        // Nothing else is sent for a lens while it waits.
        else -> Unit
      }
    }
  }

  // A lens that logs in a loop would otherwise send a frame for every line.
  private fun log(line: String) {
    linesThisCall++
    val text = when {
      linesThisCall <= MAX_LOG_LINES_PER_CALL -> line.take(MAX_LOG_LINE_CHARS)
      linesThisCall == MAX_LOG_LINES_PER_CALL + 1 -> "(more lines of this call left out)"
      else -> return
    }
    output.write(FrameKind.POST, lens, encodeMessage(HostCall("log", listOf(text))))
  }

  private fun fail(message: String, stopped: Boolean) {
    output.write(FrameKind.FAIL, lens, encodeMessage(Failure(message, stopped)))
  }

  private fun drop() {
    js?.close()
    js = null
    dispatchCode = null
  }

  private fun errorText(reply: String, limit: Int): String = try {
    (LENS_SERVER_JSON.parseToJsonElement(reply) as? JsonObject)?.get("error")?.let { (it as? JsonPrimitive)?.content } ?: reply
  } catch (e: IllegalArgumentException) {
    reply
  }.take(limit)

  private fun withoutNativeFrames(message: String): String =
    message.lineSequence().takeWhile { !NATIVE_FRAME.matches(it.trim()) }.joinToString("\n").trim()

  private companion object {
    const val STOPPED_FOR_TIME = "\u0000stopped"
  }
}
