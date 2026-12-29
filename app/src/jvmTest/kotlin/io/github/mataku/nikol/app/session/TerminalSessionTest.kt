package io.github.mataku.nikol.app.session

import io.github.mataku.nikol.terminal.runtime.process.Bell
import io.github.mataku.nikol.terminal.runtime.process.PtyProcess
import io.github.mataku.nikol.app.state.TerminalEvent
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.PasteResult
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.runtime.process.shellEnvironment
import io.github.mataku.nikol.terminal.runtime.engine.FindCount
import io.github.mataku.nikol.terminal.runtime.engine.GhosttyKey
import io.github.mataku.nikol.terminal.runtime.engine.GridPoint
import io.github.mataku.nikol.terminal.runtime.engine.KeyInput
import io.github.mataku.nikol.terminal.runtime.engine.MouseAction
import io.github.mataku.nikol.terminal.runtime.engine.MouseButton
import io.github.mataku.nikol.terminal.runtime.engine.RowData
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail

class TerminalSessionTest {
  private val events = CopyOnWriteArrayList<TerminalEvent>()
  private val sessions = ArrayList<TerminalSession>()

  private fun session(process: TerminalProcess, size: GridSize = GridSize(80, 24)) =
    TerminalSession(process, size, Theme.DEFAULT, events = record).also {
      sessions += it
      it.start()
    }

  private fun shell(script: String) =
    session(PtyProcess(listOf("/bin/sh", "-c", script), shellEnvironment(System.getenv(), "/bin/sh"), killAfterMillis = 200))

  private val bell = Bell()
  private val record: (TerminalEvent) -> Unit = {
    events += it
    bell.ring()
  }

  private fun await(what: String, condition: () -> Boolean) = assertTrue(bell.await(10, condition), "timed out waiting for $what")

  private fun awaitScreen(what: String, session: TerminalSession, condition: (List<String>) -> Boolean) = try {
    runBlocking { withTimeout(10_000) { while (!condition(screen(session))) session.changed.receive() } }
  } catch (e: TimeoutCancellationException) {
    fail("timed out waiting for $what")
  }

  // Polled, as the app does: the system tells no one when a terminal's foreground program changes.
  private fun poll(what: String, condition: () -> Boolean) {
    val deadline = System.nanoTime() + 10_000_000_000L
    while (System.nanoTime() < deadline) {
      if (condition()) return
      @Suppress("SleepCall") Thread.sleep(5)
    }
    fail("timed out waiting for $what")
  }

  private val exited get() = events.any { it is TerminalEvent.Exited }

  private fun screen(session: TerminalSession): List<String> = buildList {
    session.readFrame(true) { _, row -> add(line(row)) }
  }

  private fun line(row: RowData) =
    row.codepoints.joinToString("") { if (it == 0) " " else String(Character.toChars(it)) }.trimEnd()

  @AfterTest
  fun releaseAll() = sessions.forEach { it.release() }

  @Test
  fun readsAllOutputWithoutAViewAndShowsTheWholeScreenLater() {
    // Past the scrollback's limit (EngineSettings.SCROLLBACK_BYTES, 10 MB), since a cell takes several bytes, and far past what a PTY holds unread.
    val session = shell("head -c 2097152 /dev/zero | tr '\\0' 'x'; printf '\\r\\nthe end'")
    await("exit") { exited }
    val rows = screen(session)
    assertEquals(24, rows.size)
    assertEquals("the end", rows.last())
    assertEquals("x".repeat(80), rows.first())
  }

  @Test
  fun repliesDoNotStopTheReaderWhenTheProgramDoesNotReadThem() {
    val session = shell("stty raw -echo; awk 'BEGIN{for(i=0;i<50000;i++) printf \"\\033[6n\"}'; printf 'the end'; sleep 0.3")
    awaitScreen("the end", session) { rows -> rows.any { "the end" in it } }
  }

  @Test
  fun inputReachesTheProgramAndTheEchoReachesTheScreen() {
    val session = shell("read line; echo \"got:\$line\"; sleep 5")
    session.input("日本語\r".toByteArray())
    awaitScreen("echo", session) { rows -> rows.any { it.startsWith("got:") } }
  }

