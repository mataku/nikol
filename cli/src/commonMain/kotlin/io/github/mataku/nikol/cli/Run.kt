package io.github.mataku.nikol.cli

import io.github.mataku.nikol.lens.core.LensLintFiles
import io.github.mataku.nikol.lens.core.LensLoader
import io.github.mataku.nikol.lens.core.lintLenses
import io.github.mataku.nikol.lens.core.SHIPPED_POPUPS
import io.github.mataku.nikol.lens.core.lensManifests
import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.settings.core.SettingsLintFiles
import io.github.mataku.nikol.settings.core.lintSettings
import io.github.mataku.nikol.agent.protocol.AnswerParams
import io.github.mataku.nikol.agent.protocol.AskOutcome
import io.github.mataku.nikol.agent.protocol.AskParams
import io.github.mataku.nikol.agent.protocol.AskResult
import io.github.mataku.nikol.agent.protocol.CloseParams
import io.github.mataku.nikol.agent.protocol.Codec
import io.github.mataku.nikol.agent.protocol.ListResult
import io.github.mataku.nikol.agent.protocol.Methods
import io.github.mataku.nikol.agent.protocol.AGENT_GUIDE
import io.github.mataku.nikol.agent.protocol.GuideResult
import io.github.mataku.nikol.agent.protocol.MAX_PROMPT_KIB
import io.github.mataku.nikol.agent.protocol.MAX_WAIT_RUNS
import io.github.mataku.nikol.agent.protocol.guideWith
import io.github.mataku.nikol.agent.protocol.Response
import io.github.mataku.nikol.agent.protocol.RolesResult
import io.github.mataku.nikol.agent.protocol.RunStop
import io.github.mataku.nikol.agent.protocol.SendParams
import io.github.mataku.nikol.agent.protocol.StartParams
import io.github.mataku.nikol.agent.protocol.StartResult
import io.github.mataku.nikol.agent.protocol.StopReason
import io.github.mataku.nikol.agent.protocol.WaitOutcome
import io.github.mataku.nikol.agent.protocol.WaitParams
import io.github.mataku.nikol.agent.protocol.WaitResult
import io.github.mataku.nikol.settings.core.configDirectory
import io.github.mataku.nikol.lens.core.visibleText

interface CliPlatform {
  fun cwd(): String

  fun home(): String

  fun env(name: String): String?

  /** Null when [path] does not exist. */
  fun realpath(path: String): String?

  fun readFile(path: String): String?

  /** Null when it cannot be read or is too long. */
  fun readStdin(): String?

  /** Sends [line] to the running nikol and returns its answer. */
  fun request(line: String): String

  fun nowMillis(): Long

  fun sleep(millis: Long)

  val lensFiles: LensLintFiles

  val lensLoader: LensLoader

  val settingsFiles: SettingsLintFiles
}

/** [sent] when the request may have reached nikol before the connection failed, rather than when nothing answered at all. */
class TransportException(message: String, val sent: Boolean = false) : Exception(message)

// Thrown when the time ran out while nikol was closed with this tab's programs kept running.
private class ClosedException : Exception("Nikol is still closed")

private class UsageException(message: String) : Exception(message)

internal class CliException(message: String) : Exception(message)

const val EXIT_ERROR = 1
const val EXIT_USAGE = 2

// Below the 10-minute limit Claude Code puts on a command it runs in the foreground.
const val DEFAULT_WAIT_SECONDS = 540

// Below the 2 minutes Claude Code gives a command it runs when no timeout is named: a worker knows of ask only from one sentence in its prompt.
const val DEFAULT_ASK_SECONDS = 100

// How long a command other than wait and ask waits for a closed nikol, under the same 2 minutes.
const val REOPEN_SECONDS = 100
private const val RETRY_MILLIS = 1000L

fun run(args: List<String>, platform: CliPlatform, out: (String) -> Unit, err: (String) -> Unit): Int = try {
  Cli(platform, out, err).run(args)
} catch (e: UsageException) {
  err("nikol: ${printable(e.message.orEmpty())}")
  err(USAGE)
  EXIT_USAGE
} catch (e: CliException) {
  err("nikol: ${printable(e.message.orEmpty())}")
  EXIT_ERROR
} catch (e: TransportException) {
  err("nikol: cannot reach Nikol (${e.message}); is Nikol running?")
  EXIT_ERROR
} catch (_: ClosedException) {
  err("nikol: Nikol is still closed; run the same command again to keep waiting for it")
  EXIT_ERROR
} catch (e: IllegalArgumentException) {
  err("nikol: could not read Nikol's answer (${e.message}); Nikol and this command may be from different versions")
  EXIT_ERROR
}

