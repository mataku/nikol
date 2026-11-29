package io.github.mataku.nikol.control

import io.github.mataku.nikol.protocol.Codec
import io.github.mataku.nikol.protocol.ErrorCodes
import io.github.mataku.nikol.protocol.ListResult
import io.github.mataku.nikol.protocol.Methods
import io.github.mataku.nikol.protocol.PROTOCOL_VERSION
import io.github.mataku.nikol.protocol.Request
import io.github.mataku.nikol.protocol.RunSummary
import io.github.mataku.nikol.protocol.SendParams
import io.github.mataku.nikol.protocol.StartParams
import io.github.mataku.nikol.protocol.StartResult
import io.github.mataku.nikol.protocol.WaitOutcome
import io.github.mataku.nikol.protocol.WaitParams
import io.github.mataku.nikol.protocol.WaitResult
import io.github.mataku.nikol.run.AgentRun
import io.github.mataku.nikol.run.Attentions
import io.github.mataku.nikol.run.PROMPT_FILE
import io.github.mataku.nikol.run.RESULT_FILE
import io.github.mataku.nikol.run.RunId
import io.github.mataku.nikol.run.RunOutcome
import io.github.mataku.nikol.run.RunPhase
import io.github.mataku.nikol.run.START_FILE
import io.github.mataku.nikol.run.agentsWith
import io.github.mataku.nikol.run.callerAgent
import io.github.mataku.nikol.run.callerTerminal
import io.github.mataku.nikol.run.promptWithResult
import io.github.mataku.nikol.run.runOutcome
import io.github.mataku.nikol.run.startScript
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalProbe
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import java.nio.file.Path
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
private const val KEEP_RUN_FOLDERS_MILLIS = 7L * 24 * 60 * 60 * 1000
private const val MAX_RESULT_BYTES = 4 * 1024 * 1024

