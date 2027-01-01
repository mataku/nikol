package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.agent.protocol.AnswerParams
import io.github.mataku.nikol.agent.protocol.AskOutcome
import io.github.mataku.nikol.agent.protocol.AskParams
import io.github.mataku.nikol.agent.protocol.AskResult
import io.github.mataku.nikol.agent.protocol.CloseParams
import io.github.mataku.nikol.agent.protocol.Codec
import io.github.mataku.nikol.agent.protocol.ErrorCodes
import io.github.mataku.nikol.agent.protocol.GuideResult
import io.github.mataku.nikol.agent.protocol.ListResult
import io.github.mataku.nikol.agent.protocol.MAX_PROMPT_KIB
import io.github.mataku.nikol.agent.protocol.MAX_QUESTION_KIB
import io.github.mataku.nikol.agent.protocol.MAX_WAIT_RUNS
import io.github.mataku.nikol.agent.protocol.Methods
import io.github.mataku.nikol.agent.protocol.PROTOCOL_VERSION
import io.github.mataku.nikol.agent.protocol.Request
import io.github.mataku.nikol.agent.protocol.RoleSummary
import io.github.mataku.nikol.agent.protocol.RolesResult
import io.github.mataku.nikol.agent.protocol.RunElapsed
import io.github.mataku.nikol.agent.protocol.RunStop
import io.github.mataku.nikol.agent.protocol.RunSummary
import io.github.mataku.nikol.agent.protocol.SendParams
import io.github.mataku.nikol.agent.protocol.StartParams
import io.github.mataku.nikol.agent.protocol.StartResult
import io.github.mataku.nikol.agent.protocol.StopReason
import io.github.mataku.nikol.agent.protocol.WaitOutcome
import io.github.mataku.nikol.agent.protocol.WaitParams
import io.github.mataku.nikol.agent.protocol.WaitResult
import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.Attentions
import io.github.mataku.nikol.app.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.app.delegation.RESULT_FILE
import io.github.mataku.nikol.app.delegation.ReturnedOutcomes
import io.github.mataku.nikol.app.delegation.WaitEntry
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.delegation.RunOutcome
import io.github.mataku.nikol.app.delegation.RunPhase
import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.app.delegation.isChoiceValue
import io.github.mataku.nikol.app.delegation.isWorkerRoleName
import io.github.mataku.nikol.app.delegation.launchFor
import io.github.mataku.nikol.app.delegation.withRole
import io.github.mataku.nikol.app.delegation.workerAgents
import io.github.mataku.nikol.app.delegation.CallCheck
import io.github.mataku.nikol.app.delegation.callCheck
import io.github.mataku.nikol.app.delegation.callerPresent
import io.github.mataku.nikol.app.delegation.isWorker
import io.github.mataku.nikol.app.delegation.listedRuns
import io.github.mataku.nikol.app.delegation.ownRun
import io.github.mataku.nikol.app.delegation.runAgentInFront
import io.github.mataku.nikol.app.delegation.runIn
import io.github.mataku.nikol.app.delegation.stateName
import io.github.mataku.nikol.app.delegation.callerAgent
import io.github.mataku.nikol.app.delegation.callerTerminal
import io.github.mataku.nikol.app.delegation.chooseOutcome
import io.github.mataku.nikol.app.delegation.elapsedMillis
import io.github.mataku.nikol.app.delegation.reportedEnd
import io.github.mataku.nikol.app.delegation.taskSummary
import io.github.mataku.nikol.app.delegation.final
import io.github.mataku.nikol.app.delegation.promptWithResult
import io.github.mataku.nikol.app.delegation.runOutcome
import io.github.mataku.nikol.app.delegation.savesSession
import io.github.mataku.nikol.app.delegation.startScript
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.ProjectRole
import io.github.mataku.nikol.app.state.isProjectOrchestrator
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.hasTab
import io.github.mataku.nikol.app.state.TerminalProbe
import io.github.mataku.nikol.lens.core.visibleText
import io.github.mataku.nikol.platform.file.readUntrusted
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteIfExists
import kotlin.io.path.deleteRecursively
import kotlin.io.path.isDirectory

private const val POLL_MILLIS = 200L
private const val APPLY_MILLIS = 5_000L
private const val MAX_WAIT_SECONDS = 3_600

// Shorter than a wait: a worker holds a connection while it asks, and its harness stops a command well before an hour.
private const val MAX_ASK_SECONDS = 600
private const val MAX_RESULT_BYTES = 4 * 1024 * 1024