private class Cli(private val platform: CliPlatform, private val out: (String) -> Unit, private val err: (String) -> Unit) {
  fun run(args: List<String>): Int {
    val command = args.firstOrNull() ?: throw UsageException("no command")
    return when (command) {
      "--help", "-h", "help" -> 0.also { out(USAGE) }
      "--version" -> 0.also { out("nikol $VERSION") }
      "agent-guide" -> 0.also { out(guide()) }
      "agent" -> agent(args.drop(1))
      "lens" -> lens(args.drop(1))
      "settings" -> settings(args.drop(1))
      else -> throw UsageException("unknown command '$command'")
    }
  }

  private fun agent(args: List<String>): Int {
    val options = Options.parse(args.drop(1))
    return when (val command = args.firstOrNull()) {
      "start" -> start(options)
      "wait" -> wait(options)
      "send" -> send(options)
      "ask" -> ask(options)
      "answer" -> answer(options)
      "close" -> close(options)
      "list" -> list(options)
      "roles" -> roles(options)
      else -> throw UsageException(if (command == null) "no agent command" else "unknown agent command '$command'")
    }
  }

  private fun lens(args: List<String>): Int = when (val command = args.firstOrNull()) {
    "lint" -> lint(Options.parse(args.drop(1)))
    else -> throw UsageException(if (command == null) "no lens command" else "unknown lens command '$command'")
  }

  private fun lint(options: Options): Int {
    val given = lintFolder(options)
    val folder = given?.let(::absolute) ?: "${configFolder()}/lenses"
    val problems = lintLenses(folder, platform.lensFiles, platform.lensLoader) ?: throw CliException("no folder at ${given ?: folder}")
    report(given, folder, problems.map { it.path to if (it.warning) "warning: ${it.message}" else it.message })
    return if (problems.all { it.warning }) 0 else EXIT_ERROR
  }

  private fun settings(args: List<String>): Int = when (val command = args.firstOrNull()) {
    "lint" -> settingsLint(Options.parse(args.drop(1)))
    else -> throw UsageException(if (command == null) "no settings command" else "unknown settings command '$command'")
  }

  private fun settingsLint(options: Options): Int {
    val given = lintFolder(options)
    val folder = given?.let(::absolute) ?: configFolder()
    if (platform.realpath(folder) == null) throw CliException("no folder at ${given ?: folder}")
    val lenses = lensManifests("$folder/lenses", platform.lensFiles)
    // One of the user's takes the place of Nikol's own of the same name, also when it is off.
    val shipped = SHIPPED_POPUPS.filterKeys { id -> lenses.none { it.first == id } }.map { (id, name) -> PopupLens(id, name) }
    val popups = shipped + lenses.filter { (_, manifest) -> manifest.enabled && manifest.popup != null }.map { (id, manifest) -> PopupLens(id, manifest.name) }
    return report(given, folder, lintSettings(folder, platform.settingsFiles, popups).map { it.path to it.message })
  }

  private fun lintFolder(options: Options): String? {
    if (options.json || options.hasValues || options.positional.size > 1) throw UsageException("lint takes one folder and no options")
    return options.positional.firstOrNull()
  }

  private fun configFolder(): String = configDirectory(platform.env("XDG_CONFIG_HOME"), platform.home())

  private fun report(given: String?, folder: String, problems: List<Pair<String, String>>): Int {
    val shown = given?.trimEnd('/')?.ifEmpty { "/" } ?: folder
    problems.forEach { (path, message) -> out(printable("${if (shown == "/") "" else shown}/$path: $message")) }
    return if (problems.isEmpty()) 0 else EXIT_ERROR
  }

