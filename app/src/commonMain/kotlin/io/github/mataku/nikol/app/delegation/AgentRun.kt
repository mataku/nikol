package io.github.mataku.nikol.app.delegation

import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import io.github.mataku.nikol.app.text.singleLine
import kotlin.jvm.JvmInline

@JvmInline
value class RunId(val value: Int)

enum class RunPhase { STARTING, WORKING }

const val AGENT_START_LIMIT_MILLIS = 30_000L
const val SILENT_START_MILLIS = 20_000L
const val RESULT_SETTLE_MILLIS = 10_000L
const val QUIET_RESULT_SETTLE_MILLIS = 2_000L
const val DONE_WITHOUT_RESULT_MILLIS = 2_000L
const val INTERRUPTED_SETTLE_MILLIS = 2_000L

// The phase moves on events as the store sees them: reading AgentRecords later would miss states, since seen() and prompt starts rewrite records.
data class AgentRun(
  val id: RunId,
  val agent: String,
  val tab: TabId,
  val terminal: TerminalId,
  val folder: String,
  val reportsStatus: Boolean,
  val phaseSince: Long,
  val phase: RunPhase = RunPhase.STARTING,
  val agentSince: Long? = null,
  val agentLeft: Boolean = false,
  val lastState: State? = null,
  val lastReport: Long? = null,
  val lastReportAt: Long? = null,
  val record: String? = null,
  /** The agent's last report was working or blocked. Unlike [lastState] it outlives a send: Codex reports a state only when it changes, so a busy worker sent more says nothing until it stops. */
  val busy: Boolean = false,
  /** The worker went idle in the middle of its instruction, as an agent does when the user stops it in its tab. */
  val interrupted: Boolean = false,
  /** What the agent said of the error it stopped with, as one visible line. */
  val error: String? = null,
  val instructions: Int = 1,
  // Null never matches a caller's workspace, so a run made without one answers nobody.
  val workspace: WorkspaceId? = null,
  /** The tab of the agent that started the run. */
  val caller: TabId? = null,
  val model: String? = null,
  val effort: String? = null,
  /** The folder nikol started the worker in. */
  val directory: String? = null,
  /** Brought back from the saved layout: its agent was resumed and waits for a send. */
  val restored: Boolean = false,
  val question: Question? = null,
  val questions: Int = 0,
  val savesSession: Boolean = true,
  val role: String? = null,
  /** The first line of the instruction the worker has now, for display. */
  val task: String? = null,
  /** When the worker got that instruction, in milliseconds since 1970; null for a run brought back from the saved layout. */
  val startedAt: Long? = null,
  /** False for a run brought back from the saved layout, until it is sent something: its phase starts at the restart, not when its worker got its instruction. */
  val timed: Boolean = true,
) {
  // Made once: the lens state names it for every worker on every change of the app's state.
  val resultPath: String = "$folder/$RESULT_FILE"

  fun foreground(isShell: Boolean, now: Long): AgentRun = when {
    !isShell && agentSince == null -> copy(agentSince = now)
    isShell && agentSince != null -> copy(agentLeft = true)
    else -> this
  }

  // Pinned to the first record it reports, the program itself (an empty id) for Claude Code and Codex: counting a subagent's done would end the run while the agent still works.
  fun reported(status: ProgramStatus, order: Long, now: Long): AgentRun {
    if (status.state == State.CLEAR || (record != null && status.id != record) || (record == null && '/' in status.id)) return this
    // An agent may say idle again, such as on another Esc: a new report would be told to the caller as a new stop, and would hide that the run is done.
    if (status.state == State.IDLE && (lastState == State.IDLE || reportedEnd)) return this
    return copy(
      phase = RunPhase.WORKING,
      lastState = status.state,
      lastReport = order,
      lastReportAt = now,
      record = status.id,
      // Codex also reports idle when it starts, before it takes its prompt.
      interrupted = status.state == State.IDLE && busy,
      busy = status.state == State.WORKING || status.state == State.BLOCKED,
      error = if (status.state == State.ERROR) singleLine(status.message.take(MAX_ERROR_LENGTH * 4), MAX_ERROR_LENGTH) else null,
    )
  }

  // The same question asked again keeps its number, so that the caller is told about it once, and keeps an answer the worker has not taken yet.
  fun asked(text: String): AgentRun {
    if (question?.text == text) return this
    return copy(question = Question(questions + 1, text), questions = questions + 1)
  }

  fun answered(number: Int, text: String): AgentRun {
    val open = question?.takeIf { it.number == number && it.answer == null } ?: return this
    return copy(question = open.copy(answer = text))
  }

  fun answerTaken(): AgentRun = copy(question = null)

  // The question goes with a send: the worker stopped for it, and the send carries what the caller decided.
  fun sent(now: Long, wallNow: Long? = null, task: String? = null): AgentRun = copy(
    task = task,
    startedAt = wallNow,
    timed = true,
    phase = RunPhase.WORKING,
    phaseSince = now,
    lastState = null,
    lastReport = null,
    lastReportAt = null,
    interrupted = false,
    error = null,
    instructions = instructions + 1,
    restored = false,
    question = null,
  )
}

val AgentRun.lastActive: Long get() = maxOf(phaseSince, lastReportAt ?: phaseSince)

val AgentRun.idle: Boolean
  get() = agentLeft || (question == null && ((restored && lastState == null) || lastState == State.DONE || lastState == State.ERROR))

