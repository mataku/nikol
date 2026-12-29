package io.github.mataku.nikol.terminal.runtime.server

import io.github.mataku.nikol.terminal.runtime.process.AwaitedOutput
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcessContract
import io.github.mataku.nikol.terminal.runtime.process.awaitGone
import io.github.mataku.nikol.terminal.runtime.process.makeFifo
import io.github.mataku.nikol.terminal.runtime.process.releaseFifo
import io.github.mataku.nikol.platform.process.Libc
import io.github.mataku.nikol.platform.process.ServerLibc
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import io.github.mataku.nikol.terminal.runtime.process.shellEnvironment
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.foreign.Arena
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.io.path.readSymbolicLink
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemoteProcessTest : TerminalProcessContract() {
  private val server = startServer()

  override fun newProcess(argv: List<String>, environment: Map<String, String>, directory: String?, fallbackDirectory: String?): TerminalProcess =
    RemoteProcess(server, argv, environment, directory, fallbackDirectory)

  @AfterTest
  fun stopServer() = server.hangUp()
}

class TerminalServerTest {
  private val folder = serverFolder()
  private val server = startServer(folder)

  @AfterTest
  fun stopServer() = server.hangUp()

  // A server that could not listen would leave kept programs out of reach, so such a folder runs the terminals inside the app.
  @Test
  fun aServerIsStartedOnlyWhereItsSocketPathFits() {
    val capacity = 103
    val fits = "/" + "a".repeat(capacity - 1 - "/$SOCKET_FILE".length)
    assertTrue(TerminalServerClient.socketFits(fits, capacity))
    assertFalse(TerminalServerClient.socketFits(fits + "a", capacity))
    // Counted in bytes, as the address holds them.
    assertFalse(TerminalServerClient.socketFits(fits.dropLast(1) + "é", capacity))
  }

  // As on a Mac where Nikol never ran: ~/Library/Application Support/nikol does not exist yet.
  @Test
  fun aServerStartsInAFolderWhoseParentIsMissing() {
    val folder = File(serverFolder(), "nikol/server")
    val other = startServer(folder)
    try {
      assertTrue(other.isAlive)
    } finally {
      other.hangUp()
    }
  }

  @Test
  fun aLockFileThatCannotBeOpenedIsNotTakenForAHeldFolder() {
    val folder = serverFolder()
    Files.createSymbolicLink(File(folder, "lock").toPath(), File(folder, "elsewhere").toPath())
    val failure = assertFailsWith<IllegalStateException> { startServer(folder) }
    assertFalse(failure is TerminalServerClient.FolderHeld, failure.toString())
  }

  // A program that cannot start ends at once with 127 and no output, so only the log tells why.
  @Test
  fun aProgramThatCannotStartIsLoggedWithTheReason() {
    val folder = serverFolder()
    val other = startServer(folder, helper = File(folder, "missing-helper").path)
    try {
      val recorder = Recorder()
      RemoteProcess(other, listOf("/bin/sh", "-c", "true"), shellEnvironment(System.getenv(), "/bin/sh")).start(GridSize(80, 24), recorder)
      assertTrue(recorder.awaitExit())
      assertEquals(127, recorder.code)
      assertContains(serverLog(folder), "cannot start /bin/sh through ${File(folder, "missing-helper").path}: No such file or directory")
    } finally {
      other.hangUp()
    }
  }

  @Test
  fun aNewServerStartsItsLogAfresh() {
    val folder = serverFolder()
    File(folder, "log").writeText("from the server before\n")
    val other = startServer(folder)
    try {
      assertFalse("from the server before" in serverLog(folder))
    } finally {
      other.hangUp()
    }
  }

  @Test
  fun aServerStartedInAFolderAnotherHoldsSaysSo() {
    val folder = serverFolder()
    val first = startServer(folder)
    try {
      assertFailsWith<TerminalServerClient.FolderHeld> { startServer(folder) }
    } finally {
      first.hangUp()
    }
  }

  private class Recorder : TerminalProcess.Listener {
    private val output = AwaitedOutput()
    private val exited = CountDownLatch(1)

    @Volatile var code: Int? = null

    val text: String get() = output.text