  private fun start(options: Options): Int {
    val agent = options.value("--agent")
    val role = options.value("--role")
    val dir = options.value("--dir") ?: throw UsageException("start needs --dir")
    val promptFile = options.value("--prompt-file")
    val prompt = when {
      promptFile != null -> platform.readFile(absolute(promptFile)) ?: throw CliException("cannot read $promptFile; a prompt is a file of at most $MAX_PROMPT_KIB KiB")
      options.positional.singleOrNull() == "-" -> (platform.readStdin() ?: throw CliException("cannot read standard input; a prompt or a text is at most $MAX_PROMPT_KIB KiB"))
      else -> throw UsageException("start needs --prompt-file <path> or - for standard input")
    }
    if (prompt.isBlank()) throw CliException("the prompt is empty")
    val directory = platform.realpath(absolute(dir)) ?: throw CliException("no folder at $dir")
    val result = Codec.result(call { Codec.request(Methods.START, StartParams.serializer(), StartParams(agent, directory, prompt, role)) }, StartResult.serializer())
    out(if (options.json) Codec.json.encodeToString(StartResult.serializer(), result) else "run ${result.run} (tab ${result.tab})")
    return 0
  }

  private fun wait(options: Options): Int {
    val runs = runs(options, "wait")
    val timeout = timeout(options) ?: DEFAULT_WAIT_SECONDS
    val answer = try {
      call(seconds = timeout, resendable = true) { left -> Codec.request(Methods.WAIT, WaitParams.serializer(), WaitParams(runs, left)) }
    } catch (_: ClosedException) {
      null
    }
    val result = answer?.let { Codec.result(it, WaitResult.serializer()) } ?: WaitResult(WaitOutcome.TIMEOUT)
    if (options.json) {
      out(Codec.json.encodeToString(WaitResult.serializer(), result))
      return result.outcome.exitCode
    }
    val run = result.run ?: runs.first()
    val elapsed = result.elapsed.associate { it.run to duration(it.seconds) }
    if (runs.size > 1 && result.outcome != WaitOutcome.TIMEOUT) err("nikol: run $run")
    result.result?.let(out)
    tellOutcome(result, run, runs, elapsed)
    return result.outcome.exitCode
  }

  private fun tellOutcome(result: WaitResult, run: Int, runs: List<Int>, elapsed: Map<Int, String>) {
    when (result.outcome) {
      WaitOutcome.RESULT -> elapsed[run]?.let { err("nikol: run $run finished in $it") }
      WaitOutcome.TIMEOUT -> tellTimeout(runs, result.stops.map { it.run }, elapsed)
      WaitOutcome.ATTENTION -> err(
        if (result.stops.any { it.reason == StopReason.INTERRUPTED }) "nikol: run $run was interrupted in its tab, most likely by the user; ask them how it should go on, then use nikol agent send $run or wait again"
        else "nikol: run $run is waiting for an answer in its tab; ask the user to look at it, then wait again",
      )
      WaitOutcome.NO_RESULT -> tellNoResult(run, result.stops.firstOrNull { it.reason == StopReason.ERROR })
      WaitOutcome.ENDED -> err("nikol: the agent of run $run has exited or its tab was closed")
      WaitOutcome.QUESTION -> err("nikol: run $run asks a question; answer it with nikol agent answer $run, then wait again")
    }
  }

  private fun tellTimeout(runs: List<Int>, interrupted: List<Int>, elapsed: Map<Int, String>) {
    val working = runs - interrupted.toSet()
    if (working.isNotEmpty()) err("nikol: ${stillWorking(working, elapsed)}; run nikol agent wait ${working.joinToString(" ")} again")
    interrupted.forEach { err("nikol: run $it is still stopped in its tab, where it was interrupted; ask the user how it should go on rather than waiting for it") }
  }

  private fun tellNoResult(run: Int, error: RunStop?) {
    if (error == null) return err("nikol: run $run finished without writing its result; ask it to with nikol agent send $run")
    err("nikol: run $run stopped with an error and wrote no result; see to the cause before nikol agent send $run")
    // On a line of its own, so that the worker's text cannot pass for Nikol's.
    error.message?.let { err("nikol: the worker's error: $it") }
  }

  private fun stillWorking(runs: List<Int>, elapsed: Map<Int, String>): String {
    if (runs.size == 1) return "run ${runs.single()} is still working" + elapsed[runs.single()]?.let { " after $it" }.orEmpty()
    val times = runs.mapNotNull { run -> elapsed[run]?.let { "run $run: $it" } }
    return "the runs are still working" + if (times.isEmpty()) "" else " (${times.joinToString()})"
  }

