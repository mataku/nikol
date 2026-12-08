package io.github.mataku.nikol.cli

import io.github.mataku.nikol.lens.core.LensLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuickJsLensLoaderTest {
  // Two limits: the short one only where a test waits for the limit to pass, since under a full parallel build a lens that loads can take longer than 500 ms.
  private val loader = QuickJsLensLoader(LensLimits(loadMillis = 10_000), home = "/Users/me")
  private val impatient = QuickJsLensLoader(LensLimits(loadMillis = 500), home = "/Users/me")

  private fun problem(source: String, modules: Map<String, String> = emptyMap()) = loader.problem(source) { modules[it] }

  @Test
  fun aLensThatRegistersHasNoProblem() {
    assertNull(problem("nikol.register({ render: () => nikol.ui.text('hi') });"))
  }

  @Test
  fun theNikolModuleAndImportsBesideTheMainFileLoad() {
    val main = """
      import { register, ui } from "nikol";
      import { greeting } from "./lib/greeting.js";
      register({ render: () => ui.text(greeting) });
    """
    assertNull(problem(main, mapOf("lib/greeting.js" to "export const greeting = 'hi';")))
  }

  @Test
  fun theHomeFolderIsKnownWhileTheLensLoads() {
    assertNull(problem("if (!nikol.home.startsWith('/Users/me')) throw new Error(String(nikol.home)); nikol.register({});"))
  }

  @Test
  fun aLensThatNeverRegistersIsReported() {
    assertEquals("loads but does not call nikol.register", problem("const x = 1;"))
  }

  @Test
  fun aSyntaxErrorIsReportedWithItsMessage() {
    val problem = problem("nikol.register({ render: () => ( });")!!
    assertTrue(problem.startsWith("does not load: SyntaxError"), problem)
  }

  @Test
  fun aMissingImportOrOneOutsideTheFolderIsReported() {
    assertEquals("does not load: could not load module 'missing.js'", problem("import './missing.js'; nikol.register({});"))
    val outside = problem("import '../secret.js'; nikol.register({});")!!
    assertTrue(outside.startsWith("does not load") && "secret.js" in outside, outside)
  }

  @Test
  fun anImportOfDataInsteadOfJavaScriptIsReported() {
    for (type in listOf("json", "text", "bytes")) {
      val problem = problem("""import data from "./data.txt" with { type: "$type" }; nikol.register({});""", mapOf("data.txt" to "{}"))
      assertTrue(problem != null && problem.startsWith("does not load") && "data.txt" in problem, "$type: $problem")
    }
  }

  @Test
  fun hostFunctionsDoNothingAtLoad() {
    assertNull(problem("nikol.exec('rm', ['-rf', '/tmp/x']); if (nikol.readTextFile('~/.ssh/id_rsa') !== null) throw 1; nikol.register({});"))
  }

  @Test
  fun theEngineHasNoWayToTheNetworkOrTheSystem() {
    val globals = listOf("fetch", "XMLHttpRequest", "WebSocket", "require", "process", "std", "os", "Deno", "Bun")
    assertNull(problem(globals.joinToString("") { "if (typeof $it !== 'undefined') throw new Error('$it');" } + "nikol.register({});"))
    for (name in listOf("https://example.com/x.js", "std", "os", "/etc/hosts", "node:http")) {
      assertTrue(problem("import '$name'; nikol.register({});")!!.startsWith("does not load"), name)
    }
  }

  @Test
  fun aLensThatReplacesTheRegisteredCheckDoesNotCrashTheCommand() {
    assertEquals("loads but does not call nikol.register", problem("nikol.register({}); nikol.__registered = () => undefined;"))
    assertEquals("loads but does not call nikol.register", problem("nikol.register({}); nikol.__registered = () => 'yes';"))
  }

  @Test
  fun aHugeErrorIsCutBeforeItIsWorkedOn() {
    // Five times MAX_MESSAGE_CHARS (2,000).
    val problem = problem("throw ' a'.repeat(5000);")!!
    assertTrue(problem.length < 4096, problem.length.toString())
  }

  @Test
  fun anEndlessLoopAtLoadIsStopped() {
    assertEquals("took longer than 500 ms to load, so Nikol would stop it", impatient.problem("while (true) {}") { null })
  }

  @Test
  fun aTopLevelAwaitThatNeverSettlesIsStopped() {
    assertEquals("took longer than 500 ms to load, so Nikol would stop it", impatient.problem("await new Promise(() => {}); nikol.register({});") { null })
  }

  @Test
  fun deepRecursionAtLoadFailsWithoutEndingTheCommand() {
    val problem = problem("const deeper = (n) => deeper(n + 1) + 1; deeper(0);")!!
    assertTrue(problem.startsWith("does not load"), problem)
  }

  @Test
  fun aThrowAtTheTopLevelIsReported() {
    val problem = problem("throw new Error('boom');")!!
    assertTrue(problem.startsWith("does not load") && "boom" in problem, problem)
  }
}
