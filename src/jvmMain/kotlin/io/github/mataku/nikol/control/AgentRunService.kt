package io.github.mataku.nikol.control

import io.github.mataku.nikol.protocol.AnswerParams
import io.github.mataku.nikol.protocol.AskOutcome
import io.github.mataku.nikol.protocol.AskParams
import io.github.mataku.nikol.protocol.AskResult
import io.github.mataku.nikol.protocol.CloseParams
import io.github.mataku.nikol.protocol.Codec
import io.github.mataku.nikol.protocol.ErrorCodes
import io.github.mataku.nikol.protocol.GuideResult
import io.github.mataku.nikol.protocol.ListResult
import io.github.mataku.nikol.protocol.MAX_PROMPT_KIB
import io.github.mataku.nikol.protocol.MAX_QUESTION_KIB
import io.github.mataku.nikol.protocol.MAX_WAIT_RUNS
import io.github.mataku.nikol.protocol.Methods
import io.github.mataku.nikol.protocol.PROTOCOL_VERSION
import io.github.mataku.nikol.protocol.Request
import io.github.mataku.nikol.protocol.RoleSummary
import io.github.mataku.nikol.protocol.RolesResult
import io.github.mataku.nikol.protocol.RunSummary
import io.github.mataku.nikol.protocol.SendParams
import io.github.mataku.nikol.protocol.StartParams
import io.github.mataku.nikol.protocol.StartResult
import io.github.mataku.nikol.protocol.WaitOutcome
import io.github.mataku.nikol.protocol.WaitParams
import io.github.mataku.nikol.protocol.WaitResult
import io.github.mataku.nikol.run.AgentRun
import io.github.mataku.nikol.run.Attentions
import io.github.mataku.nikol.run.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.run.PROMPT_FILE
import io.github.mataku.nikol.run.RESULT_FILE
import io.github.mataku.nikol.run.ReturnedOutcomes
import io.github.mataku.nikol.run.WaitEntry
import io.github.mataku.nikol.run.RunId
import io.github.mataku.nikol.run.RunOutcome
import io.github.mataku.nikol.run.RunPhase
import io.github.mataku.nikol.run.Role
import io.github.mataku.nikol.run.ResumeScripts
import io.github.mataku.nikol.run.isChoiceValue
import io.github.mataku.nikol.run.isWorkerRoleName
import io.github.mataku.nikol.run.launchFor
import io.github.mataku.nikol.run.withRole
import io.github.mataku.nikol.run.workerAgents
import io.github.mataku.nikol.run.callerAgent
import io.github.mataku.nikol.run.callerTerminal
import io.github.mataku.nikol.run.chooseOutcome
import io.github.mataku.nikol.run.final
import io.github.mataku.nikol.run.promptWithResult
import io.github.mataku.nikol.run.runOutcome
import io.github.mataku.nikol.run.savesSession
import io.github.mataku.nikol.run.startScript
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.hasTab
import io.github.mataku.nikol.state.TerminalProbe
import io.github.mataku.nikol.terminal.visibleText
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import java.nio.file.Path
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteIfExists
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.writeText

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
  private val parentOf: (Int) -> Int?,
  private val clock: () -> Long,
  private val wallClock: () -> Long = System::currentTimeMillis,
  maxWaiting: Int = MAX_WAITING,
  private val startScripts: ResumeScripts = startScriptFolder(runsDir),
) {
  private val waiting = Semaphore(maxWaiting)

  private val nextRun = AtomicInteger(1)
  private val attentions = Attentions()
  private val resultsSeen = HashMap<RunId, Long>()
  private val returned = ReturnedOutcomes()
  private val asking = HashSet<RunId>()

  fun admits(peerPid: Int): Boolean = caller(peerPid) != null

  fun handle(peerPid: Int, line: String, peerGone: () -> Boolean = { false }): String {
    val request = try {
      Codec.decodeRequest(line)
    } catch (e: IllegalArgumentException) {
      return Codec.failure(ErrorCodes.BAD_REQUEST, "nikol could not read the request")
    }
    if (request.version != PROTOCOL_VERSION) {
      return Codec.failure(ErrorCodes.VERSION, "this nikol command speaks version ${request.version}, nikol speaks $PROTOCOL_VERSION; use the command inside the app")
    }
    val caller = caller(peerPid) ?: return Codec.failure(ErrorCodes.NOT_IN_NIKOL, "run nikol agent from a tab in nikol")
    val state = state()
    val ownRun = state.runs.values.firstOrNull { it.terminal == caller }
    val worker = ownRun != null || state.terminals[caller]?.worker == true
    if (request.method == Methods.ASK && !worker) {
      return Codec.failure(ErrorCodes.NOT_A_WORKER, "only a worker started by nikol agent can ask; it asks the agent that started it")
    }
    // A worker may run with fewer rights than the agent it would start (Codex in its sandbox starting Claude Code in auto mode, which runs most commands unasked), or steer a worker that has more.
    // Asking only hands text to the agent that started it, which reads it as it reads the report.
    if (worker && request.method != Methods.ASK) {
      return Codec.failure(ErrorCodes.WORKER, "a worker started by nikol agent cannot start or steer runs; it can only ask the agent that started it")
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
        Methods.GUIDE -> guide()
        else -> Codec.failure(ErrorCodes.BAD_REQUEST, "nikol does not know ${request.method}")
      }
    } catch (e: IllegalArgumentException) {
      Codec.failure(ErrorCodes.BAD_REQUEST, "nikol could not read the request: ${e.message}")
    } catch (e: IOException) {
      Codec.failure(ErrorCodes.FAILED, "nikol could not write the run's files: ${e.message}")
    }
  }

  // Refused rather than timed out: an agent runs a timed-out wait again at once, and would keep the connection busy in a loop.
  private fun holdingWait(block: () -> String): String {
    if (!waiting.tryAcquire()) return Codec.failure(ErrorCodes.FAILED, "nikol is holding as many waits and questions as it can; let some finish, then try again")
    return try {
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
    Files.list(runsDir).use { folders ->
      folders
        .filter { Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) }
        .filter { it.toAbsolutePath().normalize() !in kept }
        .filter { Files.getLastModifiedTime(it, LinkOption.NOFOLLOW_LINKS).toMillis() < oldest }
        .forEach { it.deleteRecursively() }
    }
  }

  private fun caller(peerPid: Int): TerminalId? {
    val shells = state().terminals.keys.mapNotNull { id -> probe(id)?.processId?.let { it to id } }.toMap()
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
      ?: return Codec.failure(ErrorCodes.NO_AGENT, "no agent runs in this tab, so nikol cannot tell which agent to start; name one with --agent ($known)")
    if (listOfNotNull(launch.choice.model, launch.choice.effort).any { !isChoiceValue(it) }) {
      return Codec.failure(ErrorCodes.FAILED, "role ${role?.name}'s model or effort has characters nikol does not pass on; use letters, digits and . _ : / [ ] -")
    }
    val name = launch.agent
    val agent = agents[name] ?: return Codec.failure(ErrorCodes.UNKNOWN_AGENT, "no agent named $name; nikol knows $known")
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
      startScript(agent, folderPath, directory.toString(), launch.choice)
    } catch (e: IllegalArgumentException) {
      return Codec.failure(ErrorCodes.FAILED, "nikol cannot start the run: ${e.message}")
    }
    Files.createDirectories(runsDir)
    Files.createDirectory(folder)
    folder.resolve(PROMPT_FILE).writeText(promptWithResult(prompt, "$folderPath/$RESULT_FILE"))
    val scriptPath = startScripts.write(id.value, script) ?: return Codec.failure(ErrorCodes.FAILED, "nikol could not write the run's start script")
    run(Command.StartRun(id, caller, name, agent.reportsStatus, folderPath, directory.toString(), scriptPath, launch.choice.model, launch.choice.effort, agent.savesSession))
    if (!awaitState { id in it.runs }) return Codec.failure(ErrorCodes.FAILED, "nikol could not open a tab for the run")
    return Codec.success(StartResult.serializer(), StartResult(id.value, state().runs.getValue(id).tab.value))
  }

  private fun awaitState(done: (AppState) -> Boolean): Boolean {
    val until = clock() + APPLY_MILLIS
    while (clock() < until) {
      if (done(state())) return true
      Thread.sleep(POLL_MILLIS / 4)
    }
    return false
  }

  private fun ownRun(caller: TerminalId, id: RunId, state: AppState = state()): AgentRun? {
    val workspace = state.workspaces.firstOrNull { workspace -> workspace.tabs.any { it.terminal == caller } }?.id ?: return null
    return state.runs[id]?.takeIf { it.workspace == workspace }
  }

  private fun wait(caller: TerminalId, params: WaitParams, peerGone: () -> Boolean): String {
    val ids = params.runs.distinct().map(::RunId)
    if (ids.isEmpty() || ids.size > MAX_WAIT_RUNS) return Codec.failure(ErrorCodes.BAD_REQUEST, "wait takes from 1 to $MAX_WAIT_RUNS runs")
    ids.firstOrNull { ownRun(caller, it) == null }?.let { return unknownRun(it) }
    val until = clock() + params.timeoutSeconds.coerceIn(1, MAX_WAIT_SECONDS) * 1000L
    while (true) {
      val state = state()
      ids.firstOrNull { it !in state.runs }?.let { return unknownRun(it) }
      if (peerGone()) return Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.TIMEOUT))
      val now = clock()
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
        return Codec.success(WaitResult.serializer(), WaitResult(chosen.outcome.wire, text, run.id.value))
      }
      if (now >= until) return Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.TIMEOUT))
      Thread.sleep(POLL_MILLIS)
    }
  }

  private fun entry(run: AgentRun, state: AppState, now: Long): WaitEntry {
    val id = run.id
    val resultSince = synchronized(resultsSeen) {
      if (Path.of(run.resultPath).exists()) resultsSeen.getOrPut(id) { now } else null.also { resultsSeen.remove(id) }
    }
    val outcome = runOutcome(run, run.terminal in state.terminals, resultSince, now)?.takeUnless { synchronized(attentions) { attentions.told(id, it) } }
    return WaitEntry(id, outcome, synchronized(returned) { returned.has(id, run.instructions) })
  }

  private fun ask(id: RunId?, params: AskParams, peerGone: () -> Boolean): String {
    if (params.text.isBlank()) return Codec.failure(ErrorCodes.BAD_REQUEST, "the question is empty")
    if (params.text.encodeToByteArray().size > MAX_QUESTION_BYTES) return Codec.failure(ErrorCodes.FAILED, "a question is at most $MAX_QUESTION_KIB KiB")
    if (id == null || !callerPresent(state(), id)) return Codec.success(AskResult.serializer(), AskResult(AskOutcome.GONE))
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
    if (!awaitState { it.runs[id]?.question?.text == params.text }) return Codec.failure(ErrorCodes.FAILED, "nikol could not pass the question on")
    val until = clock() + params.timeoutSeconds.coerceIn(1, MAX_ASK_SECONDS) * 1000L
    while (true) {
      val state = state()
      val question = state.runs[id]?.question?.takeIf { it.text == params.text }
      if (question == null || !callerPresent(state, id)) return Codec.success(AskResult.serializer(), AskResult(AskOutcome.GONE))
      question.answer?.let { answer ->
        run(Command.TakeAnswer(id, question.number))
        return Codec.success(AskResult.serializer(), AskResult(AskOutcome.ANSWER, answer))
      }
      if (peerGone() || clock() >= until) return Codec.success(AskResult.serializer(), AskResult(AskOutcome.TIMEOUT))
      Thread.sleep(POLL_MILLIS)
    }
  }

  // The caller has gone when its tab is closed or its agent has left it; a worker waiting for it would wait forever.
  private fun callerPresent(state: AppState, id: RunId): Boolean {
    val run = state.runs[id] ?: return false
    val terminal = state.workspaces.firstNotNullOfOrNull { workspace -> workspace.tabs.firstOrNull { it.id == run.caller }?.terminal } ?: return false
    return state.terminals[terminal]?.foregroundIsShell == false
  }

  private fun answer(caller: TerminalId, params: AnswerParams): String {
    val id = RunId(params.run)
    val run = ownRun(caller, id) ?: return unknownRun(id)
    val question = run.question?.takeIf { it.answer == null } ?: return Codec.failure(ErrorCodes.NO_QUESTION, "run ${params.run} has no question waiting for an answer")
    if (params.text.isBlank()) return Codec.failure(ErrorCodes.BAD_REQUEST, "the answer is empty")
    if (params.text.encodeToByteArray().size > MAX_PROMPT_BYTES) return Codec.failure(ErrorCodes.FAILED, "an answer is at most $MAX_PROMPT_KIB KiB")
    run(Command.AnswerRun(id, question.number, params.text))
    if (!awaitState { it.runs[id]?.question.let { asked -> asked == null || asked.number != question.number || asked.answer != null } }) {
      return Codec.failure(ErrorCodes.FAILED, "nikol could not pass the answer on")
    }
    return Codec.success()
  }

  private fun send(caller: TerminalId, params: SendParams): String {
    val id = RunId(params.run)
    val state = state()
    val run = ownRun(caller, id, state) ?: return unknownRun(id)
    if (!state.hasTab(run.tab) || state.terminals[run.terminal]?.foregroundIsShell != false || probe(run.terminal)?.foreground?.isShell != false) {
      return Codec.failure(ErrorCodes.NOT_RUNNING, "the agent of run ${params.run} is not running in its tab")
    }
    Path.of(run.resultPath).deleteIfExists()
    synchronized(resultsSeen) { resultsSeen.remove(id) }
    run(Command.SendToRun(id, params.text))
    // Answered once the store has the new instruction: a wait arriving before it would still see the done of the previous one.
    if (!awaitState { it.runs[id]?.let { sent -> sent.instructions > run.instructions } != false }) {
      return Codec.failure(ErrorCodes.FAILED, "nikol could not send the text to run ${params.run}")
    }
    return Codec.success()
  }

  // A run already closed is closed again without an error: an agent that is told otherwise tries again.
  private fun close(caller: TerminalId, params: CloseParams): String {
    val ids = params.runs.distinct().map(::RunId)
    if (ids.isEmpty() || ids.size > MAX_WAIT_RUNS) return Codec.failure(ErrorCodes.BAD_REQUEST, "close takes from 1 to $MAX_WAIT_RUNS runs")
    val state = state()
    ids.firstOrNull { ownRun(caller, it, state) == null }?.let { return unknownRun(it) }
    run(Command.CloseRuns(ids))
    if (!awaitState { now -> ids.none { now.hasTab(now.runs.getValue(it).tab) } }) {
      return Codec.failure(ErrorCodes.FAILED, "nikol could not close the runs")
    }
    return Codec.success()
  }

  private fun list(caller: TerminalId): String {
    val state = state()
    val workspace = state.workspaces.firstOrNull { workspace -> workspace.tabs.any { it.terminal == caller } }?.id
    val runs = state.runs.values
      .filter { run -> run.terminal in state.terminals && run.workspace == workspace }
      .sortedBy { it.id.value }
      .map { RunSummary(it.id.value, it.agent, it.tab.value, it.stateName()) }
    return Codec.success(ListResult.serializer(), ListResult(runs))
  }

  private fun roles(): String {
    val roles = roleFiles.workerNames().asSequence().mapNotNull { (readWorkerRole(it) as? RoleFiles.Read.Found)?.role }.take(MAX_LISTED_ROLES)
      .map { RoleSummary(it.name, it.agent, it.model, it.effort, it.description?.let(::shownLine)) }.toList()
    return Codec.success(RolesResult.serializer(), RolesResult(roles))
  }

  private fun guide(): String {
    val orchestrator = (roleFiles.read(ORCHESTRATOR_ROLE) as? RoleFiles.Read.Found)?.role
    return Codec.success(GuideResult.serializer(), GuideResult(orchestrator?.instructions?.takeIf { it.isNotBlank() }))
  }

  private fun shownLine(text: String): String = visibleText(text.lineSequence().first().filterNot { it < ' ' }).take(MAX_DESCRIPTION_CHARS)

  private fun readWorkerRole(name: String): RoleFiles.Read = if (isWorkerRoleName(name)) roleFiles.read(name) else RoleFiles.Read.Missing

  private fun refusal(name: String, read: RoleFiles.Read): String = when (read) {
    is RoleFiles.Read.Unreadable -> Codec.failure(ErrorCodes.FAILED, "nikol could not read role $name: ${read.reason}")
    RoleFiles.Read.TooLong -> Codec.failure(ErrorCodes.FAILED, "role $name is longer than 256 KiB")
    else -> {
      val known = roleFiles.workerNames().joinToString().ifEmpty { "none, in ${roleFiles.folder}" }
      Codec.failure(ErrorCodes.UNKNOWN_ROLE, "no role named $name; nikol knows $known")
    }
  }

  private fun AgentRun.stateName(): String = if (phase == RunPhase.STARTING) "starting" else lastState?.name?.lowercase() ?: "working"

  private fun unknownRun(id: RunId) = Codec.failure(ErrorCodes.UNKNOWN_RUN, "nikol has no run ${id.value}; runs are forgotten when nikol quits")

  // Not through a link, and only a regular file: a worker could point result.md at /dev/zero or a FIFO, and the read would never end.
  private fun readResult(path: Path): String? = try {
    if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
      null
    } else {
      Files.newByteChannel(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS).use { channel ->
        val buffer = ByteBuffer.allocate(MAX_RESULT_BYTES + 1)
        while (buffer.hasRemaining()) {
          if (channel.read(buffer) < 0) break
        }
        val cut = buffer.position() > MAX_RESULT_BYTES
        val text = String(buffer.array(), 0, minOf(buffer.position(), MAX_RESULT_BYTES), Charsets.UTF_8)
        (if (cut) "$text\n[nikol: the report was cut at 4 MiB]" else text).takeIf { it.isNotBlank() }
      }
    }
  } catch (_: IOException) {
    null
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