    override fun onOutput(buffer: ByteArray, length: Int) = output.write(buffer, length)

    override fun onExit(code: Int) {
      this.code = code
      exited.countDown()
    }

    fun awaitExit(seconds: Long = 5) = exited.await(seconds, TimeUnit.SECONDS)

    override fun toString() = "exit $code, output <$text>"

    fun awaitText(expected: String) = assertTrue(output.await { expected in it }, "no <$expected> in <$text>")
  }

  private fun run(script: String): Pair<RemoteProcess, Recorder> {
    val process = RemoteProcess(server, listOf("/bin/sh", "-c", script), shellEnvironment(System.getenv(), "/bin/sh"))
    val recorder = Recorder()
    process.start(GridSize(80, 24), recorder)
    return process to recorder
  }

  // A descriptor left open in a program would let it write to the server, or to another tab's terminal.
  @Test
  fun aProgramGetsOnlyItsTerminal() {
    val (_, recorder) = run("for n in \$(seq 3 64); do [ -e /dev/fd/\$n ] && echo open:\$n; done; echo checked")
    assertTrue(recorder.awaitExit())
    assertContains(recorder.text, "checked")
    assertFalse("open:" in recorder.text, recorder.text)
  }

  @Test
  fun programsThatIgnoreHangupEndWhenTheAppHangsUp() {
    val (process, recorder) = run("trap '' HUP; echo ready; while :; do sleep 0.1; done")
    recorder.awaitText("ready")
    val pid = checkNotNull(process.processId())
    server.hangUp()
    assertTrue(recorder.awaitExit(6))
    assertFalse(server.isAlive)
    assertTrue(awaitGone(pid.toLong()))
    assertFalse(ProcessHandle.of(pid.toLong()).isPresent)
  }

  @Test
  fun theServerExitsWhenTheAppHangsUp() {
    val pid = checkNotNull(server.serverPid).toLong()
    server.hangUp()
    assertTrue(awaitGone(pid))
    assertFalse(ProcessHandle.of(pid).isPresent)
  }

  // An attach that timed out has left; its socket arriving just after must not be kept, which would leak it and hold the server's link to the terminal.
  @Test
  fun aSocketThatArrivesAfterLeavingIsClosedAtOnce() {
    val process = RemoteProcess(server, emptyList(), emptyMap())
    process.leave()
    val (late, other) = ServerLibc.pair()
    assertFalse(process.connected(1, late, "0".repeat(32)))
    ServerLibc.receiveTimeout(other, 2000)
    val read = Arena.ofConfined().use { arena -> Libc.read.invoke(other, arena.allocate(1), 1L) as Long }
    Libc.close.invoke(other) as Int
    assertEquals(0L, read)
    assertNull(process.liveId())
  }

  @Test
  fun aTerminalOpenedAfterTheServerWentEndsAtOnce() {
    server.hangUp()
    val (_, recorder) = run("echo never")
    assertTrue(recorder.awaitExit(2))
    assertEquals(TerminalServerClient.SERVER_GONE, recorder.code)
  }

