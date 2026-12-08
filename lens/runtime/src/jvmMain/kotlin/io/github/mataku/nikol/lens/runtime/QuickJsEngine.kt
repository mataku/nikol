package io.github.mataku.nikol.lens.runtime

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
import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.lens.core.NIKOL_EXPORTS
import io.github.mataku.nikol.lens.core.NIKOL_MODULE
import io.github.mataku.nikol.lens.core.isRefusedModule
import io.github.mataku.nikol.lens.core.lensModuleName
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Runs one lens in QuickJS through quickjs-kt.
 * Every call runs on one thread made with a known stack, which [QuickJs.maxStackSize] stays well below:
 * with the limit above the real stack, deep recursion in a lens would overflow the thread and end the JVM instead of throwing.
 */
class QuickJsEngine internal constructor(
  private val host: LensHost,
  private val limits: LensLimits,
  private val beforeCreate: () -> Unit,
) : LensEngine {
  constructor(host: LensHost, limits: LensLimits = LensLimits()) : this(host, limits, {})

  @Volatile private var worker: Thread? = null
  private val thread = Executors.newSingleThreadExecutor { runnable ->
    Thread(null, runnable, "nikol-lens", THREAD_STACK_BYTES).apply { isDaemon = true }.also { worker = it }
  }
  private val dispatcher = thread.asCoroutineDispatcher()

  private var modules: (String) -> String? = { null }
  private var pendingMessage = ""
  private val calls = HostCalls(host)
  private var dispatchCode: ByteArray? = null

  @Volatile private var stopped = false
  private val released = AtomicBoolean(false)

  private val quickJs: QuickJs = createOnThread()

  override val isStopped: Boolean get() = stopped

  internal fun awaitReleased(millis: Long): Boolean = thread.awaitTermination(millis, TimeUnit.MILLISECONDS)

  fun memoryBytes(): Long = onThread(limits.callMillis) { quickJs.memoryUsage.memoryUsedSize }.getOrDefault(0)

  override fun load(source: String, module: (String) -> String?): LensResult {
    if (stopped) return LensResult.Failed("the lens was stopped", stopped = true)
    modules = module
    return call(limits.loadMillis, failureStops = true) {
      quickJs.evaluate<Any?>(LENS_BOOTSTRAP, filename = "nikol-bootstrap.js")
      quickJs.evaluate<Any?>(source, filename = LENS_MAIN_NAME, asModule = true)
      dispatchCode = quickJs.compile("nikol.__dispatch(nikol_host.message())", filename = "nikol-dispatch.js")
      LensResult.Reply("{}")
    }
  }

  override fun dispatch(message: String, millis: Long?): LensResult {
    if (stopped) return LensResult.Failed("the lens was stopped", stopped = true)
    val code = dispatchCode ?: return LensResult.Failed("the lens is not loaded", stopped = false)
    return call(millis ?: limits.callMillis, failureStops = false) {
      pendingMessage = message
      val reply = quickJs.evaluate<String>(code)
      when {
        reply.length > limits.replyChars -> LensResult.Failed("the reply is larger than ${limits.replyChars} characters", stopped = false)
        reply.startsWith(ERROR_PREFIX) -> LensResult.Failed(errorText(reply), stopped = false)
        else -> LensResult.Reply(reply)
      }
    }
  }

  override fun close() {
    stopped = true
    release()
  }

  // QuickJS is closed on its own thread, queued behind what runs there, and the thread then ends: QuickJS may be used only from that thread, and quickjs-kt frees nothing on its own, so a lens stopped without this would keep its runtime and the memory it allocated.
  // A call stuck in native code keeps the close queued, and only then is the runtime left.
  private fun release() {
    if (!released.compareAndSet(false, true)) return
    val _ = runCatching { thread.submit { quickJs.close() } }
    thread.shutdown()
  }

  // A failed or late start leaves no thread behind: the QuickJS made after the wait ran out is closed on its thread, queued behind its making, and the thread then ends.
  private fun createOnThread(): QuickJs {
    val creating = thread.submit<QuickJs> {
      beforeCreate()
      createQuickJs()
    }
    try {
      return creating.get(limits.loadMillis, TimeUnit.MILLISECONDS)
    } catch (e: Exception) {
      thread.execute { val _ = creating.runCatching { get().close() } }
      thread.shutdown()
      throw (e as? ExecutionException)?.cause ?: e
    }
  }

  private fun createQuickJs(): QuickJs {
    val loader = moduleLoader {
      normalize { baseName, requested -> lensModuleName(baseName, requested) }
      load { name, type ->
        when {
          type != ModuleImportType.Js -> null
          name == NIKOL_MODULE -> ModuleContent.Source(NIKOL_EXPORTS)
          isRefusedModule(name) -> null
          else -> modules(name)?.let(ModuleContent::Source)
        }
      }
    }
    return QuickJs.create(dispatcher, loader).apply {
      memoryLimit = limits.memoryBytes
      maxStackSize = LENS_JS_STACK_BYTES
      define(LENS_HOST_GLOBAL) {
        function("message") { pendingMessage }
        for (name in LENS_HOST_FUNCTIONS - "message") {
          function(name) { args ->
            val strings = args.map { it as? String }
            when (name) {
              "log" -> calls.post(name, listOf(args.joinToString(" ") { it.toString() }))
              in ANSWERED -> calls.answer(name, strings)
              else -> calls.post(name, strings)
            }
          }
        }
      }
    }
  }

  private fun call(millis: Long, failureStops: Boolean, body: suspend () -> LensResult): LensResult {
    // The engine's own timeout stops JavaScript; the longer wait below also covers a host call or native code that never returns.
    val result = onThread(millis + WATCHDOG_SLACK_MILLIS) {
      calls.startCall()
      quickJs.evaluationTimeoutMillis = millis
      runBlocking { body() }
    }
    return result.getOrElse { error ->
      when (error) {
        is QuickJsInterruptedException, is TimeoutException -> {
          stopped = true
          quickJs.interruptEvaluation()
          if (error is TimeoutException) worker?.interrupt()
          release()
          LensResult.Failed("the lens ran longer than $millis ms and was stopped", stopped = true)
        }
        is QuickJsException -> {
          if (failureStops) {
            stopped = true
            release()
          }
          LensResult.Failed(error.message?.take(limits.outputChars) ?: error.toString(), stopped = failureStops)
        }
        else -> {
          stopped = true
          release()
          LensResult.Failed("Nikol could not run the lens: $error".take(limits.outputChars), stopped = true)
        }
      }
    }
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

  private fun errorText(reply: String): String = try {
    Json.parseToJsonElement(reply).jsonObject["error"]?.jsonPrimitive?.content ?: reply
  } catch (e: IllegalArgumentException) {
    reply
  }.take(limits.outputChars)

  private companion object {
    const val ERROR_PREFIX = "{\"error\":"
    const val THREAD_STACK_BYTES = 16L * 1024 * 1024
    const val WATCHDOG_SLACK_MILLIS = 1_000L
    // The host functions whose value the lens uses; home and place are values too.
    val ANSWERED = setOf("readTextFile", "listFolder", "readData", "writeData", "home", "place")
  }
}

/** Every lens in the app, in QuickJS here, as before the lens server; Nikol's own lenses run so when the lens server cannot be used. */
object InAppEngines : LensEngines {
  override fun create(host: LensHost, limits: LensLimits, bundled: Boolean, ownServer: String?, onServerEnded: () -> Unit): LensEngine = QuickJsEngine(host, limits)
}