  private fun timeout(options: Options): Int? =
    options.value("--timeout")?.let { it.toIntOrNull()?.takeIf { seconds -> seconds > 0 } ?: throw UsageException("--timeout needs a number of seconds") }

  private fun send(options: Options): Int {
    val run = runId(options)
    val text = text(options, "send", at = 1)
    call { Codec.request(Methods.SEND, SendParams.serializer(), SendParams(run, text)) }
    return 0
  }

  private fun close(options: Options): Int {
    val runs = runs(options, "close")
    call { Codec.request(Methods.CLOSE, CloseParams.serializer(), CloseParams(runs)) }
    return 0
  }

  private fun answer(options: Options): Int {
    val run = runId(options)
    val text = text(options, "answer", at = 1)
    call { Codec.request(Methods.ANSWER, AnswerParams.serializer(), AnswerParams(run, text)) }
    return 0
  }

  private fun ask(options: Options): Int {
    val question = text(options, "ask", at = 0)
    val timeout = timeout(options) ?: DEFAULT_ASK_SECONDS
    // Asked again after a drop: the same text keeps its number, so the caller is told once.
    val answer = try {
      call(seconds = timeout, resendable = true) { left -> Codec.request(Methods.ASK, AskParams.serializer(), AskParams(question, left)) }
    } catch (_: ClosedException) {
      null
    }
    val result = answer?.let { Codec.result(it, AskResult.serializer()) } ?: AskResult(AskOutcome.TIMEOUT)
    when (result.outcome) {
      AskOutcome.ANSWER -> result.answer?.let(out)
      AskOutcome.TIMEOUT -> err("nikol: no answer yet; run the same command again to keep waiting")
      AskOutcome.GONE -> err("nikol: the agent that started you is gone; decide yourself and say so in your report")
    }
    return result.outcome.exitCode
  }

  private fun text(options: Options, command: String, at: Int): String {
    if (options.positional.size > at + 1) throw UsageException("$command takes the text as one argument; quote it, or use - for standard input")
    val text = when (val given = options.positional.getOrNull(at)) {
      null -> throw UsageException("$command needs the text, or - for standard input")
      "-" -> (platform.readStdin() ?: throw CliException("cannot read standard input; a prompt or a text is at most $MAX_PROMPT_KIB KiB"))
      else -> given
    }
    if (text.isBlank()) throw CliException("the text is empty")
    return text
  }

  private fun list(options: Options): Int {
    val result = Codec.result(call(resendable = true) { Codec.request(Methods.LIST) }, ListResult.serializer())
    if (options.json) {
      out(Codec.json.encodeToString(ListResult.serializer(), result))
    } else {
      result.runs.forEach { out("run ${it.run}  ${it.agent}  tab ${it.tab}  ${it.state}" + it.elapsedSeconds?.let { seconds -> "  ${duration(seconds)}" }.orEmpty()) }
    }
    return 0
  }

  // The fixed text still helps when nikol is not running, so a failure to reach it only leaves the user's part out.
  private fun guide(): String {
    val result = try {
      Codec.result(call(seconds = 0) { Codec.request(Methods.GUIDE) }, GuideResult.serializer())
    } catch (_: TransportException) {
      null
    } catch (_: CliException) {
      null
    } catch (_: IllegalArgumentException) {
      null
    }
    return if (result == null) guideWith(null) else guideWith(result.instructions, result.role)
  }

  private fun roles(options: Options): Int {
    val result = Codec.result(call(resendable = true) { Codec.request(Methods.ROLES) }, RolesResult.serializer())
    when {
      options.json -> out(Codec.json.encodeToString(RolesResult.serializer(), result))
      result.roles.isEmpty() -> out("no roles; the user can add them as md files in Nikol's roles folder")
      else -> result.roles.forEach { role ->
        out(listOfNotNull(role.name, role.agent ?: "(your agent)", role.model, role.effort, role.description).joinToString("  "))
      }
    }
    return 0
  }

  private fun runs(options: Options, command: String): List<Int> {
    val runs = options.positional.ifEmpty { throw UsageException("missing the run id") }.map(::runNumber).distinct()
    if (runs.size > MAX_WAIT_RUNS) throw UsageException("$command takes at most $MAX_WAIT_RUNS runs")
    return runs
  }

