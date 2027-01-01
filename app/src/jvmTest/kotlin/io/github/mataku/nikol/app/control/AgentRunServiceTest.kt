package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.app.persist.SavedTab
import io.github.mataku.nikol.app.persist.SavedWorkspace
import io.github.mataku.nikol.agent.protocol.AnswerParams
import io.github.mataku.nikol.agent.protocol.AskOutcome
import io.github.mataku.nikol.agent.protocol.AskParams
import io.github.mataku.nikol.agent.protocol.AskResult
import io.github.mataku.nikol.agent.protocol.CloseParams
import io.github.mataku.nikol.agent.protocol.Codec
import io.github.mataku.nikol.agent.protocol.ErrorCodes
import io.github.mataku.nikol.agent.protocol.GuideResult
import io.github.mataku.nikol.agent.protocol.ListResult
import io.github.mataku.nikol.agent.protocol.Methods
import io.github.mataku.nikol.agent.protocol.Response
import io.github.mataku.nikol.agent.protocol.RoleSummary
import io.github.mataku.nikol.agent.protocol.RolesResult
import io.github.mataku.nikol.agent.protocol.SendParams
import io.github.mataku.nikol.agent.protocol.StartParams
import io.github.mataku.nikol.agent.protocol.StartResult
import io.github.mataku.nikol.agent.protocol.RunStop
import io.github.mataku.nikol.agent.protocol.StopReason
import io.github.mataku.nikol.agent.protocol.WaitOutcome
import io.github.mataku.nikol.agent.protocol.WaitParams
import io.github.mataku.nikol.agent.protocol.WaitResult
import io.github.mataku.nikol.app.delegation.MonotonicClock
import io.github.mataku.nikol.app.delegation.workerSettings
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.project.Project
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.app.state.AppStore
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.FakeClipboard
import io.github.mataku.nikol.app.state.FakeHost
import io.github.mataku.nikol.app.state.TerminalEvent
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalProbe
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import io.github.mataku.nikol.app.state.AppState
import kotlin.io.path.deleteRecursively
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import java.util.concurrent.LinkedBlockingQueue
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
  private val rolesDir = Files.createDirectories(root.resolve("roles"))
  private val work = Files.createDirectories(root.resolve("work"))
  private val storeThread = Executors.newSingleThreadExecutor()
  private val closing = LinkedBlockingQueue<TerminalId>()
  private val host = FakeHost().apply { onClose = closing::add }
  private val project = Project(ProjectId("a".repeat(32)), "Ruby", "", "", listOf(work.toString()))
  private val projects = ProjectFolder(RoleFiles(rolesDir), root.resolve("projects")).apply { save(project) }
  private val store = AppStore(host, FakeClipboard(), projectFiles = projects) { storeThread.execute(it) }
  private val parents = mutableMapOf(CALLER_PID to SHELL_PID, SHELL_PID to 1)
  private val service = AgentRunService(
    runsDir,
    RoleFiles(rolesDir),
    state = { store.state.value },
    run = { command -> storeThread.execute { store.run(command) } },
    probe = host::probe,
    shellOf = { host.probe(it)?.processId },
    parentOf = parents::get,
    clock = MonotonicClock::millis,
    secondMillis = SECOND_MILLIS,
    pollMillis = POLL_MILLIS,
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
    root.deleteRecursively()
  }

  private fun onStore(block: () -> Unit) {
    storeThread.submit(block).get(5, TimeUnit.SECONDS)
  }

  private fun call(line: String, pid: Int = CALLER_PID, peerGone: () -> Boolean = { false }): Response =
    Codec.decodeResponse(service.handle(pid, line, peerGone))

  private fun start(agent: String? = "codex", directory: Path = work, role: String? = null): Response =
    call(Codec.request(Methods.START, StartParams.serializer(), StartParams(agent, directory.toString(), "Implement it.", role)))

  private fun role(name: String, text: String) = rolesDir.resolve("$name.md").writeText(text)

  private fun started(): StartResult = Codec.result(start(), StartResult.serializer())

  private fun waitFor(run: Int, seconds: Int = 50, pid: Int = CALLER_PID): WaitResult = waitForAll(listOf(run), seconds, pid)

  private fun waitForAll(runs: List<Int>, seconds: Int = 50, pid: Int = CALLER_PID): WaitResult =
    Codec.result(call(Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(runs, seconds)), pid), WaitResult.serializer())

  private fun ask(pid: Int, text: String, seconds: Int = 50): Response = call(Codec.request(Methods.ASK, AskParams.serializer(), AskParams(text, seconds)), pid)

  private fun answer(run: Int, text: String): Response = call(Codec.request(Methods.ANSWER, AnswerParams.serializer(), AnswerParams(run, text)))

  private fun finished(run: Int, report: String) {
    val terminal = worker(run)
    agentInForeground(terminal)
    folder(run).resolve("result.md").writeText(report)
    report(terminal, State.DONE)
  }

  private fun awaitClosed(terminal: TerminalId) {
    while (true) if ((closing.poll(5, TimeUnit.SECONDS) ?: error("$terminal was never closed")) == terminal) return
  }

  private fun awaitState(done: (AppState) -> Boolean) {
    val _ = runBlocking { withTimeout(5_000) { store.state.first(done) } }
  }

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

  // The second wait is for the command the store posts back onto the same thread; without it a check could read the state before the event is applied.
  private fun event(terminal: TerminalId, event: TerminalEvent) {
    onStore { host.listeners.getValue(terminal)(event) }
    onStore {}
  }

  private fun report(terminal: TerminalId, state: State) =
    event(terminal, TerminalEvent.StatusReported(ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "codex", "", "")))

  private fun startScript(run: Int): Path = root.resolve("start/$run.sh")

  private fun prompt(run: Int): Path = root.resolve("start/$run.md")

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
    assertFalse(folder.resolve("prompt.md").exists())
    assertTrue(prompt(run.run).readText().startsWith("Implement it.\n\nWhen you have finished, write your final report to `$folder/result.md`."))
    assertTrue(startScript(run.run).readText().contains("exec 'codex' '--add-dir' '$folder'"))
    assertEquals(" sh '${startScript(run.run)}'\r", host.inputs[worker(run.run)])
    assertFalse(folder.resolve("start.sh").exists())
    assertEquals(store.state.value.workspaces.single().tabs[1].id.value, run.tab)
  }

  @Test
  fun aNewRunTakesAnIdAboveTheRestoredOnes() {
    onStore { store.run(Command.RestoreWorkspaces(SavedLayout(workspaces = listOf(SavedWorkspace(tabs = listOf(SavedTab()))), nextRun = 12), null)) }
    assertEquals(12, started().run)
    assertEquals(13, started().run)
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
    assertTrue(startScript(run.run).readText().contains("exec 'claude' '--permission-mode' 'auto'"))
    assertTrue(startScript(run.run).readText().contains(workerSettings("${folder(run.run)}/result.md")))
    assertFalse(folder(run.run).resolve("settings.json").exists())
  }

  @Test
  fun withoutANameAndNoAgentInTheCallersTabTheCallerIsAskedForOne() {
    val response = start(agent = null)
    assertEquals(ErrorCodes.NO_AGENT, response.error?.code)
    assertTrue(response.error!!.message.contains("--agent"), response.error!!.message)
  }

  @Test
  fun aRoleGivesTheAgentItsModelAndEffortAndPutsItsInstructionsFirst() {
    role("implement", "---\nagent: claude\nmodel: sonnet\neffort: high\n---\nKeep commits small.\n")
    val run = Codec.result(start(agent = null, role = "implement"), StartResult.serializer()).run
    assertEquals("claude", store.state.value.runs.getValue(RunId(run)).agent)
    assertTrue(startScript(run).readText().contains("'--model' 'sonnet' '--effort' 'high' '--'"))
    assertTrue(prompt(run).readText().startsWith("Keep commits small.\n\nImplement it.\n\n"))
  }

  @Test
  fun anAgentNamedWithTheRoleReplacesItsAgentModelAndEffort() {
    role("implement", "---\nagent: claude\nmodel: sonnet\n---\nKeep commits small.\n")
    val run = Codec.result(start(agent = "codex", role = "implement"), StartResult.serializer()).run
    val script = startScript(run).readText()
    assertTrue(script.contains("exec 'codex'"), script)
    assertFalse(script.contains("sonnet"), script)
  }

  @Test
  fun anUnknownRoleIsRefusedWithTheRolesNikolKnows() {
    role("review", "Review it.")
    val response = start(role = "design")
    assertEquals(ErrorCodes.UNKNOWN_ROLE, response.error?.code)
    assertTrue(response.error!!.message.contains("review"), response.error!!.message)
  }

  @Test
  fun aRoleNameThatLeavesTheRolesFolderIsRefused() {
    root.resolve("secret.md").writeText("---\nagent: claude\n---\nsecret")
    assertEquals(ErrorCodes.UNKNOWN_ROLE, start(role = "../secret").error?.code)
    assertTrue(store.state.value.runs.isEmpty())
  }

  @Test
  fun aRoleLongerThanTheLimitIsRefused() {
    role("huge", "x".repeat(300 * 1024))
    assertEquals(ErrorCodes.FAILED, start(role = "huge").error?.code)
  }

  @Test
  fun aRoleWhoseModelNikolWouldNotPassOnIsRefused() {
    role("odd", "---\nagent: codex\nmodel: x; rm -rf ~\n---\nDo it.")
    assertEquals(ErrorCodes.FAILED, start(role = "odd").error?.code)
    assertTrue(store.state.value.runs.isEmpty())
  }

  @Test
  fun theListingLeavesOutRolesItCannotReadAndStopsAtTwoHundred() {
    role("huge", "x".repeat(300 * 1024))
    rolesDir.resolve("gone.md").let { Files.createSymbolicLink(it, root.resolve("nowhere.md")) }
    (1..205).forEach { role("r%03d".format(it), "---\ndescription: d\u202E\u0007\n---\nx") }
    val roles = Codec.result(call(Codec.request(Methods.ROLES)), RolesResult.serializer()).roles
    assertEquals(200, roles.size)
    assertTrue(roles.none { it.name == "huge" || it.name == "gone" })
    assertEquals("d", roles.first().description)
  }

  @Test
  fun theListingKeepsEachDescriptionToOneShortLine() {
    role("review", "---\ndescription: ${"x".repeat(500)}\n---\nReview it.")
    val description = Codec.result(call(Codec.request(Methods.ROLES)), RolesResult.serializer()).roles.single().description!!
    assertTrue(description.length <= 200, "${description.length}")
  }

  @Test
  fun theOrchestratorsRoleIsNeitherListedNorStartedAsAWorker() {
    role("orchestrator", "---\nagent: claude\n---\nReview every change.")
    role("review", "Review it.")
    role("project", "Keep now.md short.")
    assertEquals(ErrorCodes.UNKNOWN_ROLE, start(role = "project").error?.code)
    assertEquals(listOf("review"), Codec.result(call(Codec.request(Methods.ROLES)), RolesResult.serializer()).roles.map { it.name })
    assertEquals(ErrorCodes.UNKNOWN_ROLE, start(role = "orchestrator").error?.code)
  }

  @Test
  fun theGuideCarriesTheOrchestratorsInstructions() {
    role("orchestrator", "---\nagent: claude\n---\nReview every change with codex.\n")
    assertEquals(GuideResult("Review every change with codex."), Codec.result(call(Codec.request(Methods.GUIDE)), GuideResult.serializer()))
  }

  @Test
  fun theGuideCarriesTheProjectsRoleOnlyInTheTabOfAProjectsOrchestrator() {
    role("orchestrator", "Review every change.")
    role("project", "Keep now.md short.")
    fun guide() = Codec.result(call(Codec.request(Methods.GUIDE)), GuideResult.serializer())
    assertEquals(GuideResult("Review every change."), guide())
    onStore { store.run(Command.OpenProject(project.id)) }
    host.probes[caller] = TerminalProbe(null, null, null)
    host.probes[store.state.value.active!!] = TerminalProbe(null, null, SHELL_PID)
    assertEquals(GuideResult("Keep now.md short.", "project"), guide())
  }

  @Test
  fun theGuideHasNoInstructionsWithoutAnOrchestratorRole() {
    assertEquals(GuideResult(), Codec.result(call(Codec.request(Methods.GUIDE)), GuideResult.serializer()))
  }

  @Test
  fun rolesListsEachRoleFileWithItsDescription() {
    role("review", "---\nagent: codex\ndescription: Reviews the changes\n---\nReview it.")
    role("design", "---\nmodel: fable\n---\nDesign it.")
    rolesDir.resolve("Not A Role.md").writeText("x")
    rolesDir.resolve("notes.txt").writeText("x")
    val roles = Codec.result(call(Codec.request(Methods.ROLES)), RolesResult.serializer()).roles
    assertEquals(listOf(RoleSummary("design", model = "fable"), RoleSummary("review", agent = "codex", description = "Reviews the changes")), roles)
  }

  @Test
  fun aRunRefusedForItsReportsPathLeavesNoFolder() {
    val odd = AgentRunService(
      root.resolve("ru[n]s"),
      RoleFiles(rolesDir),
      state = { store.state.value },
      run = { command -> storeThread.execute { store.run(command) } },
      probe = host::probe,
    shellOf = { host.probe(it)?.processId },
      parentOf = parents::get,
      clock = MonotonicClock::millis,
    )
    val response = Codec.decodeResponse(odd.handle(CALLER_PID, Codec.request(Methods.START, StartParams.serializer(), StartParams("claude", work.toString(), "x"))))
    assertEquals(ErrorCodes.FAILED, response.error?.code)
    assertFalse(root.resolve("ru[n]s").exists() && Files.list(root.resolve("ru[n]s")).use { it.count() } > 0)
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
    assertEquals(WaitResult(WaitOutcome.RESULT, "All done.", run), waitFor(run).copy(elapsed = emptyList()))
  }

  @Test
  fun waitTimesOutWhileTheWorkerWorks() {
    val run = started().run
    event(worker(run), TerminalEvent.ForegroundChanged("codex", isShell = false))
    report(worker(run), State.WORKING)
    assertEquals(WaitResult(WaitOutcome.TIMEOUT), waitFor(run, seconds = 1).copy(elapsed = emptyList()))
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
    assertEquals(WaitResult(WaitOutcome.ENDED, run = run), waitFor(run).copy(elapsed = emptyList()))
  }

  private fun close(vararg runs: Int, pid: Int = CALLER_PID): Response =
    call(Codec.request(Methods.CLOSE, CloseParams.serializer(), CloseParams(runs.toList())), pid)

  @Test
  fun closeTakesTheWorkersTabAwayAndClosesItsTerminalWithoutAsking() {
    val run = started().run
    val terminal = worker(run)
    agentInForeground(terminal)
    report(terminal, State.WORKING)
    assertTrue(close(run).ok)
    awaitClosed(terminal)
    val state = store.state.value
    assertTrue(state.workspaces.none { workspace -> workspace.tabs.any { it.terminal == terminal } })
    assertEquals(null, state.overlays.pendingClose)
    assertTrue(RunId(run) in state.runs)
  }

  @Test
  fun aClosedRunStillGivesItsReportToAWait() {
    val run = started().run
    finished(run, "Done.")
    assertTrue(close(run).ok)
    awaitClosed(worker(run))
    event(worker(run), TerminalEvent.Exited(0))
    assertEquals(WaitResult(WaitOutcome.ENDED, "Done.", run), waitFor(run).copy(elapsed = emptyList()))
  }

  @Test
  fun sendIsRefusedOnceTheRunIsClosedEvenBeforeItsAgentExits() {
    val run = started().run
    val terminal = worker(run)
    agentInForeground(terminal)
    report(terminal, State.DONE)
    assertTrue(close(run).ok)
    awaitClosed(terminal)
    val response = call(Codec.request(Methods.SEND, SendParams.serializer(), SendParams(run, "More.")))
    assertEquals(ErrorCodes.NOT_RUNNING, response.error?.code)
    onStore { store.run(Command.SendToRun(RunId(run), "More.", agentInFront = true)) }
    assertTrue(host.submitted.isEmpty())
  }

  @Test
  fun closingARunAgainSucceeds() {
    val run = started().run
    assertTrue(close(run).ok)
    awaitClosed(worker(run))
    event(worker(run), TerminalEvent.Exited(0))
    assertTrue(close(run).ok)
    assertEquals(1, host.closed.count { it == worker(run) })
  }

  @Test
  fun closeRefusesAnUnknownRunAndClosesNothing() {
    val run = started().run
    assertEquals(ErrorCodes.UNKNOWN_RUN, close(run, 99).error?.code)
    onStore {}
    assertTrue(host.closed.isEmpty())
  }

  @Test
  fun aWorkerCannotClose() {
    val run = started().run
    val pid = inWorkerTab(run)
    assertEquals(ErrorCodes.WORKER, close(run, pid = pid).error?.code)
    onStore {}
    assertTrue(host.closed.isEmpty())
  }

  @Test
  fun closeTakesAtMostTheWaitLimit() {
    assertEquals(ErrorCodes.BAD_REQUEST, close(*(1..17).toList().toIntArray()).error?.code)
    assertEquals(ErrorCodes.BAD_REQUEST, close().error?.code)
  }

  @Test
  fun anUnknownRunIsAnError() {
    val response = call(Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(listOf(99), 1)))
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
    assertEquals(ErrorCodes.WORKER, call(Codec.request(Methods.ROLES), pid).error?.code)
    assertEquals(ErrorCodes.WORKER, call(Codec.request(Methods.GUIDE), pid).error?.code)
    assertEquals(1, store.state.value.runs.size)
  }

  @Test
  fun aRunOfAnotherWorkspaceIsUnknownThere() {
    val run = started().run
    onStore { store.run(Command.CreateWorkspace()) }
    host.probes[store.state.value.active!!] = TerminalProbe(null, null, OTHER_SHELL_PID)
    parents[OTHER_PID] = OTHER_SHELL_PID
    parents[OTHER_SHELL_PID] = 1
    val response = call(Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(listOf(run), 1)), OTHER_PID)
    assertEquals(ErrorCodes.UNKNOWN_RUN, response.error?.code)
  }

  @Test
  fun aRunOfAnotherWorkspaceCannotBeClosedThere() {
    val run = started().run
    onStore { store.run(Command.CreateWorkspace()) }
    host.probes[store.state.value.active!!] = TerminalProbe(null, null, OTHER_SHELL_PID)
    parents[OTHER_PID] = OTHER_SHELL_PID
    parents[OTHER_SHELL_PID] = 1
    assertEquals(ErrorCodes.UNKNOWN_RUN, close(run, pid = OTHER_PID).error?.code)
    onStore {}
    assertTrue(host.closed.isEmpty())
  }

  @Test
  fun waitStopsWhenItsCallerHasGone() {
    val run = started().run
    agentInForeground(worker(run))
    report(worker(run), State.WORKING)
    val started = System.nanoTime()
    call(Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(listOf(run), 600)), peerGone = { true })
    assertTrue(System.nanoTime() - started < 1_000_000_000L)
  }

  @Test
  fun aResultThatIsALinkIsNeitherReadNorTakenForAReport() {
    val run = started().run
    val terminal = worker(run)
    agentInForeground(terminal)
    val secret = root.resolve("secret.txt").apply { writeText("secret") }
    Files.createSymbolicLink(folder(run).resolve("result.md"), secret)
    report(terminal, State.DONE)
    assertEquals(WaitResult(WaitOutcome.NO_RESULT, null, run), waitFor(run).copy(elapsed = emptyList()))
  }

  @Test
  fun waitTellsAWorkerThatStoppedWithAnErrorFromOneThatForgotItsReport() {
    val run = started().run
    agentInForeground(worker(run))
    event(worker(run), TerminalEvent.StatusReported(ProgramStatus(State.ERROR, ProgramStatus.Kind.NONE, null, "", "codex", "", "rate limit")))
    val result = waitFor(run)
    assertEquals(WaitOutcome.NO_RESULT, result.outcome)
    assertEquals(listOf(RunStop(run, StopReason.ERROR, "rate limit")), result.stops)
  }

  @Test
  fun waitTellsThatAWorkerWasInterruptedOnce() {
    val run = started().run
    agentInForeground(worker(run))
    report(worker(run), State.WORKING)
    report(worker(run), State.IDLE)
    val result = waitFor(run)
    assertEquals(WaitOutcome.ATTENTION, result.outcome)
    val stops = listOf(RunStop(run, StopReason.INTERRUPTED))
    assertEquals(stops, result.stops)
    assertEquals(WaitResult(WaitOutcome.TIMEOUT, stops = stops), waitForAll(listOf(run), seconds = 1))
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
  fun aReportThatIsAnotherFilesSecondNameIsNotPrinted() {
    val run = started().run
    agentInForeground(worker(run))
    Files.createLink(folder(run).resolve("result.md"), root.resolve("secret").also { it.writeText("key") })
    report(worker(run), State.DONE)
    assertEquals(null, waitFor(run).result)
  }

  @Test
  fun listShowsTheRunsOfTheCallersWorkspace() {
    val run = started().run
    event(worker(run), TerminalEvent.ForegroundChanged("codex", isShell = false))
    report(worker(run), State.WORKING)
    val listed = Codec.result(call(Codec.request(Methods.LIST)), ListResult.serializer())
    assertEquals(listOf(run), listed.runs.map { it.run })
    assertEquals("working", listed.runs.single().state)
    assertTrue(listed.runs.single().elapsedSeconds!! >= 0)
  }

  @Test
  fun waitTellsHowLongEachRunHasWorkedAlsoWhenItTimesOut() {
    val first = started().run
    val second = started().run
    listOf(first, second).forEach { run ->
      agentInForeground(worker(run))
      report(worker(run), State.WORKING)
    }
    val timedOut = waitForAll(listOf(second, first), seconds = 2)
    assertEquals(WaitOutcome.TIMEOUT, timedOut.outcome)
    assertEquals(listOf(second, first), timedOut.elapsed.map { it.run })
    assertTrue(timedOut.elapsed.all { it.seconds >= 2 }, "${timedOut.elapsed}")
    finished(first, "First.")
    assertEquals(listOf(second, first), waitForAll(listOf(second, first)).elapsed.map { it.run })
    assertEquals(listOf(second), waitForAll(listOf(second, first), seconds = 1).elapsed.map { it.run })
  }

  @Test
  fun aRunKeepsItsRoleAndTheFirstLineOfTheCallersPrompt() {
    role("implement", "---\nagent: claude\n---\nKeep commits small.\n")
    val run = Codec.result(start(agent = null, role = "implement"), StartResult.serializer()).run
    val kept = store.state.value.runs.getValue(RunId(run))
    assertEquals("implement", kept.role)
    assertEquals("Implement it.", kept.task)
    val plain = started().run
    assertEquals(null, store.state.value.runs.getValue(RunId(plain)).role)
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
  fun anOldFolderOfARunInTheStateIsKept() {
    val run = started().run
    Files.setLastModifiedTime(folder(run), java.nio.file.attribute.FileTime.fromMillis(0))
    service.removeOldRunFolders()
    assertTrue(folder(run).exists())
  }

  @Test
  fun aRunFolderThatCannotBeRemovedLeavesTheOthersToGo() {
    val stuck = Files.createDirectories(runsDir.resolve("1-1"))
    val locked = Files.createDirectories(stuck.resolve("locked")).also { it.resolve("file").writeText("x") }
    locked.toFile().setWritable(false)
    Files.setLastModifiedTime(stuck, java.nio.file.attribute.FileTime.fromMillis(0))
    val old = Files.createDirectories(runsDir.resolve("2-2"))
    Files.setLastModifiedTime(old, java.nio.file.attribute.FileTime.fromMillis(0))
    try {
      service.removeOldRunFolders()
      assertFalse(old.exists())
    } finally {
      locked.toFile().setWritable(true)
    }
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

  @Test
  fun waitForSeveralRunsReturnsTheOneThatFinished() {
    val first = started().run
    val second = started().run
    agentInForeground(worker(first))
    report(worker(first), State.WORKING)
    finished(second, "Second.")
    assertEquals(WaitResult(WaitOutcome.RESULT, "Second.", second), waitForAll(listOf(first, second)).copy(elapsed = emptyList()))
  }

  @Test
  fun waitForSeveralRunsSkipsAReturnedRunUntilItIsSentMore() {
    val first = started().run
    val second = started().run
    finished(first, "First.")
    finished(second, "Second.")
    assertEquals(first, waitForAll(listOf(first, second)).run)
    assertEquals(second, waitForAll(listOf(first, second)).run)
    assertEquals(first, waitForAll(listOf(first, second)).run)
    assertTrue(call(Codec.request(Methods.SEND, SendParams.serializer(), SendParams(second, "And the docs."))).ok)
    finished(second, "Docs.")
    assertEquals(WaitResult(WaitOutcome.RESULT, "Docs.", second), waitForAll(listOf(first, second)).copy(elapsed = emptyList()))
  }

  @Test
  fun waitForSeveralRunsKeepsWaitingForTheOnesNotReturned() {
    val first = started().run
    val second = started().run
    finished(first, "First.")
    agentInForeground(worker(second))
    report(worker(second), State.WORKING)
    assertEquals(first, waitForAll(listOf(first, second)).run)
    assertEquals(WaitResult(WaitOutcome.TIMEOUT), waitForAll(listOf(first, second), seconds = 1).copy(elapsed = emptyList()))
  }

  @Test
  fun aQuestionOfARunNotReturnedIsStillToldLater() {
    agentInForeground(caller)
    val first = started().run
    val second = started().run
    finished(first, "First.")
    val pid = inWorkerTab(second)
    agentInForeground(worker(second))
    report(worker(second), State.WORKING)
    ask(pid, "String or number?", seconds = 1)
    assertEquals(first, waitForAll(listOf(first, second)).run)
    assertEquals(WaitResult(WaitOutcome.QUESTION, "String or number?", second), waitForAll(listOf(first, second)).copy(elapsed = emptyList()))
  }

  @Test
  fun aBlockedRunNotReturnedIsStillToldLater() {
    val first = started().run
    val second = started().run
    finished(first, "First.")
    agentInForeground(worker(second))
    report(worker(second), State.BLOCKED)
    assertEquals(first, waitForAll(listOf(first, second)).run)
    assertEquals(WaitOutcome.ATTENTION, waitForAll(listOf(first, second)).outcome)
  }

  @Test
  fun waitsBeyondTheLimitAreRefusedSoThatShortRequestsStillGetThrough() {
    val limited = AgentRunService(
      runsDir, RoleFiles(rolesDir), { store.state.value }, { storeThread.execute { store.run(it) } }, host::probe, { host.probe(it)?.processId }, parents::get, MonotonicClock::millis,
      maxWaiting = 1, secondMillis = SECOND_MILLIS, pollMillis = POLL_MILLIS,
    )
    val run = started().run
    agentInForeground(worker(run))
    report(worker(run), State.WORKING)
    val heldLine = Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(listOf(run), 15))
    val waitLine = Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(listOf(run), 1))
    val holder = Executors.newSingleThreadExecutor()
    val held = CountDownLatch(1)
    limited.afterWaitHeld = { held.countDown() }
    try {
      val heldReply = holder.submit<String> { limited.handle(CALLER_PID, heldLine) }
      assertTrue(held.await(5, TimeUnit.SECONDS), "the wait never took its place")
      limited.afterWaitHeld = {}
      assertEquals(ErrorCodes.FAILED, Codec.decodeResponse(limited.handle(CALLER_PID, waitLine)).error?.code)
      assertTrue(Codec.decodeResponse(limited.handle(CALLER_PID, Codec.request(Methods.LIST))).ok)
      assertEquals(WaitOutcome.TIMEOUT, Codec.result(Codec.decodeResponse(heldReply.get(5, TimeUnit.SECONDS)), WaitResult.serializer()).outcome)
      assertEquals(WaitOutcome.TIMEOUT, Codec.result(Codec.decodeResponse(limited.handle(CALLER_PID, waitLine)), WaitResult.serializer()).outcome)
    } finally {
      holder.shutdownNow()
    }
  }

  @Test
  fun waitRefusesAllRunsWhenOneIsUnknown() {
    val run = started().run
    finished(run, "Done.")
    val response = call(Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(listOf(run, 99), 1)))
    assertEquals(ErrorCodes.UNKNOWN_RUN, response.error?.code)
  }

  @Test
  fun waitRefusesMoreRunsThanItTakes() {
    val response = call(Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams((1..17).toList(), 1)))
    assertEquals(ErrorCodes.BAD_REQUEST, response.error?.code)
  }

  @Test
  fun aWorkersQuestionReachesItsCallerAndTheAnswerComesBack() {
    agentInForeground(caller)
    val run = started().run
    val pid = inWorkerTab(run)
    agentInForeground(worker(run))
    report(worker(run), State.WORKING)
    val asking = Executors.newSingleThreadExecutor()
    try {
      val asked = asking.submit<Response> { ask(pid, "String or number?") }
      assertEquals(WaitResult(WaitOutcome.QUESTION, "String or number?", run), waitFor(run).copy(elapsed = emptyList()))
      assertTrue(answer(run, "A string.").ok)
      assertEquals(AskResult(AskOutcome.ANSWER, "A string."), Codec.result(asked.get(5, TimeUnit.SECONDS), AskResult.serializer()))
      awaitState { it.runs.getValue(RunId(run)).question == null }
    } finally {
      asking.shutdownNow()
    }
  }

  @Test
  fun theSameQuestionAskedAgainReachesTheCallerOnce() {
    agentInForeground(caller)
    val run = started().run
    val pid = inWorkerTab(run)
    agentInForeground(worker(run))
    report(worker(run), State.WORKING)
    assertEquals(AskOutcome.TIMEOUT, Codec.result(ask(pid, "String or number?", seconds = 1), AskResult.serializer()).outcome)
    assertEquals(WaitOutcome.QUESTION, waitFor(run).outcome)
    assertEquals(AskOutcome.TIMEOUT, Codec.result(ask(pid, "String or number?", seconds = 1), AskResult.serializer()).outcome)
    assertEquals(WaitOutcome.TIMEOUT, waitFor(run, seconds = 1).outcome)
  }

  @Test
  fun anAnswerThatArrivedWhileTheWorkerWasAwayIsTakenWhenItAsksAgain() {
    agentInForeground(caller)
    val run = started().run
    val pid = inWorkerTab(run)
    ask(pid, "String or number?", seconds = 1)
    assertTrue(answer(run, "A string.").ok)
    assertEquals(AskResult(AskOutcome.ANSWER, "A string."), Codec.result(ask(pid, "String or number?"), AskResult.serializer()))
  }

  @Test
  fun aWorkerWaitsForOneAnswerAtATime() {
    agentInForeground(caller)
    val run = started().run
    val pid = inWorkerTab(run)
    val asking = Executors.newSingleThreadExecutor()
    try {
      val held = asking.submit<Response> { ask(pid, "String or number?", seconds = 15) }
      awaitState { it.runs.getValue(RunId(run)).question != null }
      assertEquals(ErrorCodes.FAILED, ask(pid, "String or number?").error?.code)
      assertEquals(AskOutcome.TIMEOUT, Codec.result(held.get(5, TimeUnit.SECONDS), AskResult.serializer()).outcome)
    } finally {
      asking.shutdownNow()
    }
  }

  @Test
  fun askTellsTheWorkerWhenItsCallerIsGone() {
    val run = started().run
    val pid = inWorkerTab(run)
    assertEquals(AskOutcome.GONE, Codec.result(ask(pid, "String or number?"), AskResult.serializer()).outcome)
  }

  @Test
  fun onlyAWorkerCanAsk() {
    assertEquals(ErrorCodes.NOT_A_WORKER, ask(CALLER_PID, "String or number?").error?.code)
  }

  @Test
  fun answerWithoutAQuestionIsRefused() {
    val run = started().run
    assertEquals(ErrorCodes.NO_QUESTION, answer(run, "A string.").error?.code)
  }

  @Test
  fun aWorkerCannotAnswer() {
    agentInForeground(caller)
    val run = started().run
    val pid = inWorkerTab(run)
    ask(pid, "String or number?", seconds = 1)
    val response = call(Codec.request(Methods.ANSWER, AnswerParams.serializer(), AnswerParams(run, "Myself.")), pid)
    assertEquals(ErrorCodes.WORKER, response.error?.code)
  }

  private companion object {
    const val CALLER_PID = 30
    const val SECOND_MILLIS = 100L
    const val POLL_MILLIS = 10L
    const val SHELL_PID = 20
    const val WORKER_PID = 60
    const val WORKER_SHELL_PID = 50
    const val OTHER_PID = 80
    const val OTHER_SHELL_PID = 70
  }

  @Test
  fun sendRefusesAnEmptyTextAndOneTooLongWithoutTouchingTheRun() {
    val run = started().run
    val terminal = worker(run)
    agentInForeground(terminal)
    report(terminal, State.DONE)
    val result = folder(run).resolve("result.md").apply { writeText("First.") }
    assertFalse(call(Codec.request(Methods.SEND, SendParams.serializer(), SendParams(run, "  \n"))).ok)
    assertFalse(call(Codec.request(Methods.SEND, SendParams.serializer(), SendParams(run, "x".repeat(1024 * 1024)))).ok)
    assertEquals(1, store.state.value.runs.getValue(RunId(run)).instructions)
    assertTrue(result.exists())
    assertEquals(emptyList(), host.submitted)
  }
}