private const val MAX_LISTED_ROLES = 200
private const val MAX_DESCRIPTION_CHARS = 200

private const val MAX_PROMPT_BYTES = MAX_PROMPT_KIB * 1024
private const val MAX_QUESTION_BYTES = MAX_QUESTION_KIB * 1024

// Below the socket's connection limit, so that answer, send and start still get through while waits and questions hold their connections.
private const val MAX_WAITING = MAX_CONTROL_CONNECTIONS - 8

/** [run] must hand the command to the store's thread; everything else may be called from any thread. */
class AgentRunService(
  private val runsDir: Path,
  private val roleFiles: RoleFiles,
  private val state: () -> AppState,
  private val run: (Command) -> Unit,
  private val probe: (TerminalId) -> TerminalProbe?,
  private val shellOf: (TerminalId) -> Int?,
  private val parentOf: (Int) -> Int?,
  private val clock: () -> Long,
  private val wallClock: () -> Long = System::currentTimeMillis,
  maxWaiting: Int = MAX_WAITING,
  private val startScripts: ResumeScriptFolder = startScriptFolder(runsDir),
  private val secondMillis: Long = 1000L,
  private val pollMillis: Long = POLL_MILLIS,
) {
  private val waiting = Semaphore(maxWaiting)

  @Volatile internal var afterWaitHeld: () -> Unit = {}

  private val nextRun = AtomicInteger(1)
  private val attentions = Attentions()
  private val resultsSeen = HashMap<RunId, Long>()
  private val returned = ReturnedOutcomes()
  private val asking = HashSet<RunId>()

  /** The tab the peer runs in, or null when it runs in none. */
  fun admits(peerPid: Int): TerminalId? = caller(peerPid)

  fun handle(peerPid: Int, line: String, peerGone: () -> Boolean = { false }): String = handleFrom(caller(peerPid), line, peerGone)

  /** Answers [line] from [caller], the tab the socket server found for the peer when it connected. */
  fun handleFrom(caller: TerminalId?, line: String, peerGone: () -> Boolean = { false }): String {
    val request = try {
      Codec.decodeRequest(line)
    } catch (e: IllegalArgumentException) {
      return Codec.failure(ErrorCodes.BAD_REQUEST, "Nikol could not read the request")
    }
    if (request.version != PROTOCOL_VERSION) {
      return Codec.failure(ErrorCodes.VERSION, "this nikol command speaks version ${request.version}, Nikol speaks $PROTOCOL_VERSION; use the command inside the app")
    }
    caller ?: return Codec.failure(ErrorCodes.NOT_IN_NIKOL, "run nikol agent from a tab in Nikol")
    val state = state()
    val ownRun = state.runIn(caller)
    when (callCheck(state.isWorker(caller), asks = request.method == Methods.ASK)) {
      CallCheck.NOT_A_WORKER -> return Codec.failure(ErrorCodes.NOT_A_WORKER, "only a worker started by nikol agent can ask; it asks the agent that started it")
      CallCheck.WORKER_STEERS -> return Codec.failure(ErrorCodes.WORKER, "a worker started by nikol agent cannot start or steer runs; it can only ask the agent that started it")
      CallCheck.ALLOWED -> Unit
    }
    return try {
      when (request.method) {
        Methods.ASK -> holdingWait { ask(ownRun?.id, Codec.params(request, AskParams.serializer()), peerGone) }
        Methods.ANSWER -> answer(caller, Codec.params(request, AnswerParams.serializer()))
        Methods.START -> start(caller, Codec.params(request, StartParams.serializer()))
        Methods.WAIT -> holdingWait { wait(caller, Codec.params(request, WaitParams.serializer()), peerGone) }
        Methods.SEND -> send(caller, Codec.params(request, SendParams.serializer()))
        Methods.CLOSE -> close(caller, Codec.params(request, CloseParams.serializer()))
        Methods.LIST -> list(caller)
        Methods.ROLES -> roles()
        Methods.GUIDE -> guide(state.isProjectOrchestrator(caller))
        else -> Codec.failure(ErrorCodes.BAD_REQUEST, "Nikol does not know ${request.method}")
      }
    } catch (e: IllegalArgumentException) {
      Codec.failure(ErrorCodes.BAD_REQUEST, "Nikol could not read the request: ${e.message}")
    } catch (e: IOException) {
      Codec.failure(ErrorCodes.FAILED, "Nikol could not write the run's files: ${e.message}")
    }
  }

  // Refused rather than timed out: an agent runs a timed-out wait again at once, and would keep the connection busy in a loop.
  private fun holdingWait(block: () -> String): String {
    if (!waiting.tryAcquire()) return Codec.failure(ErrorCodes.FAILED, "Nikol is holding as many waits and questions as it can; let some finish, then try again")
    return try {
      afterWaitHeld()
      block()
    } finally {
      waiting.release()
    }
  }

  @OptIn(ExperimentalPathApi::class)
  fun removeOldRunFolders() {
    if (!runsDir.isDirectory()) return
    val oldest = wallClock() - RunFolders.KEEP_MILLIS
    // A run restored after a restart keeps its folder however old it is: its worker may still write its report there.
    val kept = state().runs.values.mapTo(HashSet()) { Path.of(it.folder).toAbsolutePath().normalize() }
    // Path.deleteRecursively and NOFOLLOW_LINKS rather than File.deleteRecursively, which goes through a link that a worker left in its folder and deletes what it points at.
    val folders = try {
      Files.list(runsDir).use { list -> list.filter { Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) }.toList() }
    } catch (e: IOException) {
      System.err.println("nikol: could not list the run folders in $runsDir: ${e.message}")
      return
    } catch (e: UncheckedIOException) {
      System.err.println("nikol: could not list the run folders in $runsDir: ${e.message}")
      return
    }
    // One folder at a time, so that a folder a worker made undeletable, or one that vanished meanwhile, leaves the others to go.
    folders.filter { it.toAbsolutePath().normalize() !in kept }.forEach { folder ->
      try {
        if (Files.getLastModifiedTime(folder, LinkOption.NOFOLLOW_LINKS).toMillis() < oldest) folder.deleteRecursively()
      } catch (e: IOException) {
        System.err.println("nikol: could not remove the run folder $folder: ${e.message}")
      }
    }
  }

  private fun caller(peerPid: Int): TerminalId? {
    val shells = state().terminals.keys.mapNotNull { id -> shellOf(id)?.let { it to id } }.toMap()
    return callerTerminal(peerPid, parentOf, shells)
  }

  private fun start(caller: TerminalId, params: StartParams): String {
    val agents = state().settings.workerAgents()
    val known = agents.keys.sorted().joinToString()
    val role = params.role?.let { name ->
      when (val read = readWorkerRole(name)) {
        is RoleFiles.Read.Found -> read.role
        else -> return refusal(name, read)
      }
    }
    val launch = launchFor(params.agent, role, callerAgent(state().terminals[caller]))
      ?: return Codec.failure(ErrorCodes.NO_AGENT, "no agent runs in this tab, so Nikol cannot tell which agent to start; name one with --agent ($known)")
    if (listOfNotNull(launch.choice.model, launch.choice.effort).any { !isChoiceValue(it) }) {
      return Codec.failure(ErrorCodes.FAILED, "role ${role?.name}'s model or effort has characters Nikol does not pass on; use letters, digits and . _ : / [ ] -")
    }
    val name = launch.agent
    val agent = agents[name] ?: return Codec.failure(ErrorCodes.UNKNOWN_AGENT, "no agent named $name; Nikol knows $known")
    val prompt = withRole(role, params.prompt)
    if (prompt.encodeToByteArray().size > MAX_PROMPT_BYTES) return Codec.failure(ErrorCodes.FAILED, "the prompt, with the role's instructions if it has a role, is longer than $MAX_PROMPT_KIB KiB")
    val directory = Path.of(params.directory)
    if (!directory.isAbsolute || !directory.isDirectory()) return Codec.failure(ErrorCodes.NO_DIRECTORY, "no folder at ${params.directory}")
    val floor = state().nextRun
    val id = RunId(nextRun.getAndUpdate { maxOf(it, floor) + 1 }.coerceAtLeast(floor))
    // The start time keeps a new run off a folder of the same id from an earlier launch of nikol, whose result.md would end the wait at once.
    val folder = runsDir.resolve("${id.value}-${wallClock()}")
    val folderPath = folder.toString()
    // Built before the folder is made, so that a refusal leaves no empty run folder behind.
    val script = try {
      startScript(agent, folderPath, directory.toString(), launch.choice, startScripts.promptPath(id.value))
    } catch (e: IllegalArgumentException) {
      return Codec.failure(ErrorCodes.FAILED, "Nikol cannot start the run: ${e.message}")
    }
    Files.createDirectories(runsDir)
    Files.createDirectory(folder)
    val scriptPath = startScripts.write(id.value, script, promptWithResult(prompt, "$folderPath/$RESULT_FILE")) ?: return Codec.failure(ErrorCodes.FAILED, "Nikol could not write the run's start script")
    run(Command.StartRun(id, caller, name, agent.reportsStatus, folderPath, directory.toString(), scriptPath, launch.choice.model, launch.choice.effort, agent.savesSession, role?.name, taskSummary(params.prompt)))
    if (!awaitState { id in it.runs }) return Codec.failure(ErrorCodes.FAILED, "Nikol could not open a tab for the run")
    return Codec.success(StartResult.serializer(), StartResult(id.value, state().runs.getValue(id).tab.value))
  }

  private fun awaitState(done: (AppState) -> Boolean): Boolean {
    val until = clock() + APPLY_MILLIS
    while (clock() < until) {
      if (done(state())) return true
      // Polls AppState, which reports its changes through a StateFlow: existing work to replace with a wait on that flow.
      @Suppress("SleepCall") Thread.sleep(pollMillis / 4)
    }
    return false
  }

  private fun wait(caller: TerminalId, params: WaitParams, peerGone: () -> Boolean): String {
    val ids = params.runs.distinct().map(::RunId)
    if (ids.isEmpty() || ids.size > MAX_WAIT_RUNS) return Codec.failure(ErrorCodes.BAD_REQUEST, "wait takes from 1 to $MAX_WAIT_RUNS runs")
    ids.firstOrNull { state().ownRun(caller, it) == null }?.let { return unknownRun(it) }
    val until = clock() + params.timeoutSeconds.coerceIn(1, MAX_WAIT_SECONDS) * secondMillis
    while (true) {
      val state = state()
      ids.firstOrNull { it !in state.runs }?.let { return unknownRun(it) }
      val now = clock()
      if (peerGone()) return Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.TIMEOUT))
      val chosen = chooseOutcome(ids.map { id -> entry(state.runs.getValue(id), state, now) })
      if (chosen?.outcome != null) {
        val run = state.runs.getValue(chosen.run)
        synchronized(attentions) { attentions.tell(run.id, chosen.outcome) }
        if (chosen.outcome.final) synchronized(returned) { returned.mark(run.id, run.instructions) }
        val text = when (chosen.outcome) {
          RunOutcome.Result, RunOutcome.Ended -> readResult(Path.of(run.resultPath))
          is RunOutcome.Question -> run.question?.text
          else -> null
        }
        return Codec.success(WaitResult.serializer(), WaitResult(chosen.outcome.wire, text, run.id.value, elapsedOf(ids.map(state.runs::getValue), now), listOfNotNull(run.stop(chosen.outcome))))
      }
      if (now >= until) return Codec.success(WaitResult.serializer(), timedOut(ids.map(state.runs::getValue), now))
      // Polls AppState, which reports its changes through a StateFlow: existing work to replace with a wait on that flow.
      @Suppress("SleepCall") Thread.sleep(pollMillis)
    }
  }

  private fun elapsedOf(runs: List<AgentRun>, now: Long): List<RunElapsed> = runs.mapNotNull { run -> run.elapsedSeconds(now)?.let { RunElapsed(run.id.value, it) } }

  // The times of a timed-out wait are of runs still working, so a run that reported its end or was interrupted is left out of them.
  private fun timedOut(runs: List<AgentRun>, now: Long): WaitResult = WaitResult(
    WaitOutcome.TIMEOUT,
    elapsed = elapsedOf(runs.filterNot { it.reportedEnd || it.interrupted }, now),
    stops = runs.filter { it.interrupted }.map { RunStop(it.id.value, StopReason.INTERRUPTED) },
  )

  private fun AgentRun.stop(outcome: RunOutcome): RunStop? = when {
    outcome is RunOutcome.Attention && interrupted -> RunStop(id.value, StopReason.INTERRUPTED)
    outcome == RunOutcome.NoResult && lastState == ProgramStatus.State.ERROR -> RunStop(id.value, StopReason.ERROR, error)
    else -> null
  }

  private fun entry(run: AgentRun, state: AppState, now: Long): WaitEntry {
    val id = run.id
    val resultSince = synchronized(resultsSeen) {
      if (isReport(Path.of(run.resultPath))) resultsSeen.getOrPut(id) { now } else null.also { resultsSeen.remove(id) }
    }
    val outcome = runOutcome(run, run.terminal in state.terminals, resultSince, now)?.takeUnless { synchronized(attentions) { attentions.told(id, it) } }
    return WaitEntry(id, outcome, synchronized(returned) { returned.has(id, run.instructions) })
  }

  private fun ask(id: RunId?, params: AskParams, peerGone: () -> Boolean): String {
    if (params.text.isBlank()) return Codec.failure(ErrorCodes.BAD_REQUEST, "the question is empty")
    if (params.text.encodeToByteArray().size > MAX_QUESTION_BYTES) return Codec.failure(ErrorCodes.FAILED, "a question is at most $MAX_QUESTION_KIB KiB")
    if (id == null || !state().callerPresent(id)) return Codec.success(AskResult.serializer(), AskResult(AskOutcome.GONE))
    // One wait per worker: the same question asked many times at once would otherwise hold every connection the socket has.
    if (!synchronized(asking) { asking.add(id) }) return Codec.failure(ErrorCodes.FAILED, "this worker is already waiting for an answer")
    return try {
      awaitAnswer(id, params, peerGone)
    } finally {
      synchronized(asking) { asking.remove(id) }
    }
  }

  private fun awaitAnswer(id: RunId, params: AskParams, peerGone: () -> Boolean): String {
    run(Command.AskRun(id, params.text))
    if (!awaitState { it.runs[id]?.question?.text == params.text }) return Codec.failure(ErrorCodes.FAILED, "Nikol could not pass the question on")
    val until = clock() + params.timeoutSeconds.coerceIn(1, MAX_ASK_SECONDS) * secondMillis
    while (true) {
      val state = state()
      val question = state.runs[id]?.question?.takeIf { it.text == params.text }
      if (question == null || !state.callerPresent(id)) return Codec.success(AskResult.serializer(), AskResult(AskOutcome.GONE))
      question.answer?.let { answer ->
        run(Command.TakeAnswer(id, question.number))
        return Codec.success(AskResult.serializer(), AskResult(AskOutcome.ANSWER, answer))
      }
      if (peerGone() || clock() >= until) return Codec.success(AskResult.serializer(), AskResult(AskOutcome.TIMEOUT))
      // Polls AppState, which reports its changes through a StateFlow: existing work to replace with a wait on that flow.
      @Suppress("SleepCall") Thread.sleep(pollMillis)
    }
  }

  private fun answer(caller: TerminalId, params: AnswerParams): String {
    val id = RunId(params.run)
    val run = state().ownRun(caller, id) ?: return unknownRun(id)
    val question = run.question?.takeIf { it.answer == null } ?: return Codec.failure(ErrorCodes.NO_QUESTION, "run ${params.run} has no question waiting for an answer")
    if (params.text.isBlank()) return Codec.failure(ErrorCodes.BAD_REQUEST, "the answer is empty")
    if (params.text.encodeToByteArray().size > MAX_PROMPT_BYTES) return Codec.failure(ErrorCodes.FAILED, "an answer is at most $MAX_PROMPT_KIB KiB")
    run(Command.AnswerRun(id, question.number, params.text))
    if (!awaitState { it.runs[id]?.question.let { asked -> asked == null || asked.number != question.number || asked.answer != null } }) {
      return Codec.failure(ErrorCodes.FAILED, "Nikol could not pass the answer on")
    }
    return Codec.success()
  }

  private fun send(caller: TerminalId, params: SendParams): String {
    val id = RunId(params.run)
    val state = state()
    val run = state.ownRun(caller, id) ?: return unknownRun(id)
    if (params.text.isBlank()) return Codec.failure(ErrorCodes.BAD_REQUEST, "the text is empty")
    if (params.text.encodeToByteArray().size > MAX_PROMPT_BYTES) return Codec.failure(ErrorCodes.FAILED, "a text is at most $MAX_PROMPT_KIB KiB")
    // The system is asked here, on the connection's thread, and the store is told the answer rather than asking on the UI thread: for a kept tab it is a round trip to the terminal server.
    if (!state.runAgentInFront(run) || probe(run.terminal)?.foreground?.isShell != false) {
      return Codec.failure(ErrorCodes.NOT_RUNNING, "the agent of run ${params.run} is not running in its tab")
    }
    Path.of(run.resultPath).deleteIfExists()
    synchronized(resultsSeen) { resultsSeen.remove(id) }
    run(Command.SendToRun(id, params.text, agentInFront = true))
    // Answered once the store has the new instruction: a wait arriving before it would still see the done of the previous one.
    if (!awaitState { it.runs[id]?.let { sent -> sent.instructions > run.instructions } != false }) {
      return Codec.failure(ErrorCodes.FAILED, "Nikol could not send the text to run ${params.run}")
    }
    return Codec.success()
  }

  // A run already closed is closed again without an error: an agent that is told otherwise tries again.
  private fun close(caller: TerminalId, params: CloseParams): String {
    val ids = params.runs.distinct().map(::RunId)
    if (ids.isEmpty() || ids.size > MAX_WAIT_RUNS) return Codec.failure(ErrorCodes.BAD_REQUEST, "close takes from 1 to $MAX_WAIT_RUNS runs")
    val state = state()
    ids.firstOrNull { state.ownRun(caller, it) == null }?.let { return unknownRun(it) }
    run(Command.CloseRuns(ids))
    if (!awaitState { now -> ids.none { now.hasTab(now.runs.getValue(it).tab) } }) {
      return Codec.failure(ErrorCodes.FAILED, "Nikol could not close the runs")
    }
    return Codec.success()
  }

  private fun list(caller: TerminalId): String {
    val now = clock()
    val runs = state().listedRuns(caller)
      .map { RunSummary(it.id.value, it.agent, it.tab.value, it.stateName(), it.elapsedSeconds(now)) }
    return Codec.success(ListResult.serializer(), ListResult(runs))
  }

  private fun AgentRun.elapsedSeconds(now: Long): Int? = elapsedMillis(now)?.let { (it / secondMillis).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() }

  private fun roles(): String {
    val roles = roleFiles.workerNames().asSequence().mapNotNull { (readWorkerRole(it) as? RoleFiles.Read.Found)?.role }.take(MAX_LISTED_ROLES)
      .map { RoleSummary(it.name, it.agent, it.model, it.effort, it.description?.let(::shownLine)) }.toList()
    return Codec.success(RolesResult.serializer(), RolesResult(roles))
  }

  private fun guide(inProject: Boolean): String {
    val role = if (inProject) (projectRole(roleFiles) as? ProjectRole.Found)?.role else (roleFiles.read(ORCHESTRATOR_ROLE) as? RoleFiles.Read.Found)?.role
    return Codec.success(GuideResult.serializer(), GuideResult(role?.instructions?.takeIf { it.isNotBlank() }, role?.name ?: ORCHESTRATOR_ROLE))
  }

  private fun shownLine(text: String): String = visibleText(text.lineSequence().first().filterNot { it < ' ' }).take(MAX_DESCRIPTION_CHARS)

  private fun readWorkerRole(name: String): RoleFiles.Read = if (isWorkerRoleName(name)) roleFiles.read(name) else RoleFiles.Read.Missing

  private fun refusal(name: String, read: RoleFiles.Read): String = when (read) {
    is RoleFiles.Read.Unreadable -> Codec.failure(ErrorCodes.FAILED, "Nikol could not read role $name: ${read.reason}")
    RoleFiles.Read.TooLong -> Codec.failure(ErrorCodes.FAILED, "role $name is longer than 256 KiB")
    else -> {
      val known = roleFiles.workerNames().joinToString().ifEmpty { "none, in ${roleFiles.folder}" }
      Codec.failure(ErrorCodes.UNKNOWN_ROLE, "no role named $name; Nikol knows $known")
    }
  }

  private fun unknownRun(id: RunId) = Codec.failure(ErrorCodes.UNKNOWN_RUN, "Nikol has no run ${id.value}; runs are forgotten when Nikol quits")

  // Only a regular file, not a link: a link to a file elsewhere would end the wait with a report that was never written.
  private fun isReport(path: Path): Boolean = Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)

  private fun readResult(path: Path): String? {
    val read = readUntrusted(path, MAX_RESULT_BYTES, singleLink = true) ?: return null
    return (if (read.cut) "${read.text}\n[nikol: the report was cut at 4 MiB]" else read.text).takeIf { it.isNotBlank() }
  }

  private val RunOutcome.wire: WaitOutcome
    get() = when (this) {
      RunOutcome.Result -> WaitOutcome.RESULT
      is RunOutcome.Attention -> WaitOutcome.ATTENTION
      RunOutcome.NoResult -> WaitOutcome.NO_RESULT
      RunOutcome.Ended -> WaitOutcome.ENDED
      is RunOutcome.Question -> WaitOutcome.QUESTION
    }
}
