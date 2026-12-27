package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.INVALID_PARAMS
import io.github.mataku.nikol.lens.core.NO_DIRECTORY
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class LensProcesses(
  private val home: Path,
  private val environment: () -> Map<String, String>,
  private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
  private val outputGraceMillis: Long = OUTPUT_GRACE_MILLIS,
  private val folderCheckMillis: Long = FOLDER_CHECK_MILLIS,
  private val isDirectory: (Path) -> Boolean = { Files.isDirectory(it) },
) : AutoCloseable {
  private val running = mutableSetOf<Process>()
  private val names = HashMap<Process, String>()
  private val stopped = HashSet<Process>()
  private val unlimited = HashSet<Process>()
  private val inputs = HashMap<Process, Input>()

  // A program's input exists from the start call rather than from its launch, which waits for the environment and can take seconds:
  // a lens writes to its program in the same call that starts it, and a write to a program not yet launched would otherwise be dropped.
  private val startingInputs = ArrayList<Pair<String, Input>>()

  val isIdle: Boolean get() = synchronized(running) { running.isEmpty() && starting == 0 }
  private var starting = 0
  private val looking = AtomicInteger()
  private var generation = 0
  // Kept from stopUnlimited until allowUnlimited and checked again at launch: stopping only what runs would miss an unlimited program asked for before the stop but launched after it, once the environment is read, and one the lens asks for while it is hidden.
  private var unlimitedStopped = false

  @Volatile internal var afterLaunch: (String) -> Unit = {}
  @Volatile internal var afterEnd: (String) -> Unit = {}

  /** Answers a program the lens may not run as one that could not start, with [error] as the reason. */
  fun refuse(id: String, error: String, onDone: (JsonObject) -> Unit) = onDone(failure(id.take(MAX_ID_CHARS), error))

  /** [directory] is the folder the program runs in, absolute or from the home folder as `~/`; null for the home folder. [passed] is what the lens chose of [args]. */
  fun start(id: String, program: String, args: List<String>, timeout: Long?, input: Boolean = false, directory: String? = null, passed: PassedValues = PassedValues.NONE, onDone: (JsonObject) -> Unit) {
    val name = id.take(MAX_ID_CHARS)
    val waiting = if (input) Input() else null
    val owner = synchronized(running) {
      val refused = refusal(timeout)
      if (refused != null) return onDone(failure(name, refused))
      starting++
      waiting?.let { startingInputs += name to it }
      generation
    }
    // Zero lets a program run until the lens stops it or is unloaded, such as a viewer that streams a device's screen.
    val limit = if (timeout == 0L) null else (timeout ?: timeoutMillis).coerceIn(MIN_TIMEOUT_MILLIS, MAX_TIMEOUT_MILLIS)
    // The caller is the lens's own call, which has a time limit; the environment may come from a login shell that takes seconds.
    thread(name = "nikol-lens-exec", isDaemon = true) {
      val process = launch(name, program, args, directory, passed, waiting, limit == null, owner, onDone) ?: return@thread
      afterLaunch(name)
      val stdout = Capture(process.inputStream)
      val stderr = Capture(process.errorStream)
      val finished = if (limit == null) {
        process.waitFor()
        true
      } else {
        process.waitFor(limit, TimeUnit.MILLISECONDS)
      }
      if (!finished) stop(process)
      // A child the program left running, such as a device it started in the background, keeps the output open after the program ends;
      // waiting for it would hold the program's place and its event until the child ends, and stopping it would end what it started.
      // One grace for both streams: a child holds both open, so a grace for each would double the wait.
      val graceEnds = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(outputGraceMillis)
      stdout.join(outputGraceMillis)
      stderr.join(TimeUnit.NANOSECONDS.toMillis(graceEnds - System.nanoTime()).coerceAtLeast(1))
      val (reported, wasStopped) = synchronized(running) {
        names.remove(process)
        unlimited.remove(process)
        inputs.remove(process)?.close()
        (running.remove(process) && owner == generation) to stopped.remove(process)
      }
      if (!reported) return@thread afterEnd(name)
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
          failure(name, TIMEOUT)
        },
      )
      afterEnd(name)
    }
  }

  /** What a launch needs to start: the program and the folder it runs in. */
  private class Ready(val variables: Map<String, String>, val executable: Path, val folder: Path)

  /** What a launch found: [ready], or without it the [error] that says which of the two is missing. */
  private class Found(val ready: Ready?, val error: String)

  // A program name that is no path, such as one with a NUL in it, throws here; the caller fails the call rather than the thread, which would keep its place among the four.
  private fun find(program: String, directory: String?, passed: PassedValues): Found {
    val variables = environment()
    val executable = resolve(program, variables["PATH"].orEmpty())
    val folder = if (directory == null) home else folderThere(directory)
    if (executable == null) return Found(null, "not-found")
    if (folder == null) return Found(null, NO_DIRECTORY)
    // On a thread of its own as the folder's look is, since a value can name a path on such a mount too. Not answered in time, what it leads to is not known, and nothing runs.
    return when (if (passed.texts.isEmpty()) false else looked { reachesOtherDevice(passed.texts, folder, passed.ttys) }) {
      false -> Found(Ready(variables, executable, folder), "")
      true -> {
        passed.onRefused("was given a value that leads to a device other than a terminal of this lens")
        Found(null, INVALID_PARAMS)
      }
      null -> {
        passed.onRefused("was given a path that did not answer in time")
        Found(null, TIMEOUT)
      }
    }
  }

  private fun launch(name: String, program: String, args: List<String>, directory: String?, passed: PassedValues, input: Input?, isUnlimited: Boolean, owner: Int, onDone: (JsonObject) -> Unit): Process? {
    val found = try {
      find(program, directory, passed)
    } catch (e: RuntimeException) {
      synchronized(running) { leaveStarting(input) }
      return giveUp(input) { onDone(failure(name, e.message ?: "could not start $program")) }
    }
    synchronized(running) {
      leaveStarting(input)
      if (owner != generation) return giveUp(input) {}
      if (isUnlimited && unlimitedStopped) return giveUp(input) { onDone(failure(name, "stopped")) }
      val ready = found.ready ?: return giveUp(input) { onDone(failure(name, found.error)) }
      // Started under the lock though the lens chose the folder: the look above has just answered for it, so a mount would have to stop answering between the two,
      // and then only this lens's own programs wait. Starting outside the lock would let a close miss a program that starts after it.
      val process = try {
        startProcess(ready.executable, args, piped = input != null, ready.variables, ready.folder)
      } catch (e: IOException) {
        return giveUp(input) { onDone(failure(name, e.message ?: "could not start $program")) }
      }
      running += process
      names[process] = name
      if (isUnlimited) unlimited += process
      if (input != null) inputs[process] = input.also { it.attach(process) }
      return process
    }
  }

  /** Called under the lock: why a program asked for with [timeout] is not started now, or null when it is. */
  private fun refusal(timeout: Long?): String? = when {
    timeout == 0L && unlimitedStopped -> "stopped"
    running.size + starting >= MAX_RUNNING -> "busy"
    else -> null
  }

  /** Called under the lock once a start call stops waiting for its launch, whether it launched or not. */
  private fun leaveStarting(input: Input?) {
    starting--
    if (input != null) startingInputs.removeIf { it.second === input }
  }

  private inline fun giveUp(input: Input?, report: () -> Unit): Process? {
    input?.close()
    report()
    return null
  }

  // Not moved to the platform code: this is nikol.exec itself, and what it runs is the lens's choice, not one that differs by OS.
  @Suppress("PlatformApi")
  private fun startProcess(executable: Path, args: List<String>, piped: Boolean, variables: Map<String, String>, folder: Path): Process =
    ProcessBuilder(listOf(executable.toString()) + args)
      .directory(folder.toFile())
      // Not a pipe for every program: one that reads its input, as many tools do when given no file, would wait on it forever.
      .redirectInput(if (piped) ProcessBuilder.Redirect.PIPE else ProcessBuilder.Redirect.from(java.io.File("/dev/null")))
      .also { builder ->
        builder.environment().clear()
        builder.environment().putAll(variables)
      }
      .start()

  // The lens chose the folder, which may sit on a network mount that stopped answering: looked at on a thread of its own and waited for only so long,
  // so that the program's place among the four comes back and the lens hears of it, where the look alone could wait for minutes. The thread stays until the mount answers.
  private fun folderThere(directory: String): Path? {
    val folder = folderOf(directory)
    return folder.takeIf { looked { isDirectory(folder) } == true }
  }

  /** What [look] says, or null when it fails or does not answer in time, or when too many before it still have not. */
  private fun looked(look: () -> Boolean): Boolean? {
    // A lens that asks again on a timer while a mount does not answer would otherwise leave one more thread each time.
    if (looking.incrementAndGet() > MAX_LOOKING) {
      looking.decrementAndGet()
      return null
    }
    val answer = CompletableFuture<Boolean?>()
    thread(name = "nikol-lens-folder", isDaemon = true) {
      try {
        answer.complete(look())
      } catch (e: RuntimeException) {
        answer.complete(null)
      } finally {
        looking.decrementAndGet()
      }
    }
    return try {
      answer.get(folderCheckMillis, TimeUnit.MILLISECONDS)
    } catch (e: TimeoutException) {
      null
    }
  }

  private fun folderOf(directory: String): Path = when {
    directory == "~" -> home
    directory.startsWith("~/") -> home.resolve(directory.removePrefix("~/"))
    else -> Path.of(directory)
  }

  fun write(id: String, text: String) {
    val name = id.take(MAX_ID_CHARS)
    val chosen = synchronized(running) { inputsNamed(name) }
    chosen.forEach { it.write(text.toByteArray()) }
  }

  internal fun queuedBytes(id: String): Long = synchronized(running) { inputsNamed(id) }.sumOf { it.queuedBytes }

  private fun inputsNamed(name: String): List<Input> =
    running.filter { names[it] == name }.mapNotNull { inputs[it] } + startingInputs.filter { it.first == name }.map { it.second }

  fun stop(id: String) {
    val name = id.take(MAX_ID_CHARS)
    val chosen = synchronized(running) {
      running.filter { names[it] == name }.also { stopped += it }
    }
    chosen.forEach(::stop)
  }

  /** Stops the programs started without a time limit and refuses such programs until [allowUnlimited]. */
  fun stopUnlimited() {
    val chosen = synchronized(running) {
      unlimitedStopped = true
      unlimited.toList().also { stopped += it }
    }
    chosen.forEach(::stop)
  }

  fun allowUnlimited() = synchronized(running) { unlimitedStopped = false }

  fun stopAll() {
    val stopped = synchronized(running) {
      generation++
      names.clear()
      inputs.values.forEach(Input::close)
      inputs.clear()
      startingInputs.forEach { it.second.close() }
      startingInputs.clear()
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
    // Made absolute: a relative name, or a relative entry of PATH, is found from where Nikol runs but would be started from the folder the program runs in,
    // which the lens may choose, and so be another file than the one found.
    if (expanded != null || program.contains('/')) return (expanded ?: Path.of(program)).takeIf(Files::isExecutable)?.toAbsolutePath()
    return path.split(':').filter { it.isNotEmpty() }.map { Path.of(it, program) }.firstOrNull { Files.isRegularFile(it) && Files.isExecutable(it) }?.toAbsolutePath()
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

  // Written on a thread of its own: the caller is the lens's call, which a program that reads its input slowly would hold past its time limit.
  private class Input {
    private val pending = LinkedBlockingQueue<ByteArray>(MAX_PENDING_WRITES)
    private val pendingBytes = AtomicLong()
    private val end = ByteArray(0)

    /** Starts writing to [process] what was written so far and what comes after. */
    fun attach(process: Process) {
      thread(name = "nikol-lens-exec-input", isDaemon = true) {
        try {
          process.outputStream.use { stream ->
            while (true) {
              val bytes = pending.take()
              if (bytes === end) break
              pendingBytes.addAndGet(-bytes.size.toLong())
              stream.write(bytes)
              stream.flush()
            }
          }
        } catch (e: IOException) {
          // The program ended or closed its input.
        } catch (e: InterruptedException) {
          // Closed.
        }
      }
    }

    // A program that reads nothing loses what it was sent beyond the queue, rather than holding it all in memory; bounded by bytes as well as writes, since one write can be as large as the lens's memory.
    // Dropped only once a megabyte waits rather than when this write would pass it, so that one large write to a program that reads still goes through.
    fun write(bytes: ByteArray) {
      if (pendingBytes.get() >= MAX_PENDING_BYTES) return
      pendingBytes.addAndGet(bytes.size.toLong())
      if (!pending.offer(bytes)) pendingBytes.addAndGet(-bytes.size.toLong())
    }

    val queuedBytes: Long get() = pendingBytes.get()

    fun close() {
      pending.clear()
      pending.offer(end)
    }
  }

  // Read to the end even past the limit, since a program whose pipe fills up would block and never exit.
  private class Capture(stream: InputStream) {
    private val bytes = ByteArrayOutputStream()
    @Volatile var truncated = false
      private set
    private val reader = thread(name = "nikol-lens-exec-output", isDaemon = true) {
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

    fun join(millis: Long) = reader.join(millis)

    val text: String
      get() = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
        .decode(java.nio.ByteBuffer.wrap(bytes.toByteArray()))
        .toString()
  }

  companion object {
    const val MAX_RUNNING = 4
    private const val MAX_LOOKING = 16
    private const val TIMEOUT = "timeout"
    const val MAX_PENDING_WRITES = 256
    const val MAX_PENDING_BYTES = 1024 * 1024L
    const val MAX_OUTPUT_BYTES = 1024 * 1024
    const val MAX_ID_CHARS = 200
    const val DEFAULT_TIMEOUT_MILLIS = 15_000L
    const val MIN_TIMEOUT_MILLIS = 100L
    const val MAX_TIMEOUT_MILLIS = 120_000L
    const val OUTPUT_GRACE_MILLIS = 1_000L

    /** How long a program waits to learn whether the folder it is to run in is there. */
    const val FOLDER_CHECK_MILLIS = 3_000L
  }
}