  @Test
  fun resizeReachesBothTheProgramAndTheScreen() {
    val session = shell("trap 'stty size; sleep 5' WINCH; echo ready; while :; do sleep 0.05; done")
    awaitScreen("ready", session) { rows -> rows.any { it == "ready" } }
    session.resize(GridSize(100, 30), 10, 20)
    awaitScreen("size", session) { rows -> rows.any { it == "30 100" } }
    assertEquals(30, screen(session).size)
  }

  @Test
  fun signalsChangesForAView() {
    val session = shell("sleep 0.2; printf changed; sleep 5")
    runBlocking { withTimeout(10_000) { do session.changed.receive() while (screen(session).none { it == "changed" }) } }
  }

  private fun scrolledShell(): TerminalSession {
    val session = shell("i=0; while [ \$i -lt 60 ]; do echo line\$i; i=\$((i+1)); done; echo ready; sleep 5")
    awaitScreen("ready", session) { rows -> rows.any { it == "ready" } }
    while (session.changed.tryReceive().isSuccess) continue
    session.scroll(-10)
    assertFalse(screen(session).any { it == "ready" })
    return session
  }

  @Test
  fun scrollingSignalsAChange() {
    val session = scrolledShell()
    assertTrue(session.changed.tryReceive().isSuccess)
  }

  @Test
  fun inputReturnsTheViewportToTheBottom() {
    val session = scrolledShell()
    session.input("x".toByteArray())
    assertTrue(screen(session).any { it == "ready" })
  }

  @Test
  fun keysReturnTheViewportToTheBottom() {
    val session = scrolledShell()
    session.key(KeyInput(GhosttyKey.A, text = "a", unshifted = 'a'.code))
    assertTrue(screen(session).any { it == "ready" })
  }

  @Test
  fun typingClearsTheSelection() {
    val session = shell("echo hello; sleep 5")
    session.resize(GridSize(80, 24), 10, 20)
    awaitScreen("hello", session) { rows -> rows.any { it == "hello" } }
    session.selectPress(GridPoint(0, 0, 2.0, 5.0), 1)
    session.selectDrag(GridPoint(4, 0, 48.0, 5.0))
    assertEquals("hello", session.selectedText())
    session.input("x".toByteArray())
    assertEquals(null, session.selectedText())
  }

  @Test
  fun pastedTextReachesTheProgram() {
    val session = shell("read line; echo \"got:\$line\"; sleep 5")
    assertEquals(PasteResult.PASTED, session.paste("貼り付け\n", allowUnsafe = true))
    awaitScreen("echo", session) { rows -> rows.any { it.startsWith("got:貼") } }
  }

  private class FakeProcess : TerminalProcess {
    val written = StringBuilder()
    val calls = ArrayList<String>()
    lateinit var listener: TerminalProcess.Listener

    fun output(text: String) = text.toByteArray().let { listener.onOutput(it, it.size) }

    override fun start(size: GridSize, listener: TerminalProcess.Listener) {
      calls += "start ${size.cols}x${size.rows}"
      this.listener = listener
    }

    override fun write(bytes: ByteArray) {
      written.append(String(bytes))
    }

    override fun resize(size: GridSize) = Unit

    override fun resize(size: GridSize, cellWidth: Int, cellHeight: Int) {
      calls += "resize ${size.cols}x${size.rows} cell ${cellWidth}x$cellHeight"
    }

    override fun close() = listener.onExit(0)

    @Volatile var foreground: String? = null

    @Volatile var shellDirectory: String? = null

    @Volatile var foregroundIsShell = false

    override fun foreground(): Foreground? = foreground?.let { Foreground(1, it, foregroundIsShell) }

    override fun directory(): String? = shellDirectory

    override fun processId(): Int? = 42
  }

  @Test
  fun aKnownCellSizeReachesTheProcessBeforeItStarts() {
    val process = FakeProcess()
    TerminalSession(process, GridSize(80, 24), Theme.DEFAULT, cellWidth = 9, cellHeight = 18, events = record).also { sessions += it }.start()

    assertEquals(listOf("resize 80x24 cell 9x18", "start 80x24"), process.calls)
  }

