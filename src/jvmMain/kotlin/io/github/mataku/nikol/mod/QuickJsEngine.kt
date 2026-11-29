package io.github.mataku.nikol.mod

import com.dokar.quickjs.ModuleContent
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import com.dokar.quickjs.binding.define
import com.dokar.quickjs.moduleLoader
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Runs one mod in QuickJS through quickjs-kt.
 * Every call runs on one thread made with a known stack, which [QuickJs.maxStackSize] stays well below:
 * with the limit above the real stack, deep recursion in a mod would overflow the thread and end the JVM instead of throwing.
 */
class QuickJsEngine(private val host: ModHost, private val limits: ModLimits = ModLimits()) : ModEngine {
  private val thread = Executors.newSingleThreadExecutor { runnable ->
    Thread(null, runnable, "nikol-mod", THREAD_STACK_BYTES).apply { isDaemon = true }
  }
  private val dispatcher = thread.asCoroutineDispatcher()

  private var modules: (String) -> String? = { null }
  private var pendingMessage = ""
  private var linesThisCall = 0
  private var dispatchCode: ByteArray? = null

  @Volatile private var stopped = false

  private val quickJs: QuickJs = onThread(limits.loadMillis) { createQuickJs() }.getOrThrow()

  val isStopped: Boolean get() = stopped

  fun memoryBytes(): Long = onThread(limits.callMillis) { quickJs.memoryUsage.memoryUsedSize }.getOrDefault(0)

  override fun load(source: String, module: (String) -> String?): ModResult {
    if (stopped) return ModResult.Failed("the mod was stopped", stopped = true)
    modules = module
    return call(limits.loadMillis, failureStops = true) {
      quickJs.evaluate<Any?>(BOOTSTRAP, filename = "nikol-bootstrap.js")
      quickJs.evaluate<Any?>(source, filename = MAIN, asModule = true)
      dispatchCode = quickJs.compile("nikol.__dispatch(nikol_host.message())", filename = "nikol-dispatch.js")
      ModResult.Reply("{}")
    }
  }

  override fun dispatch(message: String, millis: Long?): ModResult {
    if (stopped) return ModResult.Failed("the mod was stopped", stopped = true)
    val code = dispatchCode ?: return ModResult.Failed("the mod is not loaded", stopped = false)
    return call(millis ?: limits.callMillis, failureStops = false) {
      pendingMessage = message
      val reply = quickJs.evaluate<String>(code)
      when {
        reply.length > limits.replyChars -> ModResult.Failed("the reply is larger than ${limits.replyChars} characters", stopped = false)
        reply.startsWith(ERROR_PREFIX) -> ModResult.Failed(errorText(reply), stopped = false)
        else -> ModResult.Reply(reply)
      }
    }
  }

  override fun close() {
    if (!stopped) runCatching { thread.submit { quickJs.close() }.get(limits.callMillis, TimeUnit.MILLISECONDS) }
    stopped = true
    thread.shutdownNow()
  }

  private fun createQuickJs(): QuickJs {
    val loader = moduleLoader {
      normalize { baseName, requested -> moduleName(baseName, requested) }
      load { name ->
        when {
          name == NIKOL_MODULE -> ModuleContent.Source(NIKOL_EXPORTS)
          name.startsWith(REFUSED) -> null
          else -> modules(name)?.let(ModuleContent::Source)
        }
      }
    }
    return QuickJs.create(dispatcher, loader).apply {
      memoryLimit = limits.memoryBytes
      maxStackSize = MAX_JS_STACK_BYTES
      define(HOST_MODULE) {
        function("message") { pendingMessage }
        function("log") { args -> log(args.joinToString(" ") { it.toString() }) }
        function("readTextFile") { args -> guarded(null) { (args.getOrNull(0) as? String)?.let(host::readTextFile) } }
        function("listFolder") { args -> guarded(null) { (args.getOrNull(0) as? String)?.let(host::listFolder) } }
        function("watchFolder") { args -> guarded(Unit) { (args.getOrNull(0) as? String)?.let(host::watchFolder) } }
        function("timerAfter") { args ->
          guarded(Unit) {
            val fields = Json.parseToJsonElement(args.getOrNull(0) as? String ?: return@guarded).jsonObject
            val millis = fields["millis"]?.jsonPrimitive?.longOrNull ?: return@guarded
            host.timerAfter(millis, fields["id"]?.jsonPrimitive?.content ?: "")
          }
        }
        function("exec") { args -> guarded(Unit) { (args.getOrNull(0) as? String)?.let(host::exec) } }
        function("writeExec") { args ->
          guarded(Unit) {
            val fields = Json.parseToJsonElement(args.getOrNull(0) as? String ?: return@guarded).jsonObject
            val id = (fields["id"] as? JsonPrimitive)?.contentOrNull ?: return@guarded
            host.writeExec(id, (fields["text"] as? JsonPrimitive)?.contentOrNull ?: return@guarded)
          }
        }
        function("stopExec") { args -> guarded(Unit) { (args.getOrNull(0) as? String)?.let(host::stopExec) } }
        function("readData") { args -> guarded(null) { (args.getOrNull(0) as? String)?.let(host::readData) } }
        function("writeData") { args ->
          guarded(false) {
            val fields = Json.parseToJsonElement(args.getOrNull(0) as? String ?: return@guarded false).jsonObject
            val path = (fields["path"] as? JsonPrimitive)?.contentOrNull ?: return@guarded false
            val text = (fields["text"] as? JsonPrimitive)?.contentOrNull ?: return@guarded false
            host.writeData(path, text)
          }
        }
        function("run") { args ->
          guarded(Unit) {
            val fields = Json.parseToJsonElement(args.getOrNull(0) as? String ?: return@guarded).jsonObject
            host.run(fields["name"]?.jsonPrimitive?.content ?: return@guarded, (fields["args"] as? JsonObject ?: JsonObject(emptyMap())).toString())
          }
        }
      }
    }
  }