  private fun runId(options: Options): Int = runNumber(options.positional.firstOrNull() ?: throw UsageException("missing the run id"))

  private fun runNumber(given: String): Int = given.toIntOrNull() ?: throw UsageException("'$given' is not a run id")

  /**
   * Sends the request [line] builds from the seconds left of [seconds]. In a nikol tab, nikol that does not answer was closed with this tab's
   * programs kept running, so the request waits for it to open again, until [seconds] run out.
   * A request is sent again after its connection dropped only when [resendable], since nikol may have acted on it: a second send would type the text twice.
   */
  private fun call(seconds: Int = REOPEN_SECONDS, resendable: Boolean = false, line: (secondsLeft: Int) -> String): Response {
    val deadline = platform.nowMillis() + seconds * 1000L
    var told = false
    while (true) {
      val left = ((deadline - platform.nowMillis()) / 1000).toInt()
      val answer = try {
        platform.request(line(left.coerceAtLeast(1)))
      } catch (e: TransportException) {
        if (platform.env("TERM_PROGRAM") != "nikol" || (e.sent && !resendable)) throw e
        if (left < 1) if (told) throw ClosedException() else throw e
        if (!told) err("nikol: Nikol is closed; waiting for it to open again")
        told = true
        platform.sleep(RETRY_MILLIS)
        continue
      }
      val response = Codec.decodeResponse(answer)
      if (!response.ok) throw CliException(response.error?.message ?: "Nikol refused the request")
      return response
    }
  }

  private fun absolute(path: String): String = normalized(if (path.startsWith("/")) path else "${platform.cwd()}/$path")
}

// Escaped rather than removed: a folder or field name is shown as written, and a control character in it would act on the terminal,
// while a direction override would make the line read as something else.
internal fun printable(text: String): String = buildString {
  var at = 0
  while (at < text.length) {
    val c = text[at]
    val low = text.getOrNull(at + 1)
    if (c.isHighSurrogate() && low != null && low.isLowSurrogate()) {
      val code = 0x10000 + ((c.code - 0xD800) shl 10) + (low.code - 0xDC00)
      if (code in TAG_CHARACTERS) append("\\u{").append(code.toString(16)).append('}') else append(c).append(low)
      at += 2
      continue
    }
    val hidden = c < ' ' || c in '\u007f'..'\u009f' || visibleText(c.toString()).isEmpty()
    if (hidden) append("\\u").append(c.code.toString(16).padStart(4, '0')) else append(c)
    at++
  }
}

/** A time for an agent to read at a glance: `45s`, `12m 30s`, `1h 02m`. */
internal fun duration(seconds: Int): String {
  val total = seconds.coerceAtLeast(0)
  val minutes = total / 60
  return when {
    total < 60 -> "${total}s"
    minutes < 60 -> "${minutes}m ${(total % 60).toString().padStart(2, '0')}s"
    else -> "${minutes / 60}h ${(minutes % 60).toString().padStart(2, '0')}m"
  }
}

private val TAG_CHARACTERS = 0xE0000..0xE007F

fun normalized(path: String): String {
  val parts = ArrayList<String>()
  for (part in path.split('/')) {
    when (part) {
      "", "." -> Unit
      ".." -> parts.removeLastOrNull()
      else -> parts += part
    }
  }
  return "/" + parts.joinToString("/")
}

private class Options(val positional: List<String>, private val values: Map<String, String>, val json: Boolean) {
  fun value(name: String): String? = values[name]

  val hasValues: Boolean get() = values.isNotEmpty()

  companion object {
    private val WITH_VALUE = setOf("--agent", "--role", "--dir", "--prompt-file", "--timeout")

    fun parse(args: List<String>): Options {
      val positional = ArrayList<String>()
      val values = HashMap<String, String>()
      var json = false
      var at = 0
      while (at < args.size) {
        val arg = args[at]
        when {
          arg == "--json" -> json = true
          arg in WITH_VALUE -> values[arg] = args.getOrNull(++at) ?: throw UsageException("$arg needs a value")
          arg.startsWith("--") -> throw UsageException("unknown option '$arg'")
          else -> positional += arg
        }
        at++
      }
      return Options(positional, values, json)
    }
  }
}