  // A file full of queries, printed while the shell reads nothing, would otherwise queue an answer for each without end.
  @Test
  fun theServerDropsAnAnswerWhileMuchInputWaits() {
    // More than the server's limit on waiting input (1 MiB) and the socket's send and receive buffers (1 MiB each) together:
    // once the app has sent it all, the server has read all but what the buffers hold, so more than the limit waits whatever the machine's load.
    val waiting = 4 shl 20
    val folder = serverFolder()
    val sent = File(folder, "sent").also { makeFifo(it.toPath()) }
    val hold = File(folder, "hold").also { makeFifo(it.toPath()) }
    val gate = File(folder, "gate").also { makeFifo(it.toPath()) }
    // The gate holds reading until the server has parsed the query: reading earlier would let the waiting input fall under its limit first.
    // "parsed" comes after the program held at another FIFO, so in a later read of the output, which the server forwards only after it parsed the earlier ones.
    val script = "stty raw -echo; echo ready; : < ${sent.path}; printf '\\033[c'; : < ${hold.path}; echo parsed; : < ${gate.path}; head -c ${waiting + 1} | tr -d x; " +
      "s=''; while IFS= read -r -s -k 1 c && [[ \$c != Q ]]; do s+=\$c; done; print -n 'REST:'; print -rn -- \$s | od -An -tx1 | tr -d ' \\n'; print ':END'"
    val process = RemoteProcess(server, listOf("/bin/zsh", "-f", "-c", script), shellEnvironment(System.getenv(), "/bin/zsh"))
    val allSent = CountDownLatch(1)
    val bytes = AtomicLong()
    process.afterSend = { if (bytes.addAndGet(it.toLong()) == waiting + 1L) allSent.countDown() }
    val recorder = Recorder()
    process.start(GridSize(80, 24), recorder)
    recorder.awaitText("ready")
    process.write(ByteArray(waiting) { 'x'.code.toByte() })
    process.write("Z".toByteArray())
    assertTrue(allSent.await(10, TimeUnit.SECONDS), "the app never sent the input")
    releaseFifo(sent.toPath())
    releaseFifo(hold.toPath())
    recorder.awaitText("parsed")
    releaseFifo(gate.toPath())
    // Sent once head has ended, which could otherwise read it; an answer that was queued would come before it.
    recorder.awaitText("Z")
    process.write("Q".toByteArray())
    recorder.awaitText(":END")
    assertContains(recorder.text, "ZREST::END")
  }

  @Test
  fun anAnswerReachesTheProgramWhenLittleInputWaits() {
    val script = "stty raw -echo; printf '\\033[c'; s=''; while IFS= read -r -s -k 1 c; do s+=\$c; [[ \$c == c ]] && break; done; print -n 'REST:'; print -rn -- \$s | od -An -tx1 | tr -d ' \\n'; print ':END'"
    val process = RemoteProcess(server, listOf("/bin/zsh", "-f", "-c", script), shellEnvironment(System.getenv(), "/bin/zsh"))
    val recorder = Recorder()
    process.start(GridSize(80, 24), recorder)
    recorder.awaitText(":END")
    assertContains(recorder.text, "REST:1b5b3f")
  }

  // Opened with descriptor 3 alone, its first PTY or socket would take 0 to 2, and what it prints would go into a tab.
  @Test
  fun theServerPrintsNowhere() {
    val pid = checkNotNull(server.serverPid)
    val proc = File("/proc/$pid/fd")
    val names = if (proc.exists()) {
      (0..2).map { proc.toPath().resolve("$it").readSymbolicLink().toString() }
    } else {
      val lsof = ProcessBuilder("/usr/sbin/lsof", "-a", "-p", pid.toString(), "-d", "0,1,2", "-Fn").start()
      lsof.inputStream.bufferedReader().readLines().filter { it.startsWith("n") }.map { it.removePrefix("n") }
    }
    assertEquals(listOf("/dev/null", "/dev/null", "/dev/null"), names)
  }

  @Test
  fun manyForegroundQueriesAllGetAnswers() {
    val (process, recorder) = run("echo ready; sleep 30")
    recorder.awaitText("ready")
    // Each query is a round trip that may wait up to FOREGROUND_TIMEOUT_MILLIS, so every extra one is another chance for a loaded machine to fail it; answers paired with the wrong query show within a few hundred.
    repeat(500) { assertTrue(process.foreground() != null) }
  }

  @Test
  fun theControlSocketTakesMoreThanTheDefaultEightKilobytes() {
    val (first, second) = ServerLibc.pair()
    try {
      assertTrue(ServerLibc.sendBufferBytes(first) >= ServerLibc.SOCKET_BUFFER_BYTES)
    } finally {
      Libc.close.invoke(first) as Int
      Libc.close.invoke(second) as Int
    }
  }

  // More than SessionHost.ATTACH_THREADS and than a CI machine has cores, so that terminals start and print at the same moment; each is a shell and a sleep, whose load every other test beside this one would feel.
  @Test
  fun manyTerminalsRunSideBySide() {
    val runs = (1..8).map { n -> run("echo start-$n; sleep 0.2; echo end-$n") }
    runs.forEachIndexed { i, (_, recorder) ->
      assertTrue(recorder.awaitExit())
      assertContains(recorder.text, "end-${i + 1}", message = "$recorder; the server's log: <${serverLog(folder)}>")
    }
  }
}