  // Imports resolve inside the mod's folder only; a name that leaves it is marked, so that loading it fails with the name in the message.
  private fun moduleName(baseName: String, requested: String): String {
    if (requested == NIKOL_MODULE) return NIKOL_MODULE
    if (!requested.startsWith("./") && !requested.startsWith("../")) return "$REFUSED$requested"
    val parts = baseName.split('/').dropLast(1).toMutableList()
    for (part in requested.split('/')) {
      when (part) {
        "", "." -> Unit
        ".." -> if (parts.isEmpty()) return "$REFUSED$requested" else parts.removeAt(parts.lastIndex)
        else -> parts += part
      }
    }
    return parts.joinToString("/")
  }

  // A host function that throws would hand a Java exception to the mod; it gets the fallback instead.
  private inline fun <T> guarded(fallback: T, body: () -> T): T = try {
    body()
  } catch (e: Exception) {
    fallback
  }

  // A mod that logs in a loop would otherwise fill the log file on every render.
  private fun log(line: String) {
    linesThisCall++
    when {
      linesThisCall <= MAX_LOG_LINES_PER_CALL -> guarded(Unit) { host.log(line.take(MAX_LOG_LINE_CHARS)) }
      linesThisCall == MAX_LOG_LINES_PER_CALL + 1 -> guarded(Unit) { host.log("(more lines of this call left out)") }
    }
  }

  private fun call(millis: Long, failureStops: Boolean, body: suspend () -> ModResult): ModResult {
    // The engine's own timeout stops JavaScript; the longer wait below also covers a host call or native code that never returns.
    val result = onThread(millis + WATCHDOG_SLACK_MILLIS) {
      linesThisCall = 0
      quickJs.evaluationTimeoutMillis = millis
      runBlocking { body() }
    }
    return result.getOrElse { error ->
      when (error) {
        is QuickJsInterruptedException, is TimeoutException -> {
          stopped = true
          quickJs.interruptEvaluation()
          thread.shutdownNow()
          ModResult.Failed("the mod ran longer than $millis ms and was stopped", stopped = true)
        }
        is QuickJsException -> {
          if (failureStops) stopped = true
          ModResult.Failed(error.message?.take(limits.outputChars) ?: error.toString(), stopped = failureStops)
        }
        else -> {
          stopped = true
          ModResult.Failed("nikol could not run the mod: $error".take(limits.outputChars), stopped = true)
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
    const val HOST_MODULE = "nikol_host"
    const val NIKOL_MODULE = "nikol"
    const val MAIN = "main.js"
    const val REFUSED = "refused:"
    const val ERROR_PREFIX = "{\"error\":"
    const val THREAD_STACK_BYTES = 16L * 1024 * 1024
    const val MAX_JS_STACK_BYTES = 4L * 1024 * 1024
    const val WATCHDOG_SLACK_MILLIS = 1_000L
    const val MAX_LOG_LINES_PER_CALL = 100
    const val MAX_LOG_LINE_CHARS = 1_000
    val BOOTSTRAP: String = QuickJsEngine::class.java.getResource("/mod/bootstrap.js")!!.readText()
    const val NIKOL_EXPORTS = """
      const nikol = globalThis.nikol;
      export const { ui, register, readTextFile, listFolder, watchFolder, timer, run, popup, button, dock, exec, data, clipboard } = nikol;
      export default nikol;
    """
  }
}
