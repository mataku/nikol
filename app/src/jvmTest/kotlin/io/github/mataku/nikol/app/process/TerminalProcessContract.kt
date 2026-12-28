package io.github.mataku.nikol.app.process

import io.github.mataku.nikol.app.terminal.Foreground
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.app.terminal.TerminalProcess
import io.github.mataku.nikol.app.terminal.shellEnvironment
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.condition.OS
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

abstract class TerminalProcessContract {
  protected abstract fun newProcess(argv: List<String>, environment: Map<String, String>, directory: String? = null, fallbackDirectory: String? = null): TerminalProcess

  private val started = ArrayList<TerminalProcess>()

  protected class Recorder : TerminalProcess.Listener {
    private val output = AwaitedOutput()
    private val exited = CountDownLatch(1)
    @Volatile var code: Int? = null
    @Volatile var exits = 0

    val text: String get() = output.text

    override fun onOutput(buffer: ByteArray, length: Int) = output.write(buffer, length)

    override fun onExit(code: Int) {
      this.code = code
      exits++
      exited.countDown()
    }

    fun awaitExit(seconds: Long = 5) = exited.await(seconds, TimeUnit.SECONDS)

    fun exitsWithin(millis: Long) = exited.await(millis, TimeUnit.MILLISECONDS)

    fun awaitText(expected: String) = assertTrue(output.await { expected in it }, "no <$expected> in <$text>")
  }

  protected fun run(script: String, size: GridSize = GridSize(80, 24)): Pair<TerminalProcess, Recorder> {
    val process = newProcess(listOf("/bin/sh", "-c", script), shellEnvironment(System.getenv(), "/bin/sh"))
    started += process
    val recorder = Recorder()
    process.start(size, recorder)
    return process to recorder
  }

  @AfterTest
  fun closeAll() = started.forEach { it.close() }

  @Test
  fun deliversOutputAndExitCode() {
    val (_, recorder) = run("printf hello; exit 3")
    assertTrue(recorder.awaitExit())
    assertEquals("hello", recorder.text)
    assertEquals(3, recorder.code)
    assertEquals(1, recorder.exits)
  }

  @Test
  fun reportsDeathBySignalLikeAShell() {
    val (_, recorder) = run("kill -9 $$")
    assertTrue(recorder.awaitExit())
    assertEquals(137, recorder.code)
  }

  @Test
  fun hasAControllingTerminalAndTheGivenSize() {
    val (_, recorder) = run("stty size < /dev/tty", GridSize(101, 33))
    assertTrue(recorder.awaitExit())
    assertContains(recorder.text, "33 101")
  }

  @Test
  fun ctrlCInterruptsTheForegroundProgram() {
    val (process, recorder) = run("trap 'echo got-int; exit 5' INT; echo ready; while :; do sleep 0.05; done")
    recorder.awaitText("ready")
    process.write(byteArrayOf(3))
    assertTrue(recorder.awaitExit())
    assertContains(recorder.text, "got-int")
    assertEquals(5, recorder.code)
  }

  @Test
  fun resizeReachesTheProgram() {
    val (process, recorder) = run("trap 'stty size; exit' WINCH; echo ready; while :; do sleep 0.05; done")
    recorder.awaitText("ready")
    process.resize(GridSize(90, 20))
    assertTrue(recorder.awaitExit())
    assertContains(recorder.text, "20 90")
  }

  @Test
  fun inputReachesTheProgram() {
    val (process, recorder) = run("read line; echo \"got:\$line\"")
    process.write("日本語\n".toByteArray())
    assertTrue(recorder.awaitExit())
    assertContains(recorder.text, "got:日本語")
  }

  @Test
  fun exitIsReportedWhileABackgroundChildHoldsTheTerminal() {
    val (_, recorder) = run("trap '' HUP; sleep 8 & exit 0")
    assertTrue(recorder.awaitExit(3))
  }

  @Test
  fun exitIsReportedWhileABackgroundChildGoesOnWriting() {
    val (_, recorder) = run("trap '' HUP; (while echo more; do :; done) & exit 0")
    assertTrue(recorder.awaitExit(3))
  }

  @Test
  fun allAProgramPrintsBeforeItEndsIsDelivered() {
    val (_, recorder) = run("seq 20000; printf last")
    assertTrue(recorder.awaitExit())
    assertTrue(recorder.text.endsWith("20000\r\nlast"), recorder.text.takeLast(40))
  }

  @Test
  fun closeEndsAProgramThatIgnoresHangup() {
    val (process, recorder) = run("trap '' HUP; echo ready; while :; do sleep 0.1; done")
    recorder.awaitText("ready")
    process.close()
    assertTrue(recorder.awaitExit(6))
    assertEquals(1, recorder.exits)
  }

