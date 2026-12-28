package io.github.mataku.nikol.app.process

import io.github.mataku.nikol.app.NEEDS_LATER_APPS
import io.github.mataku.nikol.platform.process.Libc
import io.github.mataku.nikol.platform.process.ServerLibc
import io.github.mataku.nikol.app.session.KeptServer
import io.github.mataku.nikol.app.session.SessionHost
import io.github.mataku.nikol.app.state.KeptTerminals
import io.github.mataku.nikol.app.state.TerminalEvent
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.app.terminal.ProgramStatus
import io.github.mataku.nikol.app.terminal.TerminalProcess
import io.github.mataku.nikol.terminal.protocol.ControlCodec
import io.github.mataku.nikol.terminal.protocol.ControlMessage
import io.github.mataku.nikol.terminal.protocol.EventLog
import io.github.mataku.nikol.terminal.protocol.FrameDecoder
import io.github.mataku.nikol.terminal.protocol.PROTOCOL_VERSION
import io.github.mataku.nikol.terminal.protocol.RecordedEvent
import io.github.mataku.nikol.terminal.protocol.TerminalColors
import io.github.mataku.nikol.terminal.protocol.WindowSize
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.app.terminal.shellEnvironment
import io.github.mataku.nikol.app.vt.TerminalEngine
import io.github.mataku.nikol.app.vt.Vt
import io.github.mataku.nikol.test.support.macOnly
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

// What a terminal's socket holds unread: the send and the receive buffer nikol_socketpair sets, 1 MiB each.
private const val SOCKET_BUFFERS = 2 * 1024 * 1024

class KeptTerminalsTest {
  private val folder = serverFolder()
  private val clients = ArrayList<TerminalServerClient>()
  private val size = GridSize(80, 24)
  private val marks = createTempDirectory("nikol-marks").toFile()

  @AfterTest
  fun stop() {
    clients.forEach {
      it.shutDown()
      it.hangUp()
    }
    TerminalServerClient.connect(folder.path)?.let {
      it.shutDown()
      it.hangUp()
    }
    waitUntil { !File(folder, SOCKET_FILE).exists() }
    // First, since it ends a loop a failed test left, and deleting the folder throws while a server still writes there.
    marks.toPath().deleteRecursively()
    folder.toPath().deleteRecursively()
  }

  // A shell waits for a file the test puts down, rather than sleeping for a guessed time, so that a program acts while the app is away at once.
  // The loop's sleep stays in the shell's process group without set -m, so the shell stays the program in front.
  private fun waitFor(mark: File) = "while [ ! -e '${mark.path}' ]; do sleep 0.05; done"

  // A program's file mark can appear while its last output is still in the PTY; an app that looks too early leaves and looks again.
  // Polled: the server tells a client nothing about a terminal it is not attached to.
  private fun <T> lookUntil(look: (TerminalServerClient) -> T, ready: (T) -> Boolean): T {
    val deadline = System.nanoTime() + 10_000_000_000
    while (true) {
      val client = reconnect()
      val seen = look(client)
      if (ready(seen) || System.nanoTime() > deadline) return seen
      leave(client)
      @Suppress("SleepCall") Thread.sleep(20)
    }
  }

  private class Recorder : TerminalProcess.Listener {
    private val output = AwaitedOutput()
    private val exited = CountDownLatch(1)

    @Volatile var code: Int? = null

    val bytes: ByteArray get() = output.bytes
    val text: String get() = output.text

    override fun onOutput(buffer: ByteArray, length: Int) = output.write(buffer, length)

    override fun onExit(code: Int) {
      this.code = code
      exited.countDown()
    }

    fun awaitExit(seconds: Long = 5) = exited.await(seconds, TimeUnit.SECONDS)

    fun exitsWithin(millis: Long) = exited.await(millis, TimeUnit.MILLISECONDS)

    fun awaitText(expected: String) = assertTrue(output.await(10) { expected in it }, "no <$expected> in <$text>")

    fun awaitOutput(done: (String) -> Boolean) = output.await(10, done)
  }

  private object Quiet : TerminalEngine.Events {
    override fun onReply(bytes: ByteArray) = Unit

    override fun onStatus(status: ProgramStatus) = Unit

    override fun onTitle(title: String) = Unit

    override fun onDirectory(reported: String) = Unit

    override fun onPromptStarted() = Unit
  }

