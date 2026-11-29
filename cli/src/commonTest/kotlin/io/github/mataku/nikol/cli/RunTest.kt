package io.github.mataku.nikol.cli

import io.github.mataku.nikol.protocol.AGENT_GUIDE
import io.github.mataku.nikol.protocol.Codec
import io.github.mataku.nikol.protocol.ErrorCodes
import io.github.mataku.nikol.protocol.GuideResult
import io.github.mataku.nikol.protocol.ListResult
import io.github.mataku.nikol.protocol.Methods
import io.github.mataku.nikol.protocol.RoleSummary
import io.github.mataku.nikol.protocol.RolesResult
import io.github.mataku.nikol.protocol.RunSummary
import io.github.mataku.nikol.protocol.SendParams
import io.github.mataku.nikol.protocol.StartParams
import io.github.mataku.nikol.protocol.StartResult
import io.github.mataku.nikol.protocol.WaitOutcome
import io.github.mataku.nikol.protocol.WaitParams
import io.github.mataku.nikol.protocol.WaitResult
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

    override fun cwd() = "/Users/me/src/app"

    override fun home() = "/Users/me"

    override fun realpath(path: String): String? = path.takeIf { it.startsWith("/") && it != "/missing" }

    override fun readFile(path: String): String? = files[path]

    override fun readStdin(): String? = stdin

    override fun request(line: String): String {
      if (!reachable) throw TransportException("connect: Connection refused")
      requests += line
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
    assertEquals(WaitParams(7, 60), Codec.params(lastRequest(), WaitParams.serializer()))
    assertEquals(listOf("All done."), out)
  }

  @Test
  fun waitUsesNineMinutesByDefault() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.TIMEOUT)) }
    assertEquals(3, run("agent", "wait", "7"))
    assertEquals(WaitParams(7, 540), Codec.params(lastRequest(), WaitParams.serializer()))
  }

  @Test
  fun waitExitsWithTheOutcomesCodeAndSaysWhyOnStandardError() {
    for ((outcome, code) in listOf(WaitOutcome.ATTENTION to 4, WaitOutcome.NO_RESULT to 5, WaitOutcome.ENDED to 6)) {
      platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(outcome)) }
      err.clear()
      assertEquals(code, run("agent", "wait", "7"))
      assertEquals(1, err.size)
    }
  }

  @Test
  fun anEndedRunStillPrintsAResultItLeft() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.ENDED, "Partial.")) }
    assertEquals(6, run("agent", "wait", "7"))
    assertEquals(listOf("Partial."), out)
  }

  @Test
  fun waitPrintsJsonWhenAsked() {
    platform.reply = { Codec.success(WaitResult.serializer(), WaitResult(WaitOutcome.RESULT, "ok")) }
    assertEquals(0, run("agent", "wait", "7", "--json"))
    assertEquals(listOf("""{"outcome":"RESULT","result":"ok"}"""), out)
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
  fun listPrintsOneLinePerRun() {
    platform.reply = { Codec.success(ListResult.serializer(), ListResult(listOf(RunSummary(7, "codex", 5, "working")))) }
    assertEquals(0, run("agent", "list"))
    assertEquals(listOf("run 7  codex  tab 5  working"), out)
  }

  @Test
  fun anErrorFromNikolIsPrintedAndExitsOne() {
    platform.reply = { Codec.failure(ErrorCodes.UNKNOWN_RUN, "no run 9") }
    assertEquals(1, run("agent", "wait", "9"))
    assertEquals(listOf("nikol: no run 9"), err)
  }

  @Test
  fun anUnreachableNikolSaysSo() {
    platform.reachable = false
    assertEquals(1, run("agent", "list"))
    assertTrue(err.single().contains("is nikol running?"), err.single())
  }

  @Test
  fun aResponseThatCannotBeReadIsAnError() {
    platform.reply = { "not json" }
    assertEquals(1, run("agent", "list"))
    assertTrue(err.single().contains("could not read"), err.single())
  }

  @Test
  fun agentGuideNeedsNoNikol() {
    platform.reachable = false
    assertEquals(0, run("agent-guide"))
    assertTrue(out.single().contains("nikol agent start"))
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
}