  @Test
  fun withoutACellSizeTheProcessOnlyStarts() {
    val process = FakeProcess()
    session(process)

    assertEquals(listOf("start 80x24"), process.calls)
  }

  @Test
  fun theFirstResizeWithTheKnownCellSizeIsNotSentAgain() {
    val process = FakeProcess()
    val session = TerminalSession(process, GridSize(80, 24), Theme.DEFAULT, cellWidth = 9, cellHeight = 18, events = record).also { sessions += it }
    session.start()
    session.resize(GridSize(80, 24), 9, 18)

    assertEquals(listOf("resize 80x24 cell 9x18", "start 80x24"), process.calls)
  }

  private val point = GridPoint(2, 1, 25.0, 25.0)

  private fun fake(): Pair<FakeProcess, TerminalSession> {
    val process = FakeProcess()
    val session = session(process)
    session.resize(GridSize(80, 24), 10, 20)
    return process to session
  }

  @Test
  fun aSynchronizedUpdateIsShownOnlyWhenItEnds() {
    val (process, session) = fake()
    session.changed.tryReceive()
    process.output("\u001b[?2026hhalf")
    assertTrue(session.changed.tryReceive().isFailure)
    process.output(" done\u001b[?2026l")
    assertTrue(session.changed.tryReceive().isSuccess)
  }

  @Test
  fun aSynchronizedUpdateThatNeverEndsIsShownAfterASecond() {
    val (process, session) = fake()
    session.changed.tryReceive()
    process.output("\u001b[?2026hstuck")
    assertTrue(session.changed.tryReceive().isFailure)
    runBlocking { withTimeout(10_000) { session.changed.receive() } }
  }

  @Test
  fun theWheelScrollsTheScrollbackOnTheNormalScreen() {
    val (process, session) = fake()
    process.output((1..60).joinToString("\r\n") { "line$it" })
    session.wheel(-3, point, 0)
    assertEquals("line34", screen(session).first())
    assertEquals("", process.written.toString())
  }

  @Test
  fun theWheelIsReportedWhenTheProgramTracksTheMouse() {
    val (process, session) = fake()
    process.output("\u001b[?1000h\u001b[?1006h")
    session.wheel(-2, point, 0)
    assertEquals("\u001b[<64;3;2M".repeat(2), process.written.toString())
  }

  @Test
  fun theWheelSendsArrowKeysOnTheAlternateScreen() {
    val (process, session) = fake()
    process.output("\u001b[?1049h")
    session.wheel(2, point, 0)
    assertEquals("\u001b[B\u001b[B", process.written.toString())
  }

  @Test
  fun mouseReportsReachTheProgramOnlyWhenTracked() {
    val (process, session) = fake()
    assertFalse(session.mouse(MouseAction.PRESS, MouseButton.LEFT, 0, point))
    process.output("\u001b[?1000h\u001b[?1006h")
    assertTrue(session.isMouseTracking)
    assertTrue(session.mouse(MouseAction.PRESS, MouseButton.LEFT, 0, point))
    assertEquals("\u001b[<0;3;2M", process.written.toString())
  }

  @Test
  fun aChangeOfTheForegroundProcessIsReportedOnce() {
    val (process, session) = fake()
    session.checkForeground()
    process.foreground = "zsh"
    session.checkForeground()
    session.checkForeground()
    process.foreground = null
    session.checkForeground()
    process.foreground = "vim"
    session.checkForeground()
    process.foregroundIsShell = true
    session.checkForeground()
    assertEquals(
      listOf(
        TerminalEvent.ForegroundChanged("zsh", isShell = false),
        TerminalEvent.ForegroundChanged("vim", isShell = false),
        TerminalEvent.ForegroundChanged("vim", isShell = true),
      ),
      events.filterIsInstance<TerminalEvent.ForegroundChanged>(),
    )
  }

  @Test
  fun theHostChecksTheForegroundOfEveryTerminal() {
    val host = SessionHost(Theme.DEFAULT) { PtyProcess(listOf("/bin/sh", "-c", "exec sleep 5"), shellEnvironment(System.getenv(), "/bin/sh")) }
    host.create(TerminalId(1), GridSize.DEFAULT, null, null, record)
    poll("sleep in front") {
      host.checkForegrounds()
      TerminalEvent.ForegroundChanged("sleep", isShell = true) in events
    }
    host.release(TerminalId(1))
  }