/**
 * How long the worker has worked on the instruction it has, up to its done or error once it reported one, or null when that is not known:
 * the phase of a run brought back after a restart starts at the restart, and an agent that left without a report left at a time nobody recorded.
 * [now] and the run's times are the monotonic clock's, never [AgentRun.startedAt], which jumps when the Mac's clock is set.
 */
fun AgentRun.elapsedMillis(now: Long): Long? {
  if (!timed) return null
  val finished = reportedEnd
  if (agentLeft && !finished) return null
  val end = if (finished) lastReportAt ?: now else now
  return (end - phaseSince).coerceAtLeast(0)
}

val AgentRun.reportedEnd: Boolean get() = lastState == State.DONE || lastState == State.ERROR

const val MAX_TASK_LENGTH = 200
const val MAX_ERROR_LENGTH = 500

// A prompt may be 960 KiB of one line or of empty lines, and a send's is read on the store's thread.
private const val TASK_SCAN_CHARS = 4096

/** The first line with something to show near the start of [text], as one visible line: [text] is a prompt an agent wrote, and may quote anything. */
fun taskSummary(text: String): String? =
  text.take(TASK_SCAN_CHARS).lineSequence().firstNotNullOfOrNull { line -> singleLine(line.take(MAX_TASK_LENGTH * 4), MAX_TASK_LENGTH) }

data class Question(val number: Int, val text: String, val answer: String? = null)

sealed interface RunOutcome {
  val exitCode: Int

  data object Result : RunOutcome {
    override val exitCode = 0
  }

  data class Attention(val key: String) : RunOutcome {
    override val exitCode = 4
  }

  data object NoResult : RunOutcome {
    override val exitCode = 5
  }

  data object Ended : RunOutcome {
    override val exitCode = 6
  }

  data class Question(val key: String) : RunOutcome {
    override val exitCode = 7
  }
}

/** An outcome that stays true until the next instruction, as opposed to one that is told once. */
val RunOutcome.final: Boolean get() = this == RunOutcome.Result || this == RunOutcome.NoResult || this == RunOutcome.Ended

/** [resultSince] is when the result file was first seen in the current phase, or null while it is missing. Null means keep waiting. */
fun runOutcome(run: AgentRun, alive: Boolean, resultSince: Long?, now: Long): RunOutcome? {
  if (!alive || run.agentLeft) return RunOutcome.Ended
  run.question?.takeIf { it.answer == null }?.let { return RunOutcome.Question("question:${it.number}") }
  // A resumed agent waits at its prompt and reports nothing until it is sent something, so the start rules would call it silent or gone.
  if (run.restored) return if (resultSince != null) RunOutcome.Result else RunOutcome.NoResult
  val agentSince = run.agentSince ?: return if (now - run.phaseSince >= AGENT_START_LIMIT_MILLIS) RunOutcome.Ended else null
  if (!run.reportsStatus) return if (resultSince != null && now - resultSince >= QUIET_RESULT_SETTLE_MILLIS) RunOutcome.Result else null
  if (run.phase == RunPhase.STARTING) {
    return if (now - agentSince >= SILENT_START_MILLIS) RunOutcome.Attention("silent:$agentSince") else null
  }
  val finished = run.lastState == State.DONE || run.lastState == State.ERROR
  return when {
    run.lastState == State.BLOCKED -> RunOutcome.Attention("blocked:${run.lastReport}")
    resultSince != null -> if (finished || now - resultSince >= RESULT_SETTLE_MILLIS) RunOutcome.Result else null
    finished && now - run.lastReportAt!! >= DONE_WITHOUT_RESULT_MILLIS -> RunOutcome.NoResult
    run.interrupted && now - run.lastReportAt!! >= INTERRUPTED_SETTLE_MILLIS -> RunOutcome.Attention("interrupted:${run.lastReport}")
    else -> null
  }
}

/** Answers each attention and question once: an entry agent that calls wait again at once would otherwise spend a turn on every call. */
class Attentions {
  private val answered = HashMap<RunId, String>()

  // Asked apart from told: a wait for several runs looks at all of them but tells only one, and the others must still be told later.
  fun told(run: RunId, outcome: RunOutcome): Boolean = outcome.onceKey?.let { answered[run] == it } ?: false

  fun tell(run: RunId, outcome: RunOutcome) {
    outcome.onceKey?.let { answered[run] = it }
  }

  fun filter(run: RunId, outcome: RunOutcome): RunOutcome? = outcome.takeUnless { told(run, it) }?.also { tell(run, it) }

  private val RunOutcome.onceKey: String?
    get() = when (this) {
      is RunOutcome.Attention -> key
      is RunOutcome.Question -> key
      else -> null
    }
}

/** Which runs a wait has already returned a final outcome for, per instruction. */
class ReturnedOutcomes {
  private val returned = HashMap<RunId, Int>()

  fun mark(run: RunId, instructions: Int) {
    returned[run] = instructions
  }

  fun has(run: RunId, instructions: Int): Boolean = returned[run] == instructions
}

data class WaitEntry(val run: RunId, val outcome: RunOutcome?, val returned: Boolean)

// A run already returned is skipped, or a finished run would come back on every wait and hide the others;
// when all of them were returned there is nothing else to wait for, and a wait for a single run keeps answering as it always did.
fun chooseOutcome(entries: List<WaitEntry>): WaitEntry? {
  entries.firstOrNull { it.outcome != null && !(it.returned && it.outcome.final) }?.let { return it }
  return entries.firstOrNull()?.takeIf { entries.all { it.outcome != null && it.returned && it.outcome.final } }
}
