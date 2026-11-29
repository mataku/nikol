package io.github.mataku.nikol.control

import io.github.mataku.nikol.protocol.Codec
import io.github.mataku.nikol.protocol.ErrorCodes
import io.github.mataku.nikol.protocol.ListResult
import io.github.mataku.nikol.protocol.Methods
import io.github.mataku.nikol.protocol.Response
import io.github.mataku.nikol.protocol.SendParams
import io.github.mataku.nikol.protocol.StartParams
import io.github.mataku.nikol.protocol.StartResult
import io.github.mataku.nikol.protocol.WaitOutcome
import io.github.mataku.nikol.protocol.WaitParams
import io.github.mataku.nikol.protocol.WaitResult
import io.github.mataku.nikol.run.MonotonicClock
import io.github.mataku.nikol.run.RunId
import io.github.mataku.nikol.state.AppStore
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.FakeClipboard
import io.github.mataku.nikol.state.FakeHost
import io.github.mataku.nikol.state.TerminalEvent
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalProbe
import io.github.mataku.nikol.terminal.Foreground
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.ProgramStatus.State
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AgentRunServiceTest {
  private val root = Files.createTempDirectory("nikol-runs")
  private val runsDir = root.resolve("runs")
  private val work = Files.createDirectories(root.resolve("work"))
  private val storeThread = Executors.newSingleThreadExecutor()
  private val host = FakeHost()
  private val store = AppStore(host, FakeClipboard()) { storeThread.execute(it) }
  private val parents = mutableMapOf(CALLER_PID to SHELL_PID, SHELL_PID to 1)
  private val service = AgentRunService(
    runsDir,
    state = { store.state.value },
    run = { command -> storeThread.execute { store.run(command) } },
    probe = host::probe,
    parentOf = parents::get,
    clock = MonotonicClock::millis,
  )
  private val caller: TerminalId

  init {
    onStore { store.run(Command.CreateWorkspace()) }
    caller = store.state.value.active!!
    host.probes[caller] = TerminalProbe(null, null, SHELL_PID)
  }

  @AfterTest
  fun cleanUp() {
    storeThread.shutdownNow()
    root.toFile().deleteRecursively()
  }

  private fun onStore(block: () -> Unit) {
    storeThread.submit(block).get(5, TimeUnit.SECONDS)
  }

  private fun call(line: String, pid: Int = CALLER_PID, peerGone: () -> Boolean = { false }): Response =
    Codec.decodeResponse(service.handle(pid, line, peerGone))

  private fun start(agent: String? = "codex", directory: Path = work): Response =
    call(Codec.request(Methods.START, StartParams.serializer(), StartParams(agent, directory.toString(), "Implement it.")))

  private fun started(): StartResult = Codec.result(start(), StartResult.serializer())

  private fun waitFor(run: Int, seconds: Int = 5, pid: Int = CALLER_PID): WaitResult =
    Codec.result(call(Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(run, seconds)), pid), WaitResult.serializer())

  private fun agentInForeground(terminal: TerminalId) {
    event(terminal, TerminalEvent.ForegroundChanged("codex", isShell = false))
    host.probes[terminal] = (host.probes[terminal] ?: TerminalProbe(null, null)).copy(foreground = Foreground(9, "codex", isShell = false))
  }

  // A process in the worker's tab, as a worker's own command would be.
  private fun inWorkerTab(run: Int): Int {
    val worker = worker(run)
    host.probes[worker] = (host.probes[worker] ?: TerminalProbe(null, null)).copy(processId = WORKER_SHELL_PID)
    parents[WORKER_PID] = WORKER_SHELL_PID
    parents[WORKER_SHELL_PID] = 1
    return WORKER_PID
  }

  private fun worker(run: Int): TerminalId = store.state.value.runs.getValue(RunId(run)).terminal

  private fun event(terminal: TerminalId, event: TerminalEvent) = onStore { host.listeners.getValue(terminal)(event) }

  private fun report(terminal: TerminalId, state: State) =
    event(terminal, TerminalEvent.StatusReported(ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "codex", "", "")))

  private fun folder(run: Int): Path = Path.of(store.state.value.runs.getValue(RunId(run)).folder)

  @Test
  fun aCallerOutsideNikolsTabsIsRefused() {
    val response = call(Codec.request(Methods.LIST), pid = 4242)
    assertEquals(ErrorCodes.NOT_IN_NIKOL, response.error?.code)
  }

  @Test
  fun startWritesTheRunFilesAndOpensTheWorkerTab() {
    val run = started()
    val folder = folder(run.run)
    assertTrue(folder.startsWith(runsDir))
    assertTrue(folder.fileName.toString().startsWith("${run.run}-"))
    assertTrue(folder.resolve("prompt.md").readText().startsWith("Implement it.\n\nWhen you have finished, write your final report to `$folder/result.md`."))
    assertTrue(folder.resolve("start.sh").readText().contains("exec 'codex' '--add-dir' '$folder'"))
    assertEquals("sh '$folder/start.sh'\r", host.inputs[worker(run.run)])
    assertEquals(store.state.value.workspaces.single().tabs[1].id.value, run.tab)
  }

  @Test
  fun anUnknownAgentIsRefusedWithTheNamesNikolKnows() {
    val response = start(agent = "gemini")
    assertEquals(ErrorCodes.UNKNOWN_AGENT, response.error?.code)
    assertTrue(response.error!!.message.contains("claude, codex"), response.error!!.message)
  }

  @Test
  fun withoutANameTheWorkerIsTheAgentRunningInTheCallersTab() {
    event(caller, TerminalEvent.ForegroundChanged("claude", isShell = false))
    event(caller, TerminalEvent.StatusReported(ProgramStatus(State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")))
    val run = Codec.result(start(agent = null), StartResult.serializer())
    assertEquals("claude", store.state.value.runs.getValue(RunId(run.run)).agent)
    assertTrue(folder(run.run).resolve("start.sh").readText().contains("exec 'claude' '--dangerously-skip-permissions'"))
  }

  @Test
  fun withoutANameAndNoAgentInTheCallersTabTheCallerIsAskedForOne() {
    val response = start(agent = null)
    assertEquals(ErrorCodes.NO_AGENT, response.error?.code)
    assertTrue(response.error!!.message.contains("--agent"), response.error!!.message)
  }

  @Test
  fun aMissingFolderIsRefused() {
    assertEquals(ErrorCodes.NO_DIRECTORY, start(directory = root.resolve("nowhere")).error?.code)
  }

  @Test
  fun waitReturnsTheResultOnceDoneIsReported() {
    val run = started().run
    val terminal = worker(run)
    event(terminal, TerminalEvent.ForegroundChanged("codex", isShell = false))
    report(terminal, State.WORKING)
    folder(run).resolve("result.md").writeText("All done.")
    report(terminal, State.DONE)
    assertEquals(WaitResult(WaitOutcome.RESULT, "All done."), waitFor(run))
  }

  @Test
  fun waitTimesOutWhileTheWorkerWorks() {
    val run = started().run
    event(worker(run), TerminalEvent.ForegroundChanged("codex", isShell = false))
    report(worker(run), State.WORKING)
    assertEquals(WaitResult(WaitOutcome.TIMEOUT), waitFor(run, seconds = 1))
  }

  @Test
  fun theSameBlockedReportIsAnsweredOnce() {
    val run = started().run
    event(worker(run), TerminalEvent.ForegroundChanged("codex", isShell = false))
    report(worker(run), State.BLOCKED)
    assertEquals(WaitOutcome.ATTENTION, waitFor(run).outcome)
    assertEquals(WaitOutcome.TIMEOUT, waitFor(run, seconds = 1).outcome)
  }

  @Test
  fun aClosedWorkerTabEndsTheWait() {
    val run = started().run
    event(worker(run), TerminalEvent.Exited(0))
    assertEquals(WaitResult(WaitOutcome.ENDED), waitFor(run))
  }

  @Test
  fun anUnknownRunIsAnError() {
    val response = call(Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(99, 1)))
    assertEquals(ErrorCodes.UNKNOWN_RUN, response.error?.code)
  }

  @Test
  fun sendRemovesTheOldResultAndSubmitsTheText() {
    val run = started().run
    val terminal = worker(run)
    agentInForeground(terminal)
    report(terminal, State.DONE)
    val result = folder(run).resolve("result.md").apply { writeText("First.") }
    assertTrue(call(Codec.request(Methods.SEND, SendParams.serializer(), SendParams(run, "Now fix the tests."))).ok)
    assertEquals(2, store.state.value.runs.getValue(RunId(run)).instructions)
    assertFalse(result.exists())
    assertEquals(listOf(terminal to "Now fix the tests."), host.submitted)
  }

  @Test
  fun sendIsRefusedWhileTheShellHasTheForeground() {
    val run = started().run
    val response = call(Codec.request(Methods.SEND, SendParams.serializer(), SendParams(run, "rm -rf ~")))
    assertEquals(ErrorCodes.NOT_RUNNING, response.error?.code)
    assertTrue(host.submitted.isEmpty())
  }

  @Test
  fun sendIsRefusedWhenTheSystemAlreadyHasTheShellBack() {
    val run = started().run
    event(worker(run), TerminalEvent.ForegroundChanged("codex", isShell = false))
    host.probes[worker(run)] = TerminalProbe(null, Foreground(3, "fish", isShell = true))
    val response = call(Codec.request(Methods.SEND, SendParams.serializer(), SendParams(run, "rm -rf ~")))
    assertEquals(ErrorCodes.NOT_RUNNING, response.error?.code)
    assertTrue(host.submitted.isEmpty())
  }

  @Test
  fun aWorkerCannotStartOrSteerRuns() {
    val run = started().run
    val pid = inWorkerTab(run)
    val start = call(Codec.request(Methods.START, StartParams.serializer(), StartParams("claude", work.toString(), "Escape.")), pid)
    assertEquals(ErrorCodes.WORKER, start.error?.code)
    val send = call(Codec.request(Methods.SEND, SendParams.serializer(), SendParams(run, "Hi.")), pid)
    assertEquals(ErrorCodes.WORKER, send.error?.code)
    assertEquals(1, store.state.value.runs.size)
  }

  @Test
  fun aRunOfAnotherWorkspaceIsUnknownThere() {
    val run = started().run
    onStore { store.run(Command.CreateWorkspace()) }
    host.probes[store.state.value.active!!] = TerminalProbe(null, null, OTHER_SHELL_PID)
    parents[OTHER_PID] = OTHER_SHELL_PID
    parents[OTHER_SHELL_PID] = 1
    val response = call(Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(run, 1)), OTHER_PID)
    assertEquals(ErrorCodes.UNKNOWN_RUN, response.error?.code)
  }

  @Test
  fun waitStopsWhenItsCallerHasGone() {
    val run = started().run
    agentInForeground(worker(run))
    report(worker(run), State.WORKING)
    val started = System.nanoTime()
    call(Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(run, 30)), peerGone = { true })
    assertTrue(System.nanoTime() - started < 5_000_000_000L)
  }

  @Test
  fun aResultThatIsALinkIsNotRead() {
    val run = started().run
    val terminal = worker(run)
    agentInForeground(terminal)
    val secret = root.resolve("secret.txt").apply { writeText("secret") }
    Files.createSymbolicLink(folder(run).resolve("result.md"), secret)
    report(terminal, State.DONE)
    assertEquals(WaitResult(WaitOutcome.RESULT, null), waitFor(run))
  }

  @Test
  fun aLongResultIsCut() {
    val run = started().run
    val terminal = worker(run)
    agentInForeground(terminal)
    folder(run).resolve("result.md").writeText("x".repeat(5 * 1024 * 1024))
    report(terminal, State.DONE)
    val text = waitFor(run).result!!
    assertTrue(text.length < 4 * 1024 * 1024 + 200, "${text.length}")
    assertTrue(text.endsWith("[nikol: the report was cut at 4 MiB]"), text.takeLast(80))
  }

  @Test
  fun listShowsTheRunsOfTheCallersWorkspace() {
    val run = started().run
    event(worker(run), TerminalEvent.ForegroundChanged("codex", isShell = false))
    report(worker(run), State.WORKING)
    val listed = Codec.result(call(Codec.request(Methods.LIST)), ListResult.serializer())
    assertEquals(listOf(run), listed.runs.map { it.run })
    assertEquals("working", listed.runs.single().state)
  }

  @Test
  fun aRequestOfAnotherVersionIsRefused() {
    val response = call("""{"version":99,"method":"agent.list","params":{}}""")
    assertEquals(ErrorCodes.VERSION, response.error?.code)
  }

  @Test
  fun removingOldRunFoldersLeavesWhatTheirLinksPointAt() {
    val outside = Files.createDirectories(root.resolve("outside")).also { it.resolve("keep.txt").writeText("keep") }
    val old = Files.createDirectories(runsDir.resolve("1-1"))
    Files.createSymbolicLink(old.resolve("home"), outside)
    Files.setLastModifiedTime(old, java.nio.file.attribute.FileTime.fromMillis(0))
    val linked = Files.createSymbolicLink(runsDir.resolve("2-2"), outside)
    service.removeOldRunFolders()
    assertFalse(old.exists())
    assertTrue(outside.resolve("keep.txt").exists())
    assertTrue(Files.isSymbolicLink(linked))
  }

  @Test
  fun oldRunFoldersAreRemoved() {
    val old = Files.createDirectories(runsDir.resolve("1-1"))
    Files.setLastModifiedTime(old, java.nio.file.attribute.FileTime.fromMillis(0))
    val recent = Files.createDirectories(runsDir.resolve("2-2"))
    service.removeOldRunFolders()
    assertFalse(old.exists())
    assertTrue(recent.exists())
  }

  private companion object {
    const val CALLER_PID = 30
    const val SHELL_PID = 20
    const val WORKER_PID = 60
    const val WORKER_SHELL_PID = 50
    const val OTHER_PID = 80
    const val OTHER_SHELL_PID = 70
  }
}