  @Test
  fun aTerminalIsGivenOnlyAnAbsoluteDirectoryAndTheSpawnFallsBackFromOneThatIsGone() {
    val asked = CopyOnWriteArrayList<String?>()
    val host = SessionHost(Theme.DEFAULT) { directory ->
      asked += directory
      PtyProcess(listOf("/bin/sh", "-c", "sleep 5"), shellEnvironment(System.getenv(), "/bin/sh"))
    }
    val tmp = java.io.File(System.getProperty("java.io.tmpdir")).canonicalPath
    val directories = listOf(tmp, "/nonexistent/place", "relative/path", "/etc/hosts", null)
    directories.forEachIndexed { i, directory -> host.create(TerminalId(i + 1), GridSize.DEFAULT, directory, null, record) }
    assertEquals(listOf(tmp, "/nonexistent/place", null, "/etc/hosts", null), asked)
    directories.indices.forEach { host.release(TerminalId(it + 1)) }
  }

  @Test
  fun inputGivenAtCreationReachesTheShell() {
    val host = SessionHost(Theme.DEFAULT) { PtyProcess(listOf("/bin/sh", "-c", "read line; printf '\\033]2;%s\\007' \"${'$'}line\"; sleep 0.2"), shellEnvironment(System.getenv(), "/bin/sh")) }
    host.create(TerminalId(1), GridSize.DEFAULT, null, "typed\r", record)
    await("title") { TerminalEvent.TitleChanged("typed") in events }
    host.release(TerminalId(1))
  }

  @Test
  fun probeTellsWhereTheShellIsAndWhatRunsInFront() {
    val tmp = java.io.File(System.getProperty("java.io.tmpdir")).canonicalPath
    val host = SessionHost(Theme.DEFAULT) { directory -> PtyProcess(listOf("/bin/sh", "-c", "exec sleep 5"), shellEnvironment(System.getenv(), "/bin/sh"), directory) }
    host.create(TerminalId(1), GridSize.DEFAULT, tmp, null, record)
    poll("sleep in front") { host.probe(TerminalId(1))?.foreground?.name == "sleep" }
    val probe = host.probe(TerminalId(1))!!
    assertEquals(tmp, probe.directory)
    assertEquals(true, probe.foreground?.isShell)
    host.release(TerminalId(1))
  }

  @Test
  fun deliversStatusAndTitleEvents() {
    shell("printf '\\033]2;hello\\007\\033]7501;state=working:app=x\\033\\\\'; sleep 0.2")
    await("exit") { exited }
    assertContains(events, TerminalEvent.TitleChanged("hello"))
    assertEquals("x", events.filterIsInstance<TerminalEvent.StatusReported>().single().status.app)
    assertEquals(1, events.count { it is TerminalEvent.Exited })
  }

  @Test
  fun deliversDirectoryAndPromptEvents() {
    shell("printf '\\033]7;file://h/tmp\\007\\033]133;A\\007'; sleep 0.2")
    await("exit") { exited }
    assertContains(events, TerminalEvent.DirectoryChanged("file://h/tmp"))
    assertContains(events, TerminalEvent.PromptStarted)
  }

  @Test
  fun closeEndsTheProgramAndKeepsTheEngineAndItsLastScreenUntilReleased() {
    val session = shell("trap '' HUP; echo ready; while :; do sleep 0.1; done")
    awaitScreen("ready", session) { rows -> rows.any { it == "ready" } }
    session.close()
    await("exit") { exited }
    assertFalse(session.isReleased)
    assertTrue(screen(session).any { it == "ready" })
    session.release()
    assertTrue(session.isReleased)
    assertTrue(screen(session).isEmpty())
  }

  @Test
  fun releasingARunningSessionAlsoEndsItsProgram() {
    val session = shell("echo ready; sleep 20")
    awaitScreen("ready", session) { rows -> rows.any { it == "ready" } }
    session.release()
    assertTrue(screen(session).isEmpty())
    await("exit") { exited }
  }