  private fun client(): TerminalServerClient = startServer(folder).also { clients += it }

  // Asked again, as the app does: the server refuses a new app until it has seen the last one leave, which it tells no one.
  private fun reconnect(): TerminalServerClient {
    var again: TerminalServerClient? = null
    waitUntil { TerminalServerClient.connect(folder.path)?.also { again = it } != null }
    return assertNotNull(again, "the server never took the app back").also { clients += it }
  }

  private fun open(client: TerminalServerClient, script: String): Pair<RemoteProcess, Recorder> {
    val process = RemoteProcess(client, listOf("/bin/sh", "-c", script), shellEnvironment(System.getenv(), "/bin/sh"))
    val recorder = Recorder()
    process.start(size, recorder)
    return process to recorder
  }

  private fun leave(client: TerminalServerClient) {
    client.keep(true)
    client.hangUp()
    client.gone.get(10, TimeUnit.SECONDS)
  }

  private fun attach(client: TerminalServerClient, live: String): Pair<RemoteProcess, ByteArray> =
    when (val attachment = RemoteProcess.attach(client, live, size, Theme.DEFAULT)) {
      is RemoteProcess.Attachment.Running -> attachment.process to attachment.snapshot
      is RemoteProcess.Attachment.Ended -> fail("the terminal ended with ${attachment.code}")
    }

  private fun screen(snapshot: ByteArray, output: ByteArray = ByteArray(0)): List<String> {
    val engine = TerminalEngine(size, Theme.DEFAULT, Quiet, snapshot)
    engine.feed(output, output.size)
    val rows = ArrayList<String>()
    engine.readFrame(true) { _, row ->
      rows += buildString { for (x in 0 until row.cols) if (row.codepoints[x] != 0) appendCodePoint(row.codepoints[x]) else append(' ') }.trimEnd()
    }
    engine.close()
    return rows
  }

