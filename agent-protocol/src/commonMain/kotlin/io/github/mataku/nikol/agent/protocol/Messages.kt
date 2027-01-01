package io.github.mataku.nikol.agent.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

const val PROTOCOL_VERSION = 2

const val MAX_WAIT_RUNS = 16

const val MAX_QUESTION_KIB = 64

@Serializable
data class Request(val version: Int, val method: String, val params: JsonObject = JsonObject(emptyMap()))

@Serializable
data class ErrorBody(val code: String, val message: String)

@Serializable
data class Response(val ok: Boolean, val result: JsonElement? = null, val error: ErrorBody? = null)

object Methods {
  const val START = "agent.start"
  const val WAIT = "agent.wait"
  const val SEND = "agent.send"
  const val LIST = "agent.list"
  const val ROLES = "agent.roles"
  const val GUIDE = "agent.guide"
  const val ASK = "agent.ask"
  const val ANSWER = "agent.answer"
  const val CLOSE = "agent.close"
}

object ErrorCodes {
  const val BAD_REQUEST = "bad-request"
  const val VERSION = "version"
  const val NOT_IN_NIKOL = "not-in-nikol"
  const val WORKER = "worker"
  const val UNKNOWN_AGENT = "unknown-agent"
  const val NO_AGENT = "no-agent"
  const val UNKNOWN_ROLE = "unknown-role"
  const val NO_DIRECTORY = "no-directory"
  const val UNKNOWN_RUN = "unknown-run"
  const val NOT_RUNNING = "not-running"
  const val FAILED = "failed"
  const val NO_QUESTION = "no-question"
  const val NOT_A_WORKER = "not-a-worker"
}

@Serializable
data class StartParams(val agent: String? = null, val directory: String, val prompt: String, val role: String? = null)

@Serializable
data class StartResult(val run: Int, val tab: Int)

@Serializable
data class WaitParams(val runs: List<Int>, val timeoutSeconds: Int)

@Serializable
enum class WaitOutcome(val exitCode: Int) {
  RESULT(0),
  TIMEOUT(3),
  ATTENTION(4),
  NO_RESULT(5),
  ENDED(6),
  QUESTION(7),
}

@Serializable
data class RunElapsed(val run: Int, val seconds: Int)

@Serializable
enum class StopReason { INTERRUPTED, ERROR }

/** Why a worker stopped before its report; [message] is the agent's own text. */
@Serializable
data class RunStop(val run: Int, val reason: StopReason, val message: String? = null)

/**
 * [elapsed] holds, for each run waited for whose time is known, how long it has worked on the instruction it has. [stops] holds the run
 * the outcome is about when it stopped before its report, or, on a timeout, each run that is still interrupted.
 */
@Serializable
data class WaitResult(val outcome: WaitOutcome, val result: String? = null, val run: Int? = null, val elapsed: List<RunElapsed> = emptyList(), val stops: List<RunStop> = emptyList())

@Serializable
data class AskParams(val text: String, val timeoutSeconds: Int)

@Serializable
enum class AskOutcome(val exitCode: Int) {
  ANSWER(0),
  TIMEOUT(3),
  GONE(6),
}

@Serializable
data class AskResult(val outcome: AskOutcome, val answer: String? = null)

@Serializable
data class AnswerParams(val run: Int, val text: String)

@Serializable
data class SendParams(val run: Int, val text: String)

@Serializable
data class CloseParams(val runs: List<Int>)

@Serializable
data class RunSummary(val run: Int, val agent: String, val tab: Int, val state: String, val elapsedSeconds: Int? = null)

@Serializable
data class ListResult(val runs: List<RunSummary>)

@Serializable
data class RoleSummary(
  val name: String,
  val agent: String? = null,
  val model: String? = null,
  val effort: String? = null,
  val description: String? = null,
)

@Serializable
data class RolesResult(val roles: List<RoleSummary>)

@Serializable
data class GuideResult(val instructions: String? = null, val role: String = "orchestrator")