  @Test
  fun manySessionsCanBeOpenedAndReleased() {
    repeat(30) {
      val before = events.count { it is TerminalEvent.Exited }
      val session = shell("printf x")
      session.close()
      await("exit $it") { events.count { it is TerminalEvent.Exited } > before }
      session.release()
    }
  }

  @Test
  fun theHostKeepsOneSessionPerTerminalUntilItIsReleased() {
    val host = SessionHost(Theme.DEFAULT) { PtyProcess(listOf("/bin/sh", "-c", "sleep 5"), shellEnvironment(System.getenv(), "/bin/sh")) }
    val id = TerminalId(1)
    host.create(id, GridSize.DEFAULT, null, null, record)
    val session = host.session(id)!!
    assertSame(session, host.session(id))
    host.close(id)
    await("exit") { exited }
    host.release(id)
    assertTrue(session.isReleased)
    assertNull(host.session(id))
  }

  @Test
  fun aTerminalCreatedWithoutASizeStartsAtTheSizeTheViewLastSet() {
    val host = SessionHost(Theme.DEFAULT) { PtyProcess(listOf("/bin/sh", "-c", "sleep 5"), shellEnvironment(System.getenv(), "/bin/sh")) }
    host.create(TerminalId(1), null, null, null, record)
    assertEquals(GridSize.DEFAULT, host.session(TerminalId(1))!!.size)
    host.session(TerminalId(1))!!.resize(GridSize(90, 20), 8, 17)
    host.create(TerminalId(2), null, null, null, record)
    assertEquals(GridSize(90, 20), host.session(TerminalId(2))!!.size)
    host.create(TerminalId(3), GridSize(50, 10), null, null, record)
    assertEquals(GridSize(50, 10), host.session(TerminalId(3))!!.size)
    (1..3).forEach { host.release(TerminalId(it)) }
  }
  private fun counts() = events.filterIsInstance<TerminalEvent.FindCounted>().map { it.count }

  @Test
  fun findingReportsTheCountWhenItChangesWithoutAView() {
    val session = scrolledShell()
    session.find("line1")
    await("count") { counts().lastOrNull() == FindCount(11, null, false) }
    screen(session)
    assertEquals(1, counts().count { it == FindCount(11, null, false) })
    assertTrue(session.findStep(older = true))
    screen(session)
    assertEquals(FindCount(11, 0, false), counts().last())
  }

  @Test
  fun aStepSignalsAChangeAndEndingTheSearchClearsTheHighlights() {
    val session = scrolledShell()
    session.find("ready")
    await("count") { counts().lastOrNull()?.total == 1 }
    while (session.changed.tryReceive().isSuccess) continue
    session.findStep(older = true)
    assertTrue(session.changed.tryReceive().isSuccess)
    session.find(null)
    assertNull(session.readFrame(true) { _, _ -> }.found)
  }
  @Test
  fun aNewQueryReportsItsCountEvenWhenItMatchesTheLastOne() {
    val session = scrolledShell()
    session.find("ready")
    await("first count") { counts().lastOrNull() == FindCount(1, null, false) }
    session.find("read")
    await("second count") { counts().count { it == FindCount(1, null, false) } == 2 }
  }

  @Test
  fun aReportSaysWhetherTheShellWasInFrontAndKeepsItsPlaceAmongTheEvents() {
    val (process, _) = fake()
    process.foreground = "fish"
    process.foregroundIsShell = true
    events.clear()
    process.output("\u001b]2;before\u0007\u001b]7501;state=working:app=x\u0007\u001b]2;after\u0007")
    assertEquals(
      listOf("before", "report:true", "after"),
      events.mapNotNull {
        when (it) {
          is TerminalEvent.TitleChanged -> it.title
          is TerminalEvent.StatusReported -> "report:${it.shellInFront}"
          else -> null
        }
      },
    )
    process.foregroundIsShell = false
    events.clear()
    process.output("\u001b]7501;state=idle:app=x\u0007")
    assertEquals(listOf(false), events.filterIsInstance<TerminalEvent.StatusReported>().map { it.shellInFront })
  }
}