  @Test
  fun aKeptProgramRunsOnAndTakesInputAfterTheAppComesBack() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val (process, recorder) = open(first, "echo before; read line; echo got \$line; sleep 30")
    recorder.awaitText("before")
    val live = checkNotNull(process.liveId())
    val pid = checkNotNull(process.processId())
    leave(first)
    val second = reconnect()
    assertEquals(listOf(live), second.welcome.running.map { it.live })
    assertEquals(pid, second.welcome.running.single().pid)
    val (again, snapshot) = attach(second, live)
    assertContains(screen(snapshot), "before")
    val later = Recorder()
    again.start(size, later)
    again.write("hello\n".toByteArray())
    later.awaitText("got hello")
    assertEquals(pid, again.processId())
  }

  // The server keeps its copy of a handed socket until the app says it has it, so an app that goes first must not leave the server writing the terminal's snapshot to it for ever.
  @Test
  fun anAppThatLeavesBeforeItsSocketArrivesDoesNotHoldTheTerminal() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val live = openWithLongSnapshot(first)
    leave(first)
    silentApp().use { it.attachLong(live) }
    attach(reconnect(), live)
  }

  // The server takes the next app before it has let go of every terminal of the last one, and must not take the next app's terminals from it then.
  @Test
  fun anAppKeepsItsTerminalsWhileTheServerStillLetsGoOfTheLastAppsOnes() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    // The server lets go of the terminals in the order they were opened: it waits at the first, and letting go of the last tells that it is past the one between.
    val held = openWithLongSnapshot(first)
    val (process, recorder) = open(first, "echo up; read line; echo got \$line; sleep 30")
    recorder.awaitText("up")
    val live = checkNotNull(process.liveId())
    val (lastProcess, lastRecorder) = open(first, "echo up; sleep 30")
    lastRecorder.awaitText("up")
    val last = checkNotNull(lastProcess.liveId())
    leave(first)
    silentApp().use { gone ->
      val unread = gone.attachLong(held)
      val end = gone.attach(last).second
      gone.hangUp()
      val second = reconnect()
      val (again, _) = attach(second, live)
      val later = Recorder()
      again.start(size, later)
      gone.close(unread)
      gone.awaitEnd(end)
      again.write("hello\n".toByteArray())
      later.awaitText("got hello")
    }
  }

  // Runs a program that has printed so much that the server cannot write the terminal's snapshot to a socket nobody reads.
  private fun openWithLongSnapshot(client: TerminalServerClient): String {
    val printed = File(marks, "printed").also { makeFifo(it.toPath()) }
    // A color for each letter, since the scrollback kept of plain text makes a snapshot that fits in the socket.
    val row = (1..<size.cols).joinToString("") { "\\033[3${1 + it % 2}mx" }
    val (process, _) = open(client, "yes \"\$(printf '$row')\" | head -n 10000; : > '${printed.path}'; sleep 30")
    readFifo(printed.toPath())
    return checkNotNull(process.liveId())
  }

  private fun silentApp(): SilentApp {
    var admitted: SilentApp? = null
    // Refused until the server has seen the last app leave.
    waitUntil {
      val app = SilentApp(ServerLibc.connect(File(folder, SOCKET_FILE).path) ?: return@waitUntil false)
      val welcomed = runCatching { app.greet() }.getOrDefault(false)
      if (welcomed) admitted = app else app.close()
      welcomed
    }
    return assertNotNull(admitted, "the server never took the app")
  }

  // An app that never says Received, unlike a TerminalServerClient, which says it as soon as it reads the message.
  private inner class SilentApp(private val control: Int) : AutoCloseable {
    // Not a plain read, which leaves a socket that came with the message open in this process, where nothing could close it.
    private val receiver = ServerLibc.Receiver(control, 4096)
    private val decoder = FrameDecoder()
    private val messages = ArrayDeque<ControlMessage>()
    private val arrived = ArrayDeque<Int>()
    private val open = mutableSetOf(control)
    private var ids = 0

    // Keep comes at once, so that a server too slow to answer in time does not end the programs when this app goes.
    fun greet(): Boolean {
      ServerLibc.receiveTimeout(control, 5_000)
      return say(ControlMessage.Hello(PROTOCOL_VERSION, Vt.version)) && say(ControlMessage.Keep(true)) && hear() is ControlMessage.Welcome
    }

    /** The size of the terminal's snapshot and the socket it comes on. */
    fun attach(live: String): Pair<Int, Int> {
      say(ControlMessage.Attach(++ids, live, WindowSize(size.cols, size.rows, 0, 0), TerminalColors(0, 0, 0, IntArray(TerminalColors.PALETTE_SIZE))))
      return assertIs<ControlMessage.Attached>(hear()).snapshotBytes to arrived.removeFirst()
    }

    /** The socket of a terminal whose snapshot the server is still writing to it. */
    fun attachLong(live: String): Int {
      val (snapshotBytes, socket) = attach(live)
      assertTrue(snapshotBytes > SOCKET_BUFFERS, "a snapshot of $snapshotBytes bytes fits in the socket, so the server never waited")
      return socket
    }

    fun awaitEnd(socket: Int) {
      ServerLibc.receiveTimeout(socket, 10_000)
      Arena.ofConfined().use { arena ->
        val buffer = arena.allocate(4096)
        var count: Long
        do count = Libc.read.invoke(socket, buffer, buffer.byteSize()) as Long while (count > 0)
        assertEquals(0L, count, "the server never let go of the terminal")
      }
    }

    fun hangUp() = close(control)

    fun close(fd: Int) {
      if (open.remove(fd)) Libc.close.invoke(fd) as Int
    }

    override fun close() {
      open.toList().forEach(::close)
      receiver.close()
    }

    private fun say(message: ControlMessage) = TerminalServerClient.writeAll(control, ControlCodec.encode(message))

    private fun hear(): ControlMessage? {
      while (messages.isEmpty()) {
        val received = receiver.receive()
        arrived += received.fds
        open += received.fds
        if (received.count <= 0) return null
        val bytes = receiver.buffer.asSlice(0, received.count).toArray(JAVA_BYTE)
        messages += decoder.push(bytes, bytes.size)
      }
      return messages.removeFirst()
    }
  }

  // A Received for the first id would let go of the copy kept for the second before the app has it.
  @Test
  fun theServerRefusesATerminalAttachedTwiceOnOneConnection() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val (process, recorder) = open(first, "echo started; sleep 30")
    recorder.awaitText("started")
    val live = checkNotNull(process.liveId())
    leave(first)
    val second = reconnect()
    second.keep(true)
    val ignore = object : TerminalServerClient.Terminal {
      override fun opened(pid: Int, socket: Int, live: String, snapshotBytes: Int, eventBytes: Int) {
        Libc.close.invoke(socket) as Int
      }

      override fun exited(code: Int) = Unit
    }
    val window = WindowSize(size.cols, size.rows, 0, 0)
    val colors = TerminalColors(0, 0, 0, IntArray(TerminalColors.PALETTE_SIZE))
    second.attach(ignore, live, window, colors)
    second.attach(ignore, live, window, colors)
    second.gone.get(10, TimeUnit.SECONDS)
    assertFalse(second.isAlive)
  }

  // Bytes lost or sent twice where the snapshot meets the output would break the run of numbers on the screen.
  @Test
  fun theSnapshotMeetsTheOutputWithoutAGapOrAnOverlap() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val stop = File(marks, "stop")
    // Counts until told to stop rather than to a fixed number: a small one can be reached before the app is back, and a large one takes a slow machine longer than the test waits.
    // Ends with the folder too, which goes after the test: a failed test that cannot reach the server again would leave the loop running for good.
    val (process, recorder) = open(first, "i=0; while [ -d '${marks.path}' ] && [ ! -e '${stop.path}' ]; do echo \$i; i=\$((i+1)); done; sleep 30")
    recorder.awaitText("\n100\r")
    val live = checkNotNull(process.liveId())
    leave(first)
    val second = reconnect()
    val (again, snapshot) = attach(second, live)
    val later = Recorder()
    again.start(size, later)
    // Only the first lines, fewer than the screen has: more would scroll the place where the two meet off the screen.
    val lines = 10
    val arrived = later.awaitOutput { text -> text.count { it == '\n' } >= lines }
    stop.createNewFile()
    assertTrue(arrived, "fewer than $lines lines came after the snapshot: <${later.text}>")
    val firstLines = later.text.split('\n').take(lines).joinToString("") { "$it\n" }
    val numbers = screen(snapshot, firstLines.toByteArray()).filter { it.isNotEmpty() }.map { it.toInt() }
    assertTrue(numbers.size > lines, "nothing of the snapshot is on the screen: $numbers")
    assertEquals((numbers.first()..numbers.last()).toList(), numbers)
  }

  @Test
  fun aTerminalThatEndedWhileTheAppWasAwayIsReportedOnce() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val (stays, staysRecorder) = open(first, "echo up; sleep 30")
    val go = File(marks, "go")
    val (ends, endsRecorder) = open(first, "echo up; ${waitFor(go)}; exit 3")
    staysRecorder.awaitText("up")
    endsRecorder.awaitText("up")
    val ended = checkNotNull(ends.liveId())
    leave(first)
    go.createNewFile()
    val second = lookUntil({ it }) { it.welcome.ended.isNotEmpty() }
    assertEquals(listOf(checkNotNull(stays.liveId())), second.welcome.running.map { it.live })
    assertEquals(listOf(ended to 3), second.welcome.ended.map { it.live to it.code })
    leave(second)
    assertEquals(emptyList(), reconnect().welcome.ended)
  }

  @Test
  fun theServerEndsAfterItsLastKeptTerminalAndLeavesItsExitBehind() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val go = File(marks, "go")
    val (process, recorder) = open(first, "echo up; ${waitFor(go)}; exit 4")
    recorder.awaitText("up")
    val live = checkNotNull(process.liveId())
    leave(first)
    go.createNewFile()
    waitUntil { !File(folder, SOCKET_FILE).exists() }
    assertEquals("$live 4\n", File(folder, TerminalServerFolder.ENDED_FILE).readText())
  }

  // Keep is reset once an app leaves, so a peer that then connects and goes without a word must not be taken for an app that kept nothing.
  @Test
  fun aPeerThatLeavesWithoutHelloEndsNoKeptProgram() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val (process, recorder) = open(first, "echo up; sleep 30")
    recorder.awaitText("up")
    val live = checkNotNull(process.liveId())
    leave(first)
    // Refused until the server has seen the app leave, and a refused peer proves nothing.
    waitUntil { silentPeerAdmitted() }
    var again: TerminalServerClient? = null
    waitUntil { TerminalServerClient.connect(folder.path)?.also { again = it; clients += it } != null }
    assertEquals(listOf(live), assertNotNull(again).welcome.running.map { it.live })
  }

  @Test
  fun aPeerThatNeverSaysHelloIsLetGoAndKeepsNothingFromTheNextApp() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val (process, recorder) = open(first, "echo up; sleep 60")
    recorder.awaitText("up")
    val live = checkNotNull(process.liveId())
    leave(first)
    // A refused peer is closed at once, which would pass for being let go, so the peer stays only once a read of it waits.
    var admitted: Int? = null
    waitUntil {
      val fd = ServerLibc.connect(File(folder, SOCKET_FILE).path) ?: return@waitUntil false
      ServerLibc.receiveTimeout(fd, 200)
      val read = Arena.ofConfined().use { arena -> Libc.read.invoke(fd, arena.allocate(1), 1L) as Long }
      if (read < 0) admitted = fd else Libc.close.invoke(fd) as Int
      admitted != null
    }
    val idle = checkNotNull(admitted)
    try {
      // The server lets a silent peer go after 1 s; the read ends then, with nothing, rather than at this timeout.
      ServerLibc.receiveTimeout(idle, 5_000)
      val started = System.nanoTime()
      val read = Arena.ofConfined().use { arena -> Libc.read.invoke(idle, arena.allocate(1), 1L) as Long }
      assertEquals(0L, read)
    } finally {
      Libc.close.invoke(idle) as Int
    }
    var again: TerminalServerClient? = null
    waitUntil { TerminalServerClient.connect(folder.path)?.also { again = it; clients += it } != null }
    assertEquals(listOf(live), assertNotNull(again).welcome.running.map { it.live })
  }

  // Connects, says nothing, and hangs up; whether the server took it as its app, which it tells only by not closing the connection at once.
  private fun silentPeerAdmitted(): Boolean {
    val fd = ServerLibc.connect(File(folder, SOCKET_FILE).path) ?: return false
    ServerLibc.receiveTimeout(fd, 500)
    val read = Arena.ofConfined().use { arena -> Libc.read.invoke(fd, arena.allocate(1), 1L) as Long }
    Libc.close.invoke(fd) as Int
    return read < 0
  }

  @Test
  fun programsEndWhenTheAppLeavesWithoutKeepingThem() {
    val first = client()
    val (process, recorder) = open(first, "echo up; sleep 30")
    recorder.awaitText("up")
    val pid = checkNotNull(process.processId()).toLong()
    first.hangUp()
    assertTrue(awaitGone(pid))
    assertFalse(ProcessHandle.of(pid).isPresent)
    waitUntil { !File(folder, SOCKET_FILE).exists() }
    assertEquals(null, TerminalServerClient.connect(folder.path))
  }

  @Test
  fun aSecondAppIsRefusedWhileOneIsConnected() {
    macOnly(NEEDS_LATER_APPS)
    client()
    assertEquals(null, TerminalServerClient.connect(folder.path))
  }

  // SocketProbe run with the test's own java rather than a script in /usr/bin/python3, a shim whose first call on a fresh CI machine took longer than the test waits.
  // A refusal arrives at once and admitted is told only by the wait running out, so the wait stays well under the server's HELLO_TIMEOUT (1 s):
  // past it the server closes a silent peer it admitted, which a longer wait read as a refusal.
  private fun probe(seconds: Double): List<String> {
    val java = ProcessHandle.current().info().command().orElseThrow()
    val classPath = listOf(KeptTerminalsTest::class.java, Unit::class.java).map { File(it.protectionDomain.codeSource.location.toURI()).path }.distinct().joinToString(File.pathSeparator)
    return listOf(java, "-cp", classPath, "io.github.mataku.nikol.app.process.SocketProbeKt", File(folder, SOCKET_FILE).path, seconds.toString())
  }

  // A program in a tab must not get every other tab's input.
  @Test
  fun aProgramInATerminalCannotConnect() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val go = File(marks, "go")
    val probed = File(marks, "probed").also { makeFifo(it.toPath()) }
    val command = probe(0.5).joinToString(" ") { "'$it'" }
    val (process, recorder) = open(first, "echo up; ${waitFor(go)}; $command; : > '${probed.path}'; sleep 30")
    recorder.awaitText("up")
    val live = checkNotNull(process.liveId())
    leave(first)
    go.createNewFile()
    readFifo(probed.toPath())
    val answers = listOf("refused", "answered", "admitted")
    val screen = lookUntil({ screen(attach(it, live).second) }) { lines -> answers.any { answer -> lines.any { answer in it } } }
    assertContains(screen, "refused")
  }

  @Test
  fun aSandboxedProcessCannotConnect() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    leaveOpen(first)
    val sandboxed = ProcessBuilder(listOf("/usr/bin/sandbox-exec", "-p", "(version 1)(allow default)") + probe(0.5)).start()
    assertEquals("refused", sandboxed.inputStream.bufferedReader().readText().trim())
    val plain = ProcessBuilder(probe(0.5)).start()
    assertEquals("admitted", plain.inputStream.bufferedReader().readText().trim())
  }

  // A second server would take the socket's name, and the first, with its programs, could never be reached again.
  @Test
  fun aSecondServerInTheSameFolderLeavesTheFirstReachableWithoutTheAppWaitingForIt() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val (process, recorder) = open(first, "echo up; sleep 30")
    recorder.awaitText("up")
    leave(first)
    val started = System.nanoTime()
    val second = runCatching { startServer(folder) }.getOrNull()
    second?.let { clients += it }
    assertTrue(System.nanoTime() - started < 2_000_000_000L)
    val again = reconnect()
    assertEquals(listOf(checkNotNull(process.liveId())), again.welcome.running.map { it.live })
  }

  @Test
  fun anAppLaunchedRightAfterAQuitGetsAServer() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val (_, recorder) = open(first, "trap '' HUP; echo up; while :; do sleep 0.1; done")
    recorder.awaitText("up")
    first.hangUp()
    waitUntil(2) { TerminalServerClient.find(folder.path) != TerminalServerClient.Found.Busy }
    assertTrue(runCatching { client() }.isSuccess)
  }

  @Test
  fun aBusyServerIsNotMistakenForNone() {
    macOnly(NEEDS_LATER_APPS)
    client()
    assertEquals(TerminalServerClient.Found.Busy, TerminalServerClient.find(folder.path))
  }

  @Test
  fun theFirstOutputOfANewTerminalReachesTheApp() {
    repeat(20) {
      val (_, recorder) = open(client(), "echo first")
      assertTrue(recorder.awaitExit())
      assertContains(recorder.text, "first")
      val server = clients.removeLast().also { it.hangUp() }
      // The next start shares the folder, and while this server still holds the folder's lock the new one exits at once.
      assertTrue(awaitGone(checkNotNull(server.serverPid).toLong()), "the terminal server outlived its app")
    }
  }

  private fun attachWithEvents(client: TerminalServerClient, live: String): EventLog =
    (RemoteProcess.attach(client, live, size, Theme.DEFAULT) as RemoteProcess.Attachment.Running).events

  @Test
  fun reportsWhileTheAppIsAwayComeBackInOrderWithoutTheShellsOwn() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    // The status is printed by a child that is in front, as an agent's would be; the shell's own report is not taken.
    val report = "printf '\\033]7501;state=working:app=fake\\007'"
    val go = File(marks, "go")
    val reported = File(marks, "reported").also { makeFifo(it.toPath()) }
    // set -m comes only now, so that the child gets a process group of its own and is the program in front, while the loop's sleep before it is not.
    val (process, recorder) = open(first, "$report; echo up; ${waitFor(go)}; set -m; /bin/sh -c \"$report; : > '${reported.path}'; sleep 2\"; sleep 30")
    recorder.awaitText("up")
    val live = checkNotNull(process.liveId())
    leave(first)
    go.createNewFile()
    readFifo(reported.toPath())
    val log = lookUntil({ attachWithEvents(it, live) }) { log -> log.events.any { it is RecordedEvent.Status } }
    val kinds = log.events.map {
      when (it) {
        is RecordedEvent.Foreground -> if (it.isShell) "shell" else "program"
        is RecordedEvent.Status -> "status:${it.app}"
        is RecordedEvent.Prompt -> "prompt"
        is RecordedEvent.Detached -> "detached"
      }
    }
    assertEquals(1, kinds.count { it == "status:fake" }, kinds.toString())
    assertEquals("program", kinds[kinds.indexOf("status:fake") - 1], kinds.toString())
    assertTrue(kinds.indexOf("detached") in 0 until kinds.indexOf("status:fake"), kinds.toString())
    assertTrue(log.events.zipWithNext().all { (a, b) -> a.ageMillis >= b.ageMillis })
    assertFalse(log.cut)
  }

  @Test
  fun aProgramThatStartsAndEndsWhileTheAppIsAwayIsRecordedByTheServerItself() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val go = File(marks, "go")
    val done = File(marks, "done").also { makeFifo(it.toPath()) }
    // set -m comes only after the wait, whose own sleeps would otherwise each be a program in front. The sleep is shorter than the second a timer would take to notice it.
    val (process, recorder) = open(first, "echo up; ${waitFor(go)}; set -m; sleep 0.3; : > '${done.path}'; read line")
    recorder.awaitText("up")
    val live = checkNotNull(process.liveId())
    leave(first)
    go.createNewFile()
    readFifo(done.toPath())
    val log = lookUntil({ attachWithEvents(it, live) }) { log ->
      val away = log.events.dropWhile { it !is RecordedEvent.Detached }.filterIsInstance<RecordedEvent.Foreground>()
      away.any { !it.isShell } && away.lastOrNull()?.isShell == true
    }
    assertFalse(log.cut)
  }

  @Test
  fun aTabConnectsAgainWithItsScreenTitleAndPastEvents() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val title = "printf '\\033]2;kept title\\007'"
    val (process, recorder) = open(first, "$title; echo on screen; sleep 30")
    recorder.awaitText("on screen")
    val live = checkNotNull(process.liveId())
    leave(first)
    val second = reconnect()
    val kept = object : KeptServer {
      override fun kept() = KeptTerminals(second.welcome.running.mapTo(HashSet()) { it.live }, emptyMap())

      override fun attach(live: String, size: GridSize, theme: Theme) = reattach(second, live, size, theme)

      override fun keepOnQuit() = second.keep(true)

      override fun discard(lives: Set<String>) = discard(second, lives)
    }
    val events = java.util.concurrent.LinkedBlockingQueue<TerminalEvent>()
    val host = SessionHost(Theme.DEFAULT, kept) { error("no new shell") }
    val ready = java.util.concurrent.CountDownLatch(1)
    host.prepare(setOf(live), size) { ready.countDown() }
    assertTrue(ready.await(10, TimeUnit.SECONDS))
    host.create(TerminalId(1), size, null, null, live) { events += it }
    assertTrue(events.poll(5, TimeUnit.SECONDS) is TerminalEvent.Replayed)
    assertEquals(TerminalEvent.TitleChanged("kept title"), events.poll(5, TimeUnit.SECONDS))
    val session = checkNotNull(host.session(TerminalId(1)))
    assertEquals(live, session.probe().live)
    host.close(TerminalId(1))
  }

  @Test
  fun aDiscardedTerminalEnds() {
    macOnly(NEEDS_LATER_APPS)
    val first = client()
    val (process, recorder) = open(first, "echo up; sleep 30")
    recorder.awaitText("up")
    val pid = checkNotNull(process.processId()).toLong()
    val live = checkNotNull(process.liveId())
    leave(first)
    discard(reconnect(), setOf(live))
    assertTrue(awaitGone(pid))
    assertFalse(ProcessHandle.of(pid).isPresent)
  }

  @Test
  fun aTerminalAnAppShowsIsNotDiscarded() {
    val first = client()
    val (process, recorder) = open(first, "echo up; sleep 30")
    recorder.awaitText("up")
    first.discard(checkNotNull(process.liveId()))
    // Bounded by a time: nothing marks the moment after which a wrong discard could no longer end the program.
    assertFalse(recorder.exitsWithin(500))
    assertTrue(ProcessHandle.of(checkNotNull(process.processId()).toLong()).isPresent)
  }

  @Test
  fun anEndedFileThatCannotBeReadIsDroppedOnce() {
    val file = File(folder, TerminalServerFolder.ENDED_FILE)
    file.writeBytes(byteArrayOf(0xff.toByte(), 0xfe.toByte(), '\n'.code.toByte()) + "${"a".repeat(32)} 3\n".toByteArray())
    assertEquals(listOf("a".repeat(32) to 3), TerminalServers.readEnded(folder).map { it.live to it.code })
    assertFalse(file.exists())
    file.writeText("x")
    file.setReadable(false)
    assertEquals(emptyList(), TerminalServers.readEnded(folder))
    assertFalse(file.exists())
  }

  private fun leaveOpen(client: TerminalServerClient) {
    val (_, recorder) = open(client, "echo up; sleep 30")
    recorder.awaitText("up")
    leave(client)
  }
}

// For what reports no event to the test: a socket file removed, what the server tells a new client.
private fun waitUntil(seconds: Long = 10, condition: () -> Boolean) {
  val deadline = System.nanoTime() + seconds * 1_000_000_000
  while (!condition() && System.nanoTime() < deadline) @Suppress("SleepCall") Thread.sleep(20)
}
