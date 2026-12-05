package io.github.mataku.nikol.mod

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModProcessesTest {
  private val home = Files.createTempDirectory("nikol-mod-exec").toRealPath()
  private val results = LinkedBlockingQueue<JsonObject>()
  private val processes = ModProcesses(home, environment = { mapOf("PATH" to "/usr/bin:/bin") }, timeoutMillis = 1_000, outputGraceMillis = 500)

  @AfterTest
  fun cleanUp() {
    processes.close()
    home.toFile().deleteRecursively()
  }

  private fun next(): JsonObject = results.poll(10, TimeUnit.SECONDS) ?: throw AssertionError("no result arrived")

  private fun run(id: String, program: String, vararg args: String, timeout: Long? = null, input: Boolean = false) =
    processes.start(id, program, args.toList(), timeout, input) { results += it }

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
    val before = System.nanoTime()
    run("a", "sh", "-c", "echo started; sleep 5 &", timeout = 0)
    val result = next()
    assertTrue(System.nanoTime() - before < 3_000_000_000)
    assertEquals(0, result["code"]?.jsonPrimitive?.intOrNull)
    assertEquals("started\n", result.text("stdout"))
    assertTrue(processes.isIdle)
  }

  @Test
  fun writingToAProgramThatReadsNothingDoesNotBlock() {
    run("a", "sleep", "5", input = true)
    Thread.sleep(200)
    val before = System.nanoTime()
    repeat(1_000) { processes.write("a", "x".repeat(64 * 1024)) }
    assertTrue(System.nanoTime() - before < 1_000_000_000)
  }

  @Test
  fun aWriteLargerThanTheQueueStillReachesAProgramThatReads() {
    run("a", "/usr/bin/python3", "-c", "import sys; print(len(sys.stdin.buffer.read(3 * 1024 * 1024)))", timeout = 30_000, input = true)
    processes.write("a", "x".repeat(3 * 1024 * 1024))
    assertEquals("3145728\n", next().text("stdout"))
  }

  // The environment can come from a login shell that takes seconds, and a mod writes to its program right after starting it.
  @Test
  fun aWriteBeforeTheProgramHasStartedStillReachesIt() {
    val slow = ModProcesses(home, environment = { Thread.sleep(500); mapOf("PATH" to "/usr/bin:/bin") }, timeoutMillis = 5_000, outputGraceMillis = 500)
    try {
      slow.start("a", "head", listOf("-c", "5"), timeout = null, input = true) { results += it }
      slow.write("a", "hello")
      assertEquals("hello", next().text("stdout"))
    } finally {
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
    Thread.sleep(200)
    repeat(8) { processes.write("a", "x".repeat(1024 * 1024)) }
    assertTrue(processes.queuedBytes("a") <= ModProcesses.MAX_PENDING_BYTES + 1024 * 1024, "queued ${processes.queuedBytes("a")}")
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
    val deadline = System.currentTimeMillis() + 5_000
    while (ProcessHandle.of(child).map { it.isAlive }.orElse(false) && System.currentTimeMillis() < deadline) Thread.sleep(20)
    assertTrue(ProcessHandle.of(child).map { !it.isAlive }.orElse(true), "the child outlived the timeout")
  }

  @Test
  fun outputPastTheLimitIsLeftOut() {
    run("a", "sh", "-c", "head -c 3000000 /dev/zero | tr '\\0' x")
    val result = next()
    assertEquals(ModProcesses.MAX_OUTPUT_BYTES, result.text("stdout")?.length)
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

  // The mod's call that asks for a program has a time limit, and reading the login shell's PATH can take seconds.
  @Test
  fun aSlowEnvironmentDoesNotHoldTheCaller() {
    val slow = ModProcesses(home, environment = { Thread.sleep(600); mapOf("PATH" to "/bin") })
    try {
      val started = System.nanoTime()
      slow.start("a", "echo", listOf("late"), null) { results += it }
      assertTrue(System.nanoTime() - started < 300_000_000, "start waited for the environment")
      assertEquals("late\n", next().text("stdout"))
    } finally {
      slow.close()
    }
  }

  @Test
  fun programsStillStartingCountTowardsTheLimit() {
    val slow = ModProcesses(home, environment = { Thread.sleep(500); mapOf("PATH" to "/bin") })
    try {
      repeat(4) { slow.start("slow$it", "sleep", listOf("5"), null) { results += it } }
      slow.start("fifth", "echo", listOf("hi"), null) { results += it }
      assertEquals("busy", next().text("error"))
    } finally {
      slow.close()
    }
  }

  @Test
  fun stoppingEndsTheProgramsAndSendsNothing() {
    run("a", "sleep", "30")
    Thread.sleep(200)
    processes.stopAll()
    assertNull(results.poll(500, TimeUnit.MILLISECONDS))
    run("b", "echo", "again")
    assertEquals("again\n", next().text("stdout"))
  }

  @Test
  fun aTimeoutOfZeroLetsTheProgramRunPastEveryLimit() {
    run("a", "sleep", "1.3", timeout = 0)
    val result = next()
    assertEquals(0, result["code"]?.jsonPrimitive?.intOrNull)
    assertNull(result.text("error"))
  }

  @Test
  fun aModStopsItsProgramByIdWithItsChildren() {
    val marker = home.resolve("child.pid")
    run("viewer", "sh", "-c", "sleep 30 & echo \$! > '$marker'; wait", timeout = 0)
    run("other", "sleep", "0.2")
    val deadline = System.currentTimeMillis() + 5_000
    while (!Files.exists(marker) && System.currentTimeMillis() < deadline) Thread.sleep(20)
    processes.stop("viewer")
    val results = listOf(next(), next()).associateBy { it.text("id") }
    assertEquals("stopped", results.getValue("viewer").text("error"))
    assertEquals(0, results.getValue("other")["code"]?.jsonPrimitive?.intOrNull)
    val child = Files.readString(marker).trim().toLong()
    while (ProcessHandle.of(child).map { it.isAlive }.orElse(false) && System.currentTimeMillis() < deadline) Thread.sleep(20)
    assertTrue(ProcessHandle.of(child).map { !it.isAlive }.orElse(true), "the child outlived the stop")
  }

  @Test
  fun aModWritesToTheInputOfAProgramStartedWithInput() {
    run("viewer", "sh", "-c", "read line; echo got \$line", timeout = 0, input = true)
    Thread.sleep(200)
    processes.write("viewer", "h\n")
    assertEquals("got h", next().text("stdout")?.trim())
  }

  @Test
  fun aProgramStartedWithoutInputReadsNothing() {
    run("a", "cat")
    assertEquals("", next().text("stdout"))
  }
}
