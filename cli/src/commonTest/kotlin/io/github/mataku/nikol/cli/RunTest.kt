package io.github.mataku.nikol.cli

import io.github.mataku.nikol.lens.core.FileInfo
import io.github.mataku.nikol.lens.core.FileState
import io.github.mataku.nikol.lens.core.LensLintFiles
import io.github.mataku.nikol.lens.core.LensLoader
import io.github.mataku.nikol.settings.core.SettingsLintFiles
import io.github.mataku.nikol.agent.protocol.AGENT_GUIDE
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
import io.github.mataku.nikol.agent.protocol.RoleSummary
import io.github.mataku.nikol.agent.protocol.RolesResult
import io.github.mataku.nikol.agent.protocol.RunElapsed
import io.github.mataku.nikol.agent.protocol.RunSummary
import io.github.mataku.nikol.agent.protocol.SendParams
import io.github.mataku.nikol.agent.protocol.StartParams
import io.github.mataku.nikol.agent.protocol.StartResult
import io.github.mataku.nikol.agent.protocol.RunStop
import io.github.mataku.nikol.agent.protocol.StopReason
import io.github.mataku.nikol.agent.protocol.WaitOutcome
import io.github.mataku.nikol.agent.protocol.WaitParams
import io.github.mataku.nikol.agent.protocol.WaitResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RunTest {
  private class FakePlatform : CliPlatform {
    val requests = ArrayList<String>()
    var reply: (String) -> String = { Codec.success() }
    val files = HashMap<String, String>()
    var stdin = ""
    var reachable = true
    val env = HashMap<String, String>()
    val lensTexts = HashMap<String, String>()
    val lensFolders = HashSet<String>()

    override fun cwd() = "/Users/me/src/app"

    override fun home() = "/Users/me"

    override fun env(name: String): String? = env[name]

    override val lensFiles = object : LensLintFiles {
      override fun folders(folder: String): List<String>? =
        if (folder in lensFolders) lensFolders.filter { it.substringBeforeLast('/') == folder }.map { it.substringAfterLast('/') } else null

      override fun info(path: String, root: String) =
        if (path in lensTexts) FileInfo(FileState.REGULAR, lensTexts.getValue(path).length.toLong()) else FileInfo(FileState.MISSING)

      override fun read(path: String, maxBytes: Long): String? = lensTexts[path]
    }

    var loadProblem: String? = null

    override val lensLoader = LensLoader { _, _ -> loadProblem }

    override val settingsFiles = object : SettingsLintFiles {
      override fun size(path: String): Long? = lensTexts[path]?.length?.toLong()

      override fun exists(path: String): Boolean = path in lensTexts

      override fun read(path: String, maxBytes: Long): String? = lensTexts[path]
    }

    fun lens(folder: String, manifest: String, main: Boolean = true) {
      lensFolders += folder.substringBeforeLast('/')
      lensFolders += folder
      lensTexts["$folder/manifest.json"] = manifest
      if (main) lensTexts["$folder/main.js"] = ""
    }

    override fun realpath(path: String): String? = path.takeIf { it.startsWith("/") && it != "/missing" }

    override fun readFile(path: String): String? = files[path]

    override fun readStdin(): String? = stdin

    var now = 0L
    val slept = ArrayList<Long>()

    /** Runs at each sleep, so that a test can bring nikol back. */
    var onSleep: () -> Unit = {}

    /** Set to drop the connection after the request was sent, as when nikol quits while it handles it. */
    var dropAfterSend = false

    override fun nowMillis(): Long = now

    override fun sleep(millis: Long) {
      slept += millis
      now += millis
      onSleep()
    }

    override fun request(line: String): String {
      if (!reachable) throw TransportException("connect: Connection refused", sent = false)
      requests += line
      if (dropAfterSend) throw TransportException("Nikol closed the connection", sent = true)
      return reply(line)
    }
  }

  private val platform = FakePlatform()
  private val out = ArrayList<String>()
  private val err = ArrayList<String>()

  private fun run(vararg args: String) = run(args.toList(), platform, { out += it }, { err += it })

  private fun lastRequest() = Codec.decodeRequest(platform.requests.last())

  @Test
  fun startSendsTheAgentTheAbsoluteFolderAndThePromptFromAFile() {
    platform.files["/Users/me/src/app/task.md"] = "Implement it."
    platform.reply = { Codec.success(StartResult.serializer(), StartResult(7, 5)) }
    assertEquals(0, run("agent", "start", "--agent", "codex", "--dir", "../wt", "--prompt-file", "task.md"))
    assertEquals(Methods.START, lastRequest().method)
    assertEquals(StartParams("codex", "/Users/me/src/wt", "Implement it."), Codec.params(lastRequest(), StartParams.serializer()))
    assertEquals(listOf("run 7 (tab 5)"), out)
  }

  @Test
  fun startReadsThePromptFromStandardInputForADash() {
    platform.stdin = "From stdin."
    platform.reply = { Codec.success(StartResult.serializer(), StartResult(1, 2)) }
    assertEquals(0, run("agent", "start", "--agent", "claude", "--dir", "/src", "-"))
    assertEquals("From stdin.", Codec.params(lastRequest(), StartParams.serializer()).prompt)
  }

  @Test
  fun startWithoutAnAgentLeavesTheChoiceToNikol() {
    platform.stdin = "x"
    platform.reply = { Codec.success(StartResult.serializer(), StartResult(1, 2)) }
    assertEquals(0, run("agent", "start", "--dir", "/src", "-"))
    assertEquals(null, Codec.params(lastRequest(), StartParams.serializer()).agent)
  }

  @Test
  fun startSendsTheRole() {
    platform.stdin = "x"
    platform.reply = { Codec.success(StartResult.serializer(), StartResult(1, 2)) }
    assertEquals(0, run("agent", "start", "--role", "review", "--dir", "/src", "-"))
    assertEquals(StartParams(null, "/src", "x", "review"), Codec.params(lastRequest(), StartParams.serializer()))
  }

  @Test
  fun rolesPrintsEachRoleOnALine() {
    platform.reply = {
      Codec.success(
        RolesResult.serializer(),
        RolesResult(listOf(RoleSummary("design", model = "fable", description = "Designs before coding"), RoleSummary("review", agent = "codex"))),
      )
    }
    assertEquals(0, run("agent", "roles"))
    assertEquals(Methods.ROLES, lastRequest().method)
    assertEquals(listOf("design  (your agent)  fable  Designs before coding", "review  codex"), out)
  }

  @Test
  fun rolesSaysWhenThereAreNone() {
    platform.reply = { Codec.success(RolesResult.serializer(), RolesResult(emptyList())) }
    assertEquals(0, run("agent", "roles"))
    assertTrue(out.single().startsWith("no roles"), out.single())
  }

  @Test
  fun theGuideEndsWithTheUsersInstructionsForTheOrchestrator() {
    platform.reply = { Codec.success(GuideResult.serializer(), GuideResult("Review every change with codex.")) }
    assertEquals(0, run("agent-guide"))
    assertEquals(Methods.GUIDE, lastRequest().method)
    assertTrue(out.single().startsWith(AGENT_GUIDE), out.single())
    assertTrue(out.single().endsWith("roles/orchestrator.md):\n\nReview every change with codex."), out.single())
  }

  @Test
  fun theGuideNamesTheRoleItsInstructionsComeFrom() {
    platform.reply = { Codec.success(GuideResult.serializer(), GuideResult("Keep now.md short.", "project")) }
    assertEquals(0, run("agent-guide"))
    assertTrue(out.single().endsWith("roles/project.md):\n\nKeep now.md short."), out.single())
  }

  @Test
  fun theGuideIsPrintedEvenWhenNikolCannotBeReached() {
    platform.reachable = false
    assertEquals(0, run("agent-guide"))
    assertEquals(listOf(AGENT_GUIDE), out)
    assertTrue(err.isEmpty())
  }

  @Test
  fun startPrintsJsonWhenAsked() {
    platform.stdin = "x"
    platform.reply = { Codec.success(StartResult.serializer(), StartResult(7, 5)) }
    assertEquals(0, run("agent", "start", "--agent", "codex", "--dir", "/src", "--json", "-"))
    assertEquals(listOf("""{"run":7,"tab":5}"""), out)
  }

  @Test
  fun startRefusesAFolderThatDoesNotExist() {
    platform.stdin = "x"
    assertEquals(1, run("agent", "start", "--agent", "codex", "--dir", "/missing", "-"))
    assertTrue(platform.requests.isEmpty())
    assertTrue(err.single().contains("/missing"))
  }

  @Test
  fun startNeedsAPrompt() {
    assertEquals(2, run("agent", "start", "--agent", "codex", "--dir", "/src"))
  }

  @Test
  fun anEmptyPromptIsRefused() {
    platform.stdin = "  \n"
    assertEquals(1, run("agent", "start", "--agent", "codex", "--dir", "/src", "-"))
    assertTrue(platform.requests.isEmpty())
  }

  @Test
  fun waitPrintsTheResultAndExitsZero() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.RESULT, "All done.")) }
    assertEquals(0, run("agent", "wait", "7", "--timeout", "60"))
    assertEquals(WaitParams(listOf(7), 60), Codec.params(lastRequest(), WaitParams.serializer()))
    assertEquals(listOf("All done."), out)
  }

  @Test
  fun waitUsesNineMinutesByDefault() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.TIMEOUT)) }
    assertEquals(3, run("agent", "wait", "7"))
    assertEquals(WaitParams(listOf(7), 540), Codec.params(lastRequest(), WaitParams.serializer()))
  }

  @Test
  fun waitExitsWithTheOutcomesCodeAndSaysWhyOnStandardError() {
    for ((outcome, code) in listOf(WaitOutcome.ATTENTION to 4, WaitOutcome.NO_RESULT to 5, WaitOutcome.ENDED to 6, WaitOutcome.QUESTION to 7)) {
      platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(outcome)) }
      err.clear()
      assertEquals(code, run("agent", "wait", "7"))
      assertEquals(1, err.size)
    }
  }

  @Test
  fun waitSaysThatAWorkerWasInterruptedOrStoppedWithAnError() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.ATTENTION, run = 7, stops = listOf(RunStop(7, StopReason.INTERRUPTED)))) }
    assertEquals(4, run("agent", "wait", "7"))
    assertTrue("interrupted in its tab" in err.single(), err.single())
    err.clear()
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.NO_RESULT, run = 7, stops = listOf(RunStop(7, StopReason.ERROR, "rate limit")))) }
    assertEquals(5, run("agent", "wait", "7"))
    assertTrue("stopped with an error" in err.first(), err.first())
    assertEquals("nikol: the worker's error: rate limit", err.last())
    assertTrue(out.isEmpty())
  }

  @Test
  fun aTimedOutWaitDoesNotCallAnInterruptedRunWorking() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.TIMEOUT, stops = listOf(RunStop(7, StopReason.INTERRUPTED)))) }
    assertEquals(3, run("agent", "wait", "7"))
    assertTrue("run 7 is still stopped" in err.single(), err.single())
    err.clear()
    assertEquals(3, run("agent", "wait", "7", "8"))
    assertEquals("nikol: run 8 is still working; run nikol agent wait 8 again", err.first())
    assertEquals(2, err.size)
  }

  @Test
  fun anEndedRunStillPrintsAResultItLeft() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.ENDED, "Partial.")) }
    assertEquals(6, run("agent", "wait", "7"))
    assertEquals(listOf("Partial."), out)
  }

  @Test
  fun waitPrintsJsonWhenAsked() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.RESULT, "ok", run = 7, elapsed = listOf(RunElapsed(7, 750)))) }
    assertEquals(0, run("agent", "wait", "7", "--json"))
    assertEquals(listOf("""{"outcome":"RESULT","result":"ok","run":7,"elapsed":[{"run":7,"seconds":750}],"stops":[]}"""), out)
  }

  @Test
  fun waitTakesSeveralRunsInTheOrderGivenAndNamesTheOneReturned() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.RESULT, "Done.", run = 8)) }
    assertEquals(0, run("agent", "wait", "9", "8", "9", "--timeout", "60"))
    assertEquals(WaitParams(listOf(9, 8), 60), Codec.params(lastRequest(), WaitParams.serializer()))
    assertEquals(listOf("Done."), out)
    assertEquals(listOf("nikol: run 8"), err)
  }

  @Test
  fun waitForOneRunDoesNotNameIt() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.RESULT, "Done.", run = 7)) }
    assertEquals(0, run("agent", "wait", "7"))
    assertTrue(err.isEmpty())
  }

  @Test
  fun waitSaysHowLongTheRunTookOnStandardErrorAndKeepsTheReportAlone() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.RESULT, "Done.", run = 7, elapsed = listOf(RunElapsed(7, 750)))) }
    assertEquals(0, run("agent", "wait", "7"))
    assertEquals(listOf("Done."), out)
    assertEquals(listOf("nikol: run 7 finished in 12m 30s"), err)
  }

  @Test
  fun waitForSeveralRunsNamesTheRunFirstAndThenHowLongItTook() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.RESULT, "Done.", run = 8, elapsed = listOf(RunElapsed(9, 40), RunElapsed(8, 185)))) }
    assertEquals(0, run("agent", "wait", "9", "8"))
    assertEquals(listOf("nikol: run 8", "nikol: run 8 finished in 3m 05s"), err)
  }

  @Test
  fun aTimedOutWaitSaysHowLongTheRunHasWorked() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.TIMEOUT, elapsed = listOf(RunElapsed(7, 750)))) }
    assertEquals(3, run("agent", "wait", "7"))
    assertEquals(listOf("nikol: run 7 is still working after 12m 30s; run nikol agent wait 7 again"), err)
  }

  @Test
  fun aTimedOutWaitForSeveralRunsSaysHowLongEachHasWorked() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.TIMEOUT, elapsed = listOf(RunElapsed(7, 750), RunElapsed(8, 185)))) }
    assertEquals(3, run("agent", "wait", "7", "8", "9"))
    assertEquals(listOf("nikol: the runs are still working (run 7: 12m 30s, run 8: 3m 05s); run nikol agent wait 7 8 9 again"), err)
  }

  @Test
  fun aTimedOutWaitWithoutTimesReadsAsBefore() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.TIMEOUT)) }
    assertEquals(3, run("agent", "wait", "7"))
    assertEquals(3, run("agent", "wait", "7", "8"))
    assertEquals(listOf("nikol: run 7 is still working; run nikol agent wait 7 again", "nikol: the runs are still working; run nikol agent wait 7 8 again"), err)
  }

  @Test
  fun aDurationReadsInTheTwoLargestUnits() {
    assertEquals(listOf("0s", "45s", "1m 00s", "12m 30s", "59m 59s", "1h 00m", "1h 02m", "26h 05m"), listOf(0, 45, 60, 750, 3_599, 3_600, 3_779, 93_900).map(::duration))
  }

  @Test
  fun waitRefusesMoreRunsThanNikolTakes() {
    assertEquals(2, run("agent", "wait", *(1..17).map { it.toString() }.toTypedArray()))
    assertTrue(platform.requests.isEmpty())
  }

  @Test
  fun waitPrintsTheQuestionOfARunThatAsks() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.QUESTION, "String or number?", run = 7)) }
    assertEquals(7, run("agent", "wait", "7"))
    assertEquals(listOf("String or number?"), out)
    assertTrue(err.single().contains("nikol agent answer 7"))
  }

  @Test
  fun askSendsTheQuestionAndPrintsTheAnswer() {
    platform.reply = { Codec.success(AskResult.serializer(), AskResult(AskOutcome.ANSWER, "A string.")) }
    assertEquals(0, run("agent", "ask", "String or number?"))
    assertEquals(AskParams("String or number?", 100), Codec.params(lastRequest(), AskParams.serializer()))
    assertEquals(listOf("A string."), out)
  }

  @Test
  fun askTakesTheQuestionFromStandardInputAndATimeout() {
    platform.stdin = "From stdin."
    platform.reply = { Codec.success(AskResult.serializer(), AskResult(AskOutcome.TIMEOUT)) }
    assertEquals(3, run("agent", "ask", "-", "--timeout", "30"))
    assertEquals(AskParams("From stdin.", 30), Codec.params(lastRequest(), AskParams.serializer()))
    assertTrue(err.single().contains("run the same command again"))
  }

  @Test
  fun askSaysWhatToDoWhenTheCallerIsGone() {
    platform.reply = { Codec.success(AskResult.serializer(), AskResult(AskOutcome.GONE)) }
    assertEquals(6, run("agent", "ask", "String or number?"))
    assertTrue(err.single().contains("decide yourself"))
  }

  @Test
  fun answerTakesTheTextFromAnArgumentOrStandardInput() {
    assertEquals(0, run("agent", "answer", "7", "A string."))
    assertEquals(AnswerParams(7, "A string."), Codec.params(lastRequest(), AnswerParams.serializer()))
    platform.stdin = "From stdin."
    assertEquals(0, run("agent", "answer", "7", "-"))
    assertEquals(AnswerParams(7, "From stdin."), Codec.params(lastRequest(), AnswerParams.serializer()))
  }

  @Test
  fun sendTakesTheTextFromAnArgumentOrStandardInput() {
    assertEquals(0, run("agent", "send", "7", "Fix the tests."))
    assertEquals(SendParams(7, "Fix the tests."), Codec.params(lastRequest(), SendParams.serializer()))
    platform.stdin = "From stdin."
    assertEquals(0, run("agent", "send", "7", "-"))
    assertEquals(SendParams(7, "From stdin."), Codec.params(lastRequest(), SendParams.serializer()))
  }

  @Test
  fun sendRefusesTextSplitIntoSeveralArguments() {
    assertEquals(2, run("agent", "send", "7", "fix", "the", "tests"))
    assertTrue(platform.requests.isEmpty())
  }

  @Test
  fun closeSendsEveryRunOnce() {
    assertEquals(0, run("agent", "close", "7", "8", "7"))
    assertEquals(CloseParams(listOf(7, 8)), Codec.params(lastRequest(), CloseParams.serializer()))
    assertEquals(Methods.CLOSE, lastRequest().method)
  }

  @Test
  fun closeNeedsARunAndTakesAtMostTheWaitLimit() {
    assertEquals(2, run("agent", "close"))
    assertEquals(2, run("agent", "close", *(1..17).map { it.toString() }.toTypedArray()))
    assertEquals(2, run("agent", "close", "seven"))
    assertTrue(platform.requests.isEmpty())
  }

  @Test
  fun listPrintsOneLinePerRun() {
    platform.reply = { Codec.success(ListResult.serializer(), ListResult(listOf(RunSummary(7, "codex", 5, "working")))) }
    assertEquals(0, run("agent", "list"))
    assertEquals(listOf("run 7  codex  tab 5  working"), out)
  }

  @Test
  fun listShowsHowLongARunHasWorkedWhenNikolKnows() {
    platform.reply = { Codec.success(ListResult.serializer(), ListResult(listOf(RunSummary(7, "codex", 5, "working", 750), RunSummary(8, "claude", 6, "done")))) }
    assertEquals(0, run("agent", "list"))
    assertEquals(listOf("run 7  codex  tab 5  working  12m 30s", "run 8  claude  tab 6  done"), out)
  }

  @Test
  fun anErrorFromNikolIsPrintedAndExitsOne() {
    platform.reply = { Codec.failure(ErrorCodes.UNKNOWN_RUN, "no run 9") }
    assertEquals(1, run("agent", "wait", "9"))
    assertEquals(listOf("nikol: no run 9"), err)
  }

  @Test
  fun outsideANikolTabAnUnreachableNikolSaysSoAtOnce() {
    platform.reachable = false
    assertEquals(1, run("agent", "list"))
    assertTrue(err.single().contains("is Nikol running?"), err.single())
    assertTrue(platform.slept.isEmpty())
  }

  @Test
  fun inANikolTabACommandWaitsForNikolToOpenAgain() {
    platform.env["TERM_PROGRAM"] = "nikol"
    platform.reachable = false
    platform.onSleep = { if (platform.now >= 3_000) platform.reachable = true }
    platform.reply = { Codec.success(StartResult.serializer(), StartResult(3, 4)) }
    platform.stdin = "x"
    assertEquals(0, run("agent", "start", "--dir", "/src", "-"))
    assertEquals(1, platform.requests.size)
    assertTrue(err.single().contains("waiting"), err.toString())
  }

  @Test
  fun aWaitCutOffByAQuitIsSentAgainWithTheTimeLeft() {
    platform.env["TERM_PROGRAM"] = "nikol"
    platform.dropAfterSend = true
    platform.onSleep = {
      if (platform.now >= 10_000) {
        platform.dropAfterSend = false
        platform.reachable = true
      } else {
        platform.reachable = false
      }
    }
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.RESULT, "done", 3)) }
    assertEquals(0, run("agent", "wait", "3", "--timeout", "60"))
    val timeouts = platform.requests.map { Codec.params(Codec.decodeRequest(it), WaitParams.serializer()).timeoutSeconds }
    assertEquals(60, timeouts.first())
    assertEquals(50, timeouts.last())
  }

  @Test
  fun aSendCutOffByAQuitIsNotSentAgain() {
    platform.env["TERM_PROGRAM"] = "nikol"
    platform.dropAfterSend = true
    assertEquals(1, run("agent", "send", "3", "go on"))
    assertEquals(1, platform.requests.size)
  }

  @Test
  fun aWaitWhoseTimeRunsOutWhileNikolIsClosedEndsAsATimeout() {
    platform.env["TERM_PROGRAM"] = "nikol"
    platform.reachable = false
    assertEquals(WaitOutcome.TIMEOUT.exitCode, run("agent", "wait", "3", "--timeout", "5"))
    assertTrue(err.last().contains("again"), err.toString())
  }

  @Test
  fun aResponseThatCannotBeReadIsAnError() {
    platform.reply = { "not json" }
    assertEquals(1, run("agent", "list"))
    assertTrue(err.single().contains("could not read"), err.single())
  }

  @Test
  fun unknownCommandsAndBadRunIdsAreUsageErrors() {
    assertEquals(2, run("agent", "dance"))
    assertEquals(2, run("agent", "wait", "seven"))
    assertEquals(2, run())
  }

  @Test
  fun helpPrintsUsage() {
    assertEquals(0, run("--help"))
    assertTrue(out.single().contains("nikol agent wait"))
  }

  @Test
  fun versionPrintsTheCommandsVersionWithoutNikolRunning() {
    platform.reachable = false
    assertEquals(0, run("--version"))
    assertTrue(Regex("""nikol \d+\.\d+\.\d+""").matches(out.single()), out.single())
    assertEquals(emptyList(), err)
    assertEquals(emptyList(), platform.requests)
    assertEquals(0, run("--help"))
    assertTrue(out.last().contains("nikol --version"))
  }

  @Test
  fun lensLintReadsTheLensesFolderNikolReadsByDefault() {
    platform.lens("/Users/me/.config/nikol/lenses/inbox", """{"slot":"side"}""", main = false)
    assertEquals(1, run("lens", "lint"))
    assertEquals(listOf("/Users/me/.config/nikol/lenses/inbox/main.js: does not exist"), out)
  }

  @Test
  fun lensLintFollowsXdgConfigHome() {
    platform.env["XDG_CONFIG_HOME"] = "/Users/me/dotfiles"
    platform.lens("/Users/me/dotfiles/nikol/lenses/inbox", "{}")
    assertEquals(0, run("lens", "lint"))
    assertEquals(emptyList(), out)
  }

  @Test
  fun lensLintShowsPathsAsTheyWereGiven() {
    platform.lens("/Users/me/src/app/nikol/lenses/inbox", """{"slot":"left"}""")
    assertEquals(1, run("lens", "lint", "nikol/lenses/"))
    assertEquals(listOf("nikol/lenses/inbox/manifest.json: \"slot\" must be one of right, side, footer, sidebar, popup, header"), out)
  }

  @Test
  fun lensLintPrintsAWarningWithoutFailing() {
    platform.lens("/Users/me/src/app/lenses/repo", """{"permissions":{"exec":{"git":{"program":"git","args":"*"}}}}""")
    assertEquals(0, run("lens", "lint", "lenses"))
    assertEquals(
      listOf("lenses/repo/manifest.json: warning: the command \"git\" runs git with any arguments, which most programs can turn into running any command; list its arguments instead"),
      out,
    )
  }

  @Test
  fun lensLintEscapesWhatWouldActOnTheTerminal() {
    platform.lens("/Users/me/src/app/lenses/a", "{\"\\u001b]0;pwned\\u0007\u202e\":1}")
    assertEquals(1, run("lens", "lint", "lenses"))
    assertEquals(listOf("lenses/a/manifest.json: unknown field \"\\u001b]0;pwned\\u0007\\u202e\""), out)
  }

  @Test
  fun printableEscapesTagCharactersOutsideTheBasicPlane() {
    assertEquals("a\\u{e0041}b\uD83D\uDE00", printable("a\uDB40\uDC41b\uD83D\uDE00"))
  }

  @Test
  fun lensLintOfAFolderThatIsNotThereIsAnError() {
    assertEquals(1, run("lens", "lint", "nowhere"))
    assertEquals(listOf("nikol: no folder at nowhere"), err)
  }

  @Test
  fun lensLintTakesOneFolder() {
    assertEquals(2, run("lens", "lint", "a", "b"))
    assertEquals(2, run("lens", "lint", "--json"))
    assertEquals(2, run("lens", "lint", "--dir", "lenses"))
    assertEquals(2, run("lens", "dance"))
    assertEquals(2, run("lens"))
  }

  @Test
  fun settingsLintReadsTheConfigFolderNikolReadsByDefault() {
    platform.lensTexts["/Users/me/.config/nikol/settings.json"] = """{"fontsize":12}"""
    assertEquals(1, run("settings", "lint"))
    assertEquals(listOf("/Users/me/.config/nikol/settings.json: unknown key \"fontsize\""), out)
  }

  @Test
  fun settingsLintKnowsThePopupLensesInTheConfigFolder() {
    platform.lens("/Users/me/src/app/dotfiles/nikol/lenses/inbox", """{"slot":"popup"}""")
    platform.lens("/Users/me/src/app/dotfiles/nikol/lenses/off", """{"slot":"popup","enabled":false}""")
    val keys = listOf("inbox", "off").joinToString(",") { """{"key":"cmd+shift+${it.first()}","command":"lens.popup.toggle","args":{"id":"$it"}}""" }
    platform.lensTexts["/Users/me/src/app/dotfiles/nikol/settings.json"] = """{"keys":[$keys]}"""
    assertEquals(1, run("settings", "lint", "dotfiles/nikol"))
    assertEquals(listOf("dotfiles/nikol/settings.json: \"keys\": lens.popup.toggle names \"off\", but no enabled popup lens is in a folder of that name"), out)
  }

  @Test
  fun settingsLintKnowsNikolsOwnPopupsUnlessALensOfTheUsersTakesTheirPlace() {
    platform.lensTexts["/Users/me/src/app/dotfiles/nikol/settings.json"] = """{"keys":[{"key":"cmd+shift+p","command":"lens.popup.toggle","args":{"id":"projects"}}]}"""
    assertEquals(0, run("settings", "lint", "dotfiles/nikol"))
    platform.lens("/Users/me/src/app/dotfiles/nikol/lenses/projects", """{"slot":"popup","enabled":false}""")
    assertEquals(1, run("settings", "lint", "dotfiles/nikol"))
  }

  @Test
  fun settingsLintOfAFolderWithoutSettingsIsFine() {
    assertEquals(0, run("settings", "lint", "dotfiles"))
    assertEquals(emptyList(), out)
  }

  @Test
  fun settingsLintOfAFolderThatIsNotThereIsAnError() {
    assertEquals(1, run("settings", "lint", "/missing"))
    assertEquals(listOf("nikol: no folder at /missing"), err)
  }

  @Test
  fun settingsLintTakesOneFolder() {
    assertEquals(2, run("settings", "lint", "a", "b"))
    assertEquals(2, run("settings", "lint", "--json"))
    assertEquals(2, run("settings", "dance"))
  }

  @Test
  fun usageErrorsEscapeWhatWouldActOnTheTerminal() {
    assertEquals(2, run("settings", "\u001b[31mx"))
    assertEquals("nikol: unknown settings command '\\u001b[31mx'", err.first())
  }
}
