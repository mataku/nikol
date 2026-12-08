package io.github.mataku.nikol.lens

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LensProcessesTest {
  private val home = Files.createTempDirectory("nikol-lens-exec").toRealPath()
  private val results = LinkedBlockingQueue<JsonObject>()
  private val launched = LinkedBlockingQueue<String>()
  private val processes = LensProcesses(home, environment = { mapOf("PATH" to "/usr/bin:/bin") }, timeoutMillis = 1_000, outputGraceMillis = 500)
    .also { it.afterLaunch = launched::add }

  @AfterTest
  fun cleanUp() {
    processes.close()
    home.toFile().deleteRecursively()
  }

  private fun next(): JsonObject = results.poll(10, TimeUnit.SECONDS) ?: throw AssertionError("no result arrived")

  private fun run(id: String, program: String, vararg args: String, timeout: Long? = null, input: Boolean = false) =
    processes.start(id, program, args.toList(), timeout, input) { results += it }

  private fun awaitLaunch(id: String) {
    while (true) if ((launched.poll(10, TimeUnit.SECONDS) ?: throw AssertionError("$id never launched")) == id) return
  }

  private fun awaitEnd(pid: Long) {
    ProcessHandle.of(pid).ifPresent { val _ = runCatching { it.onExit().get(5, TimeUnit.SECONDS) } }
  }

  // A FIFO rather than a file: its read waits until the program writes, where a file would have to be checked again until it appears.
  private fun fifo(name: String): Path = home.resolve(name).also { path ->
    check(ProcessBuilder("mkfifo", path.toString()).start().onExit().get(5, TimeUnit.SECONDS).exitValue() == 0) { "mkfifo failed" }
  }

  // Read on a thread of its own rather than a pool's: a read nobody writes to stays blocked after the timeout and would take the pool's thread from later tests.
  private fun pidFrom(fifo: Path): Long {
    val read = CompletableFuture<String>()
    thread(name = "fifo-read", isDaemon = true) { val _ = runCatching { Files.readString(fifo) }.fold(read::complete, read::completeExceptionally) }
    return read.get(10, TimeUnit.SECONDS).trim().toLong()
  }

  private fun JsonObject.text(key: String) = get(key)?.takeIf { it !is JsonNull }?.jsonPrimitive?.content

  @Test
  fun givesTheExitCodeAndTheOutput() {
    run("a", "sh", "-c", "echo out; echo err >&2; exit 3")
    val result = next()
    assertEquals("a", result.text("id"))
    assertEquals(3, result["code"]?.jsonPrimitive?.intOrNull)
    assertEquals("out\n", result.text("stdout"))
    assertEquals("err\n", result.text("stderr"))
    assertEquals(false, result["truncated"]?.jsonPrimitive?.booleanOrNull)
    assertNull(result.text("error"))
  }

  // Waiting for the child to close the output would hold the program's place among the four until the child ends.
  @Test
  fun aChildLeftRunningInTheBackgroundDoesNotHoldTheResult() {
    // A grace long enough that starting sh on a busy machine stays well inside it, while a grace waited once per output (3 s) does not.
    val graceful = LensProcesses(home, environment = { mapOf("PATH" to "/usr/bin:/bin") }, outputGraceMillis = 1_500)
    try {
      val before = System.nanoTime()
      graceful.start("a", "sh", listOf("-c", "echo started; sleep 5 &"), timeout = 0) { results += it }
      val result = next()
      val waited = (System.nanoTime() - before) / 1_000_000
      assertTrue(waited < 2_500, "waited $waited ms, more than the one grace of 1500 ms the two outputs share")
      assertEquals(0, result["code"]?.jsonPrimitive?.intOrNull)
      assertEquals("started\n", result.text("stdout"))
      assertTrue(graceful.isIdle)
    } finally {
      graceful.close()
    }
  }

  @Test
  fun writingToAProgramThatReadsNothingDoesNotBlock() {
    run("a", "sleep", "5", input = true)
    awaitLaunch("a")
    val chunk = "x".repeat(64 * 1024)
    val written = CompletableFuture<Unit>()
    thread(isDaemon = true) {
      repeat(1_000) { processes.write("a", chunk) }
      written.complete(Unit)
    }
    // Not a time bound on the writes: a loaded CI machine took over a second for them, while a write that blocks never returns at all.
    written.get(5, TimeUnit.SECONDS)
  }

  @Test
  fun aWriteLargerThanTheQueueStillReachesAProgramThatReads() {
    run("a", "/usr/bin/python3", "-c", "import sys; print(len(sys.stdin.buffer.read(3 * 1024 * 1024)))", timeout = 30_000, input = true)
    processes.write("a", "x".repeat(3 * 1024 * 1024))
    assertEquals("3145728\n", next().text("stdout"))
  }

  // The environment can come from a login shell that takes seconds, and a lens writes to its program right after starting it.
  @Test
  fun aWriteBeforeTheProgramHasStartedStillReachesIt() {
    val environmentRead = CountDownLatch(1)
    val slow = LensProcesses(home, environment = { environmentRead.await(5, TimeUnit.SECONDS); mapOf("PATH" to "/usr/bin:/bin") }, timeoutMillis = 5_000, outputGraceMillis = 500)
    try {
      slow.start("a", "head", listOf("-c", "5"), timeout = null, input = true) { results += it }
      slow.write("a", "hello")
      environmentRead.countDown()
      assertEquals("hello", next().text("stdout"))
    } finally {
      environmentRead.countDown()
      slow.close()
    }
  }

  @Test
  fun aProgramNameThatIsNoPathFailsAndFreesItsPlace() {
    run("a", "a\u0000", input = true)
    assertTrue(next().text("error") != null)
    assertTrue(processes.isIdle)
    assertEquals(0L, processes.queuedBytes("a").also { processes.write("a", "x") })
    assertEquals(0L, processes.queuedBytes("a"))
  }

  @Test
  fun aProgramThatReadsNothingIsQueuedAtMostAMegabyteHoweverLargeEachWrite() {
    run("a", "sleep", "5", input = true)
    awaitLaunch("a")
    repeat(8) { processes.write("a", "x".repeat(1024 * 1024)) }
    assertTrue(processes.queuedBytes("a") <= LensProcesses.MAX_PENDING_BYTES + 1024 * 1024, "queued ${processes.queuedBytes("a")}")
  }

  @Test
  fun passesArgumentsWithoutAShell() {
    run("a", "echo", "one; echo two", "\$HOME")
    assertEquals("one; echo two \$HOME\n", next().text("stdout"))
  }

  @Test
  fun runsInTheHomeFolder() {
    run("a", "pwd")
    assertEquals("$home\n", next().text("stdout"))
  }

  @Test
  fun aProgramThatIsNotFoundSaysSo() {
    run("a", "nikol-no-such-program")
    assertEquals("not-found", next().text("error"))
    run("b", "/no/such/program")
    assertEquals("not-found", next().text("error"))
  }

  @Test
  fun aProgramThatRunsTooLongIsStoppedWithItsChildren() {
    val marker = home.resolve("child.pid")
    run("a", "sh", "-c", "sleep 30 & echo \$! > '$marker'; wait", timeout = 300)
    val result = next()
    assertEquals("timeout", result.text("error"))
    val child = Files.readString(marker).trim().toLong()
    awaitEnd(child)
    assertTrue(ProcessHandle.of(child).map { !it.isAlive }.orElse(true), "the child outlived the timeout")
  }

  // Without the class's one-second timeout, which a loaded CI machine ran out of before the output was written; next() bounds the wait.
  @Test
  fun outputPastTheLimitIsLeftOut() {
    run("a", "sh", "-c", "head -c 3000000 /dev/zero | tr '\\0' x", timeout = 0)
    val result = next()
    assertEquals(null, result.text("error"))
    assertEquals(LensProcesses.MAX_OUTPUT_BYTES, result.text("stdout")?.length)
    assertEquals(true, result["truncated"]?.jsonPrimitive?.booleanOrNull)
  }

  @Test
  fun aFifthProgramAtOnceIsRefused() {
    repeat(4) { run("slow$it", "sleep", "5") }
    run("fifth", "echo", "hi")
    val refused = next()
    assertEquals("fifth", refused.text("id"))
    assertEquals("busy", refused.text("error"))
  }

  // The lens's call that asks for a program has a time limit, and reading the login shell's PATH can take seconds.
  @Test
  fun aSlowEnvironmentDoesNotHoldTheCaller() {
    val environmentRead = CountDownLatch(1)
    val slow = LensProcesses(home, environment = { environmentRead.await(5, TimeUnit.SECONDS); mapOf("PATH" to "/bin") })
    try {
      val started = System.nanoTime()
      slow.start("a", "echo", listOf("late"), null) { results += it }
      assertTrue(System.nanoTime() - started < 300_000_000, "start waited for the environment")
      environmentRead.countDown()
      assertEquals("late\n", next().text("stdout"))
    } finally {
      environmentRead.countDown()
      slow.close()
    }
  }

  @Test
  fun programsStillStartingCountTowardsTheLimit() {
    val environmentRead = CountDownLatch(1)
    val slow = LensProcesses(home, environment = { environmentRead.await(5, TimeUnit.SECONDS); mapOf("PATH" to "/bin") })
    try {
      repeat(4) { slow.start("slow$it", "sleep", listOf("5"), null) { results += it } }
      slow.start("fifth", "echo", listOf("hi"), null) { results += it }
      assertEquals("busy", next().text("error"))
    } finally {
      environmentRead.countDown()
      slow.close()
    }
  }

  @Test
  fun stoppingUnlimitedProgramsAlsoStopsOnesStillStarting() {
    val environmentRead = CountDownLatch(1)
    val slow = LensProcesses(home, environment = { environmentRead.await(5, TimeUnit.SECONDS); mapOf("PATH" to "/bin") })
    try {
      slow.start("viewer", "sleep", listOf("30"), 0) { results += it }
      slow.stopUnlimited()
      slow.start("shutdown", "echo", listOf("done"), null) { results += it }
      environmentRead.countDown()
      val reported = listOf(next(), next()).associateBy { it.text("id") }
      assertEquals("stopped", reported.getValue("viewer").text("error"))
      assertEquals("done\n", reported.getValue("shutdown").text("stdout"))
      assertTrue(slow.isIdle)
    } finally {
      environmentRead.countDown()
      slow.close()
    }
  }

  @Test
  fun unlimitedProgramsAreRefusedFromAStopUntilTheyAreAllowedAgain() {
    processes.stopUnlimited()
    processes.start("viewer", "sleep", listOf("30"), 0) { results += it }
    assertEquals("stopped", next().text("error"))
    assertTrue(processes.isIdle)
    processes.allowUnlimited()
    processes.start("viewer", "echo", listOf("again"), 0) { results += it }
    assertEquals("again\n", next().text("stdout"))
  }

  @Test
  fun stoppingEndsTheProgramsAndSendsNothing() {
    run("a", "sleep", "30")
    awaitLaunch("a")
    processes.stopAll()
    assertNull(results.poll(500, TimeUnit.MILLISECONDS))
    run("b", "echo", "again")
    assertEquals("again\n", next().text("stdout"))
  }

  @Test
  fun aTimeoutOfZeroLetsTheProgramRunPastEveryLimit() {
    val quick = LensProcesses(home, environment = { mapOf("PATH" to "/usr/bin:/bin") }, timeoutMillis = LensProcesses.MIN_TIMEOUT_MILLIS)
    try {
      quick.start("a", "sleep", listOf("0.3"), timeout = 0) { results += it }
      val result = next()
      assertEquals(0, result["code"]?.jsonPrimitive?.intOrNull)
      assertNull(result.text("error"))
    } finally {
      quick.close()
    }
  }

  @Test
  fun aLensStopsItsProgramByIdWithItsChildren() {
    val fifo = fifo("child.pid")
    run("viewer", "sh", "-c", "sleep 30 & echo \$! > '$fifo'; wait", timeout = 0)
    run("other", "sleep", "0.2")
    val child = pidFrom(fifo)
    processes.stop("viewer")
    val results = listOf(next(), next()).associateBy { it.text("id") }
    assertEquals("stopped", results.getValue("viewer").text("error"))
    assertEquals(0, results.getValue("other")["code"]?.jsonPrimitive?.intOrNull)
    awaitEnd(child)
    assertTrue(ProcessHandle.of(child).map { !it.isAlive }.orElse(true), "the child outlived the stop")
  }

  @Test
  fun aLensWritesToTheInputOfAProgramStartedWithInput() {
    run("viewer", "sh", "-c", "read line; echo got \$line", timeout = 0, input = true)
    awaitLaunch("viewer")
    processes.write("viewer", "h\n")
    assertEquals("got h", next().text("stdout")?.trim())
  }

  @Test
  fun aProgramStartedWithoutInputReadsNothing() {
    run("a", "cat")
    assertEquals("", next().text("stdout"))
  }
}