  @Test
  fun closeRightAfterStartEndsTheProgram() {
    val (process, recorder) = run("trap '' HUP; while :; do sleep 0.1; done")
    process.close()
    assertTrue(recorder.awaitExit(6))
    assertEquals(1, recorder.exits)
  }

  @Test
  fun inputAndSizeGivenRightAfterStartReachTheProgram() {
    val (process, recorder) = run("read line; stty size < /dev/tty; echo \"got:\$line\"")
    process.resize(GridSize(91, 21))
    process.write("now\n".toByteArray())
    assertTrue(recorder.awaitExit())
    assertContains(recorder.text, "21 91")
    assertContains(recorder.text, "got:now")
  }

  @Test
  fun writeDoesNotBlockWhenTheProgramDoesNotReadAndCloseStillWorks() {
    val (process, recorder) = run("stty raw -echo; echo ready; exec sleep 30")
    recorder.awaitText("ready")
    val payload = ByteArray(4_000_000) { 'x'.code.toByte() }
    // Not a time bound on the write: a CI runner once took over 0.5 s for it, while a write that blocks waits out the 30 s sleep.
    CompletableFuture.runAsync { process.write(payload) }.get(10, TimeUnit.SECONDS)
    assertFalse(recorder.exitsWithin(200))
    process.close()
    assertTrue(recorder.awaitExit(6))
  }

  @Test
  fun foregroundProcessFollowsTheProgramTheShellStartsAndTellsItFromTheShell() {
    needsZsh()
    val process = newProcess(listOf("/bin/zsh", "-f", "-i"), shellEnvironment(System.getenv(), "/bin/zsh"))
    started += process
    val recorder = Recorder()
    process.start(GridSize.DEFAULT, recorder)
    awaitForeground(process, "zsh")
    assertEquals(true, process.foreground()?.isShell)
    process.write("sleep 30\n".toByteArray())
    awaitForeground(process, "sleep")
    assertEquals(false, process.foreground()?.isShell)
    process.write(byteArrayOf(3))
    awaitForeground(process, "zsh")
  }

  // Nikol takes the shell back in front as the program's exit and drops its working and blocked records, so no command an agent runs may look like the shell.
  // The interactive zsh ends with a builtin: zsh execs a last command such as `sleep`, so the terminal stays with that ended group, and the script's `read` then stops it with SIGTTIN, which brings the shell back as Ctrl+Z would.
  @Test
  fun commandsAProgramRunsNeverPutTheShellInFront() {
    needsZsh()
    val folder = Files.createTempDirectory("nikol-agent").toFile()
    try {
      val agent = File(folder, "agent.sh")
      agent.writeText(
        """
        printf 'agent-%s\n' start
        read go
        sh -c 'sleep 0.2'
        sleep 0.2 | cat
        sleep 0.2 & wait
        /bin/zsh -f -i -c 'sleep 0.2; :'
        printf 'agent-%s\n' end
        read done
        """.trimIndent(),
      )
      val process = newProcess(listOf("/bin/zsh", "-f", "-i"), shellEnvironment(System.getenv(), "/bin/zsh"))
      started += process
      val recorder = Recorder()
      val start = CountDownLatch(1)
      val end = CountDownLatch(1)
      process.start(
        GridSize.DEFAULT,
        object : TerminalProcess.Listener by recorder {
          override fun onOutput(buffer: ByteArray, length: Int) {
            recorder.onOutput(buffer, length)
            val text = recorder.text
            if ("agent-start" in text) start.countDown()
            if ("agent-end" in text) end.countDown()
          }
        },
      )
      awaitForeground(process, "zsh")
      process.write("sh '${agent.path}'\n".toByteArray())
      assertTrue(start.await(5, TimeUnit.SECONDS))
      process.write("go\n".toByteArray())
      var samples = 0
      var shellSeen: Foreground? = null
      val deadline = System.nanoTime() + 10_000_000_000
      // Sampled without a pause: nothing reports a change of the terminal's foreground process group, and a pause could step over a moment the shell is in front.
      while (end.count > 0 && System.nanoTime() < deadline) {
        val foreground = process.foreground()
        if (foreground?.isShell == true && shellSeen == null) shellSeen = foreground
        samples++
      }
      assertEquals(0, end.count)
      assertTrue(samples > 10)
      if (shellSeen != null) fail("the shell was in front while the program ran: $shellSeen")
      // The program waits to be told to end: through the terminal server its output and the answers about the foreground come over different sockets, so a program ending right after its last line could be seen gone before the line arrives.
      process.write("done\n".toByteArray())
      awaitForeground(process, "zsh")
      assertEquals(true, process.foreground()?.isShell)
    } finally {
      folder.toPath().deleteRecursively()
    }
  }

