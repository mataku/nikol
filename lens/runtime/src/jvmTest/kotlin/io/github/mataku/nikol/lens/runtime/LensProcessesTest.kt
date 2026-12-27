package io.github.mataku.nikol.lens.runtime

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
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LensProcessesTest {
  private val home = Files.createTempDirectory("nikol-lens-exec").toRealPath()
  private val results = LinkedBlockingQueue<JsonObject>()
  private val refusals = LinkedBlockingQueue<String>()
  private val launched = LinkedBlockingQueue<String>()
  private val ended = LinkedBlockingQueue<String>()
  private val processes = LensProcesses(home, environment = { mapOf("PATH" to "/usr/bin:/bin") }, timeoutMillis = 15_000, outputGraceMillis = 500)
    .also {
      it.afterLaunch = launched::add
      it.afterEnd = ended::add
    }

  // Path.deleteRecursively, since File's goes through links and deletes what they lead to.
  @OptIn(ExperimentalPathApi::class)
  @AfterTest
  fun cleanUp() {
    processes.close()
    home.deleteRecursively()
  }

  private fun next(): JsonObject = results.poll(10, TimeUnit.SECONDS) ?: throw AssertionError("no result arrived")

  private fun run(id: String, program: String, vararg args: String, timeout: Long? = null, input: Boolean = false, directory: String? = null) =
    processes.start(id, program, args.toList(), timeout, input, directory) { results += it }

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

  @Test
  fun runsInTheHomeFolderUnlessGivenAnother() {
    val project = Files.createDirectories(home.resolve("src/project"))
    run("home", "pwd")
    assertEquals("$home\n", next().text("stdout"))
    run("absolute", "pwd", directory = project.toString())
    assertEquals("$project\n", next().text("stdout"))
    run("fromHome", "pwd", directory = "~/src/project")
    assertEquals("$project\n", next().text("stdout"))
    run("homeItself", "pwd", directory = "~")
    assertEquals("$home\n", next().text("stdout"))
  }

  @Test
  fun aFolderThatIsNotThereStartsNothingAndLeavesRoomForTheNext() {
    Files.writeString(home.resolve("file"), "")
    // As many as may run at once: a refusal that kept its place would leave none for the program after them.
    val gone = listOf("$home/gone", "$home/file", "~/gone", "/tmp/a\u0000b")
    assertEquals(LensProcesses.MAX_RUNNING, gone.size)
    for (gone in gone) {
      run("x", "sh", "-c", "touch \"$home/ran\"", directory = gone, input = gone.endsWith("file"))
      val result = next()
      assertEquals(if ('\u0000' in gone) null else "no-directory", result.text("error")?.takeIf { it == "no-directory" }, gone)
      assertTrue(result.text("error") != null, gone)
    }
    assertTrue(processes.isIdle)
    assertTrue(Files.notExists(home.resolve("ran")))
    run("after", "pwd")
    assertEquals("$home\n", next().text("stdout"))
  }

  // A relative name is looked up from where Nikol runs; started from the lens's folder it would run whatever has that name there.
  @Test
  fun aProgramFoundByARelativeNameIsTheOneRunInAnotherFolder() {
    val relative = Path.of("build", "nikol-relative-${System.nanoTime()}")
    val planted = Files.createDirectories(home.resolve("project"))
    fun tool(folder: Path, says: String) {
      val file = Files.createDirectories(folder.resolve(relative)).resolve("tool")
      Files.writeString(file, "#!/bin/sh\necho $says\n")
      check(file.toFile().setExecutable(true))
    }
    tool(Path.of(""), "found")
    tool(planted, "planted")
    try {
      run("named", relative.resolve("tool").toString(), directory = planted.toString())
      assertEquals("found\n", next().text("stdout"))
      val onPath = LensProcesses(home, environment = { mapOf("PATH" to relative.toString()) })
      try {
        onPath.start("path", "tool", emptyList(), null, directory = planted.toString()) { results += it }
        assertEquals("found\n", next().text("stdout"))
      } finally {
        onPath.close()
      }
    } finally {
      relative.toFile().deleteRecursively()
    }
  }

  // A folder on a network mount that stopped answering: the look never comes back, and the program must not wait for it.
  @Test
  fun aFolderThatDoesNotAnswerGivesUpAndLeavesRoomForTheNext() {
    val release = CountDownLatch(1)
    val stalled = LensProcesses(home, environment = { mapOf("PATH" to "/usr/bin:/bin") }, folderCheckMillis = 100, isDirectory = { path -> if (path.endsWith("mount")) { release.await(); true } else Files.isDirectory(path) })
    try {
      repeat(LensProcesses.MAX_RUNNING) { stalled.start("x", "pwd", emptyList(), null, directory = "$home/mount") { results += it } }
      repeat(LensProcesses.MAX_RUNNING) { assertEquals("no-directory", next().text("error")) }
      assertTrue(stalled.isIdle)
      stalled.start("after", "pwd", emptyList(), null, directory = "$home") { results += it }
      assertEquals("$home\n", next().text("stdout"))
    } finally {
      release.countDown()
      stalled.close()
    }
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
    // Programs that outlive the deadline below, since one that ends clears its queue and would let a blocked write go on.
    run("few", "sleep", "30", timeout = 30_000, input = true)
    awaitLaunch("few")
    run("many", "sleep", "30", timeout = 30_000, input = true)
    awaitLaunch("many")
    val small = "x".repeat(1024)
    val large = "x".repeat(64 * 1024)
    val written = CompletableFuture<Unit>()
    // Each limit on its own program, since small writes reach MAX_PENDING_WRITES long before MAX_PENDING_BYTES and large ones the other way round; both counts are past what the queue and a 64 KB pipe hold.
    thread(isDaemon = true) {
      repeat(400) { processes.write("many", small) }
      repeat(32) { processes.write("few", large) }
      written.complete(Unit)
    }
    // Not a time bound on the writes: a loaded CI machine took over a second for them, while a write that blocks never returns at all.
    written.get(5, TimeUnit.SECONDS)
  }

  @Test
  fun aWriteLargerThanTheQueueStillReachesAProgramThatReads() {
    run("a", "sh", "-c", "head -c 2097152 | wc -c", timeout = 30_000, input = true)
    processes.write("a", "x".repeat(2 * 1024 * 1024))
    assertEquals("2097152", next().text("stdout")?.trim())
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
    // A program that outlives the test, since one that ends clears its queue and would pass with no limit at all.
    run("a", "sleep", "30", timeout = 30_000, input = true)
    awaitLaunch("a")
    val megabyte = "x".repeat(1024 * 1024)
    // Four, so that without the limit three would wait, past the one write the limit lets go over it, while the pipe takes the start of the first.
    repeat(4) { processes.write("a", megabyte) }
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
    val fifo = fifo("child.pid")
    run("a", "sh", "-c", "sleep 30 & echo \$! > '$fifo'; wait", timeout = 1_000)
    // Read before the timeout ends the shell: until then the shell waits on the FIFO, where a file it had not written yet on a loaded machine failed the read.
    val child = pidFrom(fifo)
    assertEquals("timeout", next().text("error"))
    awaitEnd(child)
    assertTrue(ProcessHandle.of(child).map { !it.isAlive }.orElse(true), "the child outlived the timeout")
  }

  // Without a timeout, which a loaded CI machine could run out of before the output was written; next() bounds the wait.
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
    val slow = LensProcesses(home, environment = { environmentRead.await(30, TimeUnit.SECONDS); mapOf("PATH" to "/bin") })
    try {
      // Not a time bound on start: a start that waits for the environment holds until the latch, long after this deadline.
      CompletableFuture.runAsync { slow.start("a", "echo", listOf("late"), null) { results += it } }.get(5, TimeUnit.SECONDS)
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
    assertEquals("a", ended.poll(10, TimeUnit.SECONDS))
    assertNull(results.poll())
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

  private fun passed(vararg texts: String, ttys: Set<String> = emptySet()) = PassedValues(texts.toList(), ttys) { refusals += it }

  // A link to the device itself, never to a folder outside home such as /: a cleanup that follows it would delete what is there.
  private fun linkToZero() {
    Files.createSymbolicLink(home.resolve("disk").createDirectories().resolve("zero"), Path.of("/dev/zero"))
  }

  @Test
  fun aValueThatLeadsToADeviceThroughALinkIsRefused() {
    linkToZero()
    val direct = passed("$home/disk/zero")
    processes.start("direct", "cat", direct.texts, null, passed = direct) { results += it }
    assertEquals("invalid-params", next().text("error"))
    // Read from the folder another value names, as with git's -C.
    val split = passed("$home/disk", "zero")
    processes.start("split", "cat", split.texts, null, passed = split) { results += it }
    assertEquals("invalid-params", next().text("error"))
    val folder = passed("/dev")
    processes.start("folder", "ls", folder.texts, null, passed = folder) { results += it }
    assertEquals("invalid-params", next().text("error"))
    assertEquals(3, refusals.size)
    assertTrue(processes.isIdle)
  }

  @Test
  fun aLensPassesFilesTextAndItsOwnTerminal() {
    Files.writeString(home.resolve("note"), "text")
    val own = passed("$home/note", "note", "feature/x", "/dev/zero", "/no/such", ttys = setOf("/dev/zero"))
    processes.start("own", "echo", own.texts, null, passed = own) { results += it }
    assertEquals("${own.texts.joinToString(" ")}\n", next().text("stdout"))
    assertEquals(emptyList(), refusals.toList())
  }

  @Test
  fun aFolderNamedByARelativeValueIsReadFromToo() {
    linkToZero()
    assertTrue(reachesOtherDevice(listOf("disk", "zero"), home, emptySet()))
  }

  // A repository may hold such a link, as for a masked systemd unit.
  @Test
  fun aLinkToNullIsLetThrough() {
    Files.createSymbolicLink(home.resolve("masked"), Path.of("/dev/null"))
    assertFalse(reachesOtherDevice(listOf("masked"), home, emptySet()))
  }
}