/** [run] must hand the command to the store's thread; everything else may be called from any thread. */
class AgentRunService(
  private val runsDir: Path,
  private val state: () -> AppState,
  private val run: (Command) -> Unit,
  private val probe: (TerminalId) -> TerminalProbe?,
  private val parentOf: (Int) -> Int?,
  private val clock: () -> Long,
  private val wallClock: () -> Long = System::currentTimeMillis,
) {
  private val nextRun = AtomicInteger(1)
  private val attentions = Attentions()
  private val resultsSeen = HashMap<RunId, Long>()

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
    // A worker may run with fewer rights than the agent it would start (Codex in its sandbox starting Claude Code that skips permissions), or steer a worker that has more.
    if (state().runs.values.any { it.terminal == caller }) {
      return Codec.failure(ErrorCodes.WORKER, "a worker started by nikol agent cannot start or steer runs; only the agent that started it can")
    }
    return try {
      when (request.method) {
        Methods.START -> start(caller, Codec.params(request, StartParams.serializer()))
        Methods.WAIT -> wait(caller, Codec.params(request, WaitParams.serializer()), peerGone)
        Methods.SEND -> send(caller, Codec.params(request, SendParams.serializer()))
        Methods.LIST -> list(caller)
        else -> Codec.failure(ErrorCodes.BAD_REQUEST, "nikol does not know ${request.method}")
      }
    } catch (e: IllegalArgumentException) {
      Codec.failure(ErrorCodes.BAD_REQUEST, "nikol could not read the request: ${e.message}")
    } catch (e: IOException) {
      Codec.failure(ErrorCodes.FAILED, "nikol could not write the run's files: ${e.message}")
    }
  }

  @OptIn(ExperimentalPathApi::class)
  fun removeOldRunFolders() {
    if (!runsDir.isDirectory()) return
    val oldest = wallClock() - KEEP_RUN_FOLDERS_MILLIS
    // Path.deleteRecursively and NOFOLLOW_LINKS rather than File.deleteRecursively, which goes through a link that a worker left in its folder and deletes what it points at.
    Files.list(runsDir).use { folders ->
      folders
        .filter { Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) }
        .filter { Files.getLastModifiedTime(it, LinkOption.NOFOLLOW_LINKS).toMillis() < oldest }
        .forEach { it.deleteRecursively() }
    }
  }

  private fun caller(peerPid: Int): TerminalId? {
    val shells = state().terminals.keys.mapNotNull { id -> probe(id)?.processId?.let { it to id } }.toMap()
    return callerTerminal(peerPid, parentOf, shells)
  }

  private fun start(caller: TerminalId, params: StartParams): String {
    val agents = agentsWith(state().settings.agents)
    val known = agents.keys.sorted().joinToString()
    val name = params.agent ?: callerAgent(state().terminals[caller])
      ?: return Codec.failure(ErrorCodes.NO_AGENT, "no agent runs in this tab, so nikol cannot tell which agent to start; name one with --agent ($known)")
    val agent = agents[name] ?: return Codec.failure(ErrorCodes.UNKNOWN_AGENT, "no agent named $name; nikol knows $known")
    val directory = Path.of(params.directory)
    if (!directory.isAbsolute || !directory.isDirectory()) return Codec.failure(ErrorCodes.NO_DIRECTORY, "no folder at ${params.directory}")
    val id = RunId(nextRun.getAndIncrement())
    // The start time keeps a new run off a folder of the same id from an earlier launch of nikol, whose result.md would end the wait at once.
    val folder = runsDir.resolve("${id.value}-${wallClock()}")
    Files.createDirectories(runsDir)
    Files.createDirectory(folder)
    val folderPath = folder.toString()
    folder.resolve(PROMPT_FILE).writeText(promptWithResult(params.prompt, "$folderPath/$RESULT_FILE"))
    folder.resolve(START_FILE).writeText(startScript(agent, folderPath, directory.toString()))
    run(Command.StartRun(id, caller, name, agent.reportsStatus, folderPath, directory.toString()))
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
    val id = RunId(params.run)
    ownRun(caller, id) ?: return unknownRun(id)
    val until = clock() + params.timeoutSeconds.coerceIn(1, MAX_WAIT_SECONDS) * 1000L
    while (true) {
      val state = state()
      val run = state.runs[id] ?: return unknownRun(id)
      if (peerGone()) return Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.TIMEOUT))
      val result = Path.of(run.resultPath)
      val now = clock()
      val resultSince = synchronized(resultsSeen) {
        if (result.exists()) resultsSeen.getOrPut(id) { now } else null.also { resultsSeen.remove(id) }
      }
      val outcome = runOutcome(run, run.terminal in state.terminals, resultSince, now)?.let { synchronized(attentions) { attentions.filter(id, it) } }
      if (outcome != null) {
        val text = if (outcome == RunOutcome.Result || outcome == RunOutcome.Ended) readResult(result) else null
        return Codec.success(WaitResult.serializer(), WaitResult(outcome.wire, text))
      }
      if (now >= until) return Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.TIMEOUT))
      Thread.sleep(POLL_MILLIS)
    }
  }

  private fun send(caller: TerminalId, params: SendParams): String {
    val id = RunId(params.run)
    val state = state()
    val run = ownRun(caller, id, state) ?: return unknownRun(id)
    if (state.terminals[run.terminal]?.foregroundIsShell != false || probe(run.terminal)?.foreground?.isShell != false) {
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

  private fun list(caller: TerminalId): String {
    val state = state()
    val workspace = state.workspaces.firstOrNull { workspace -> workspace.tabs.any { it.terminal == caller } }?.id
    val runs = state.runs.values
      .filter { run -> run.terminal in state.terminals && run.workspace == workspace }
      .sortedBy { it.id.value }
      .map { RunSummary(it.id.value, it.agent, it.tab.value, it.stateName()) }
    return Codec.success(ListResult.serializer(), ListResult(runs))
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
        while (buffer.hasRemaining() && channel.read(buffer) >= 0) Unit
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
    }
}
