package io.github.mataku.nikol.mod

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ModProcesses(
  private val home: Path,
  private val environment: () -> Map<String, String>,
  private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) : AutoCloseable {
  private val running = mutableSetOf<Process>()
  private val names = HashMap<Process, String>()
  private val stopped = HashSet<Process>()
  private val unlimited = HashSet<Process>()

  val isIdle: Boolean get() = synchronized(running) { running.isEmpty() && starting == 0 }
  private var starting = 0
  private var generation = 0

  fun start(id: String, program: String, args: List<String>, timeout: Long?, input: Boolean = false, onDone: (JsonObject) -> Unit) {
    val name = id.take(MAX_ID_CHARS)
    val owner = synchronized(running) {
      if (running.size + starting >= MAX_RUNNING) return onDone(failure(name, "busy"))
      starting++
      generation
    }
    // Zero lets a program run until the mod stops it or is unloaded, such as a viewer that streams a device's screen.
    val limit = if (timeout == 0L) null else (timeout ?: timeoutMillis).coerceIn(MIN_TIMEOUT_MILLIS, MAX_TIMEOUT_MILLIS)
    // The caller is the mod's own call, which has a time limit; the environment may come from a login shell that takes seconds.
    thread(name = "nikol-mod-exec", isDaemon = true) {
      val process = launch(name, program, args, input, limit == null, owner, onDone) ?: return@thread
      val stdout = Capture(process.inputStream)
      val stderr = Capture(process.errorStream)
      val finished = if (limit == null) {
        process.waitFor()
        true
      } else {
        process.waitFor(limit, TimeUnit.MILLISECONDS)
      }
      if (!finished) stop(process)
      stdout.join()
      stderr.join()
      val (reported, wasStopped) = synchronized(running) {
        names.remove(process)
        unlimited.remove(process)
        (running.remove(process) && owner == generation) to stopped.remove(process)
      }
      if (!reported) return@thread
      onDone(
        if (wasStopped) {
          failure(name, "stopped")
        } else if (finished) {
          JsonObject(
            mapOf(
              "id" to JsonPrimitive(name),
              "code" to JsonPrimitive(process.exitValue()),
              "stdout" to JsonPrimitive(stdout.text),
              "stderr" to JsonPrimitive(stderr.text),
              "truncated" to JsonPrimitive(stdout.truncated || stderr.truncated),
              "error" to JsonNull,
            ),
          )
        } else {
          failure(name, "timeout")
        },
      )
    }
  }

  private fun launch(name: String, program: String, args: List<String>, input: Boolean, isUnlimited: Boolean, owner: Int, onDone: (JsonObject) -> Unit): Process? {
    val variables = environment()
    val executable = resolve(program, variables["PATH"].orEmpty())
    synchronized(running) {
      starting--
      if (owner != generation) return null
      if (executable == null) return null.also { onDone(failure(name, "not-found")) }
      val process = try {
        ProcessBuilder(listOf(executable.toString()) + args)
          .directory(home.toFile())
          // Not a pipe for every program: one that reads its input, as many tools do when given no file, would wait on it forever.
          .redirectInput(if (input) ProcessBuilder.Redirect.PIPE else ProcessBuilder.Redirect.from(java.io.File("/dev/null")))
          .also { builder ->
            builder.environment().clear()
            builder.environment().putAll(variables)
          }
          .start()
      } catch (e: IOException) {
        return null.also { onDone(failure(name, e.message ?: "could not start $program")) }
      }
      running += process
      names[process] = name
      if (isUnlimited) unlimited += process
      return process
    }
  }

  fun write(id: String, text: String) {
    val name = id.take(MAX_ID_CHARS)
    val chosen = synchronized(running) { running.filter { names[it] == name } }
    for (process in chosen) {
      try {
        process.outputStream.apply {
          write(text.toByteArray())
          flush()
        }
      } catch (e: IOException) {
        // The program ended or closed its input.
      }
    }
  }

  fun stop(id: String) {
    val name = id.take(MAX_ID_CHARS)
    val chosen = synchronized(running) {
      running.filter { names[it] == name }.also { stopped += it }
    }
    chosen.forEach(::stop)
  }

  fun stopUnlimited() {
    val chosen = synchronized(running) { unlimited.toList().also { stopped += it } }
    chosen.forEach(::stop)
  }

  fun stopAll() {
    val stopped = synchronized(running) {
      generation++
      names.clear()
      stopped.clear()
      unlimited.clear()
      running.toList().also { running.clear() }
    }
    stopped.forEach(::stop)
  }

  override fun close() = stopAll()

  // Children first, so that none is left behind by a parent that dies before it can pass on the signal.
  private fun stop(process: Process) {
    process.descendants().forEach { it.destroyForcibly() }
    process.destroyForcibly()
  }

  private fun resolve(program: String, path: String): Path? {
    if (program.isEmpty()) return null
    val expanded = if (program.startsWith("~/")) home.resolve(program.removePrefix("~/")) else null
    if (expanded != null || program.contains('/')) return (expanded ?: Path.of(program)).takeIf(Files::isExecutable)
    return path.split(':').filter { it.isNotEmpty() }.map { Path.of(it, program) }.firstOrNull { Files.isRegularFile(it) && Files.isExecutable(it) }
  }

  private fun failure(id: String, error: String) = JsonObject(
    mapOf(
      "id" to JsonPrimitive(id),
      "code" to JsonNull,
      "stdout" to JsonPrimitive(""),
      "stderr" to JsonPrimitive(""),
      "truncated" to JsonPrimitive(false),
      "error" to JsonPrimitive(error),
    ),
  )

  // Read to the end even past the limit, since a program whose pipe fills up would block and never exit.
  private class Capture(stream: InputStream) {
    private val bytes = ByteArrayOutputStream()
    var truncated = false
      private set
    private val reader = thread(name = "nikol-mod-exec-output", isDaemon = true) {
      val buffer = ByteArray(8192)
      try {
        stream.use {
          while (true) {
            val read = it.read(buffer)
            if (read < 0) break
            val room = MAX_OUTPUT_BYTES - bytes.size()
            if (read > room) truncated = true
            if (room > 0) bytes.write(buffer, 0, minOf(read, room))
          }
        }
      } catch (e: IOException) {
        // The program was stopped.
      }
    }

    fun join() = reader.join()

    val text: String
      get() = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
        .decode(java.nio.ByteBuffer.wrap(bytes.toByteArray()))
        .toString()
  }

  companion object {
    const val MAX_RUNNING = 4
    const val MAX_OUTPUT_BYTES = 1024 * 1024
    const val MAX_ID_CHARS = 200
    const val DEFAULT_TIMEOUT_MILLIS = 15_000L
    const val MIN_TIMEOUT_MILLIS = 100L
    const val MAX_TIMEOUT_MILLIS = 120_000L
  }
}