  @Test
  fun foregroundProcessIsNullOnceTheProgramHasEnded() {
    val (process, recorder) = run("exit 0")
    assertTrue(recorder.awaitExit())
    assertNull(process.foreground()?.name)
  }

  /** Every Mac has zsh; on Linux it is a package of its own. */
  private fun needsZsh() {
    assumeTrue(OS.MAC.isCurrentOs || File("/bin/zsh").canExecute(), "zsh is not installed")
  }

  // Polled, as the app does: the system tells no one when a terminal's foreground group or a process's directory changes.
  private fun awaitForeground(process: TerminalProcess, expected: String) {
    val deadline = System.nanoTime() + 5_000_000_000
    while (process.foreground()?.name != expected && System.nanoTime() < deadline) @Suppress("SleepCall") Thread.sleep(10)
    assertEquals(expected, process.foreground()?.name)
  }

  @Test
  fun directoryFollowsTheShell() {
    needsZsh()
    val home = Files.createTempDirectory("nikol-pty").toFile().canonicalFile
    val inner = File(home, "inner").apply { mkdir() }
    try {
      val process = newProcess(listOf("/bin/zsh", "-f", "-i"), shellEnvironment(System.getenv(), "/bin/zsh"), home.path)
      started += process
      process.start(GridSize.DEFAULT, Recorder())
      awaitDirectory(process, home.path)
      process.write("cd inner\n".toByteArray())
      awaitDirectory(process, inner.path)
    } finally {
      home.toPath().deleteRecursively()
    }
  }

  @Test
  fun aDirectoryThatIsGoneFallsBack() {
    val fallback = Files.createTempDirectory("nikol-pty").toFile().canonicalFile
    try {
      val process = newProcess(listOf("/bin/sh", "-c", "pwd"), emptyMap(), "/nonexistent/nikol", fallback.path)
      started += process
      val recorder = Recorder()
      process.start(GridSize.DEFAULT, recorder)
      recorder.awaitText(fallback.path)
      assertTrue(recorder.awaitExit())
      assertEquals(0, recorder.code)
    } finally {
      fallback.toPath().deleteRecursively()
    }
  }

  private fun awaitDirectory(process: TerminalProcess, expected: String) {
    val deadline = System.nanoTime() + 5_000_000_000
    while (process.directory() != expected && System.nanoTime() < deadline) @Suppress("SleepCall") Thread.sleep(10)
    assertEquals(expected, process.directory())
  }

  @Test
  fun startFailureIsReported() {
    val process = newProcess(listOf("/nonexistent/program"), emptyMap())
    val recorder = Recorder()
    process.start(GridSize.DEFAULT, recorder)
    assertTrue(recorder.awaitExit())
    assertEquals(127, recorder.code)
  }
}

class PtyProcessTest : TerminalProcessContract() {
  override fun newProcess(argv: List<String>, environment: Map<String, String>, directory: String?, fallbackDirectory: String?): TerminalProcess {
    return PtyProcess(argv, environment, directory, fallbackDirectory, killAfterMillis = 200)
  }

  @Test
  fun aReplyReachesTheProgram() {
    val (process, recorder) = run("stty raw -echo; echo ready; head -c 1; echo end")
    recorder.awaitText("ready")
    process.reply("R".toByteArray())
    recorder.awaitText("Rend")
  }

  // A file full of queries, printed while the shell reads nothing, would otherwise queue an answer for each without end.
  @Test
  fun aReplyIsDroppedWhileMuchInputWaits() {
    val waiting = 1_100_000
    val gate = Files.createTempDirectory("nikol-pty").resolve("gate").also(::makeFifo)
    try {
      // The gate holds reading until the reply was given: reading earlier could let the waiting input fall under the limit first.
      val (process, recorder) = run("stty raw -echo; echo ready; : < '$gate'; head -c ${waiting + 1} | tr -d x; echo end")
      recorder.awaitText("ready")
      process.write(ByteArray(waiting) { 'x'.code.toByte() })
      process.reply("R".toByteArray())
      process.write("Z".toByteArray())
      releaseFifo(gate)
      recorder.awaitText("Zend")
      assertFalse("R" in recorder.text.substringAfter("ready"))
    } finally {
      gate.parent.deleteRecursively()
    }
  }
}

class DeferredProcessTest : TerminalProcessContract() {
  override fun newProcess(argv: List<String>, environment: Map<String, String>, directory: String?, fallbackDirectory: String?): TerminalProcess {
    return DeferredProcess { PtyProcess(argv, environment, directory, fallbackDirectory, killAfterMillis = 200) }
  }

  @Test
  fun startReturnsWhileTheProcessIsStillBeingChosenAndWhatCameMeanwhileReachesIt() {
    val chosen = CountDownLatch(1)
    val process = DeferredProcess {
      chosen.await()
      PtyProcess(listOf("/bin/sh", "-c", "stty raw -echo; head -c 2; stty size < /dev/tty"), shellEnvironment(System.getenv(), "/bin/sh"), killAfterMillis = 200)
    }
    val recorder = Recorder()
    // Not a time bound on start: a start that waits for the process to be chosen holds until the latch, which only this thread counts down.
    CompletableFuture.runAsync { process.start(GridSize(80, 24), recorder) }.get(10, TimeUnit.SECONDS)
    process.write("a".toByteArray())
    process.resize(GridSize(92, 22))
    process.reply("b".toByteArray())
    assertNull(process.processId())
    chosen.countDown()
    assertTrue(recorder.awaitExit())
    assertContains(recorder.text, "ab")
    assertContains(recorder.text, "22 92")
  }

  private class CallRecorder : TerminalProcess {
    val calls: MutableList<String> = Collections.synchronizedList(ArrayList())
    val closed = CountDownLatch(1)

    override fun start(size: GridSize, listener: TerminalProcess.Listener) {
      calls += "start ${size.cols}x${size.rows}"
    }

    override fun write(bytes: ByteArray) = Unit

    override fun resize(size: GridSize) {
      calls += "resize ${size.cols}x${size.rows}"
    }

    override fun resize(size: GridSize, cellWidth: Int, cellHeight: Int) {
      calls += "resize ${size.cols}x${size.rows} cell ${cellWidth}x$cellHeight"
    }

    override fun close() {
      calls += "close"
      closed.countDown()
    }

    override fun foreground(): Foreground? = null

    override fun directory(): String? = null

    override fun processId(): Int? = null
  }

  // Closed last, so that the close, passed on after every call made before the process was chosen, marks that all of them have reached it.
  private fun callsWhileChoosing(before: (DeferredProcess) -> Unit): List<String> {
    val chosen = CallRecorder()
    val choose = CountDownLatch(1)
    val process = DeferredProcess {
      choose.await()
      chosen
    }
    before(process)
    process.close()
    choose.countDown()
    assertTrue(chosen.closed.await(5, TimeUnit.SECONDS))
    return chosen.calls.toList()
  }

  @Test
  fun aCellSizeGivenBeforeTheProcessIsChosenReachesItBeforeItStarts() {
    val calls = callsWhileChoosing { process ->
      process.resize(GridSize(80, 24), 9, 18)
      process.start(GridSize(80, 24), Recorder())
    }

    assertEquals(listOf("resize 80x24 cell 9x18", "start 80x24", "close"), calls)
  }

  @Test
  fun resizesBeforeTheProcessIsChosenAreNotReplayedAfterItStarts() {
    val calls = callsWhileChoosing { process ->
      process.resize(GridSize(80, 24), 9, 18)
      process.start(GridSize(80, 24), Recorder())
      process.resize(GridSize(40, 24), 9, 18)
    }

    assertEquals(listOf("resize 40x24 cell 9x18", "start 40x24", "close"), calls)
  }

  @Test
  fun closeBeforeTheProcessIsChosenEndsItOnceStarted() {
    val chosen = CountDownLatch(1)
    val process = DeferredProcess {
      chosen.await()
      PtyProcess(listOf("/bin/sh", "-c", "trap '' HUP; while :; do sleep 0.1; done"), emptyMap(), killAfterMillis = 200)
    }
    val recorder = Recorder()
    process.start(GridSize.DEFAULT, recorder)
    process.close()
    chosen.countDown()
    assertTrue(recorder.awaitExit(6))
  }

  @Test
  fun aProcessThatCannotBeChosenEndsLikeOneThatCannotStart() {
    val process = DeferredProcess { error("no process") }
    val recorder = Recorder()
    process.start(GridSize.DEFAULT, recorder)
    assertTrue(recorder.awaitExit())
    assertEquals(127, recorder.code)
  }

  @Test
  fun aProcessWhoseStartThrowsEndsLikeOneThatCannotStart() {
    val throwing = object : TerminalProcess by PtyProcess(listOf("/bin/sh"), emptyMap()) {
      override fun start(size: GridSize, listener: TerminalProcess.Listener) = error("cannot start")
    }
    val process = DeferredProcess { throwing }
    val recorder = Recorder()
    process.start(GridSize.DEFAULT, recorder)
    assertTrue(recorder.awaitExit())
    assertEquals(127, recorder.code)
    process.write("ignored".toByteArray())
    assertNull(process.processId())
  }
}
