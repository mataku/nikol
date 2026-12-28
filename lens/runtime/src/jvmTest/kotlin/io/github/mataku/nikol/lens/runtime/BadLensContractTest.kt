package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * A badly written lens must come back as an error and never take nikol down with it.
 * Each case is followed by a call to a healthy engine, which a crashed JVM could not answer.
 */
abstract class BadLensContractTest {
  protected abstract fun newEngine(host: LensHost, limits: LensLimits): LensEngine

  private val host = object : LensHost {
    override fun readTextFile(path: String): String? = null

    override fun listFolder(path: String): String? = null

    override fun watchFolder(path: String) {}

    override fun timerAfter(millis: Long, id: String) {}

    override fun run(name: String, argsJson: String) {}
  }
  private val engines = mutableListOf<LensEngine>()

  private fun engine(limits: LensLimits = LensLimits(loadMillis = 1_000, callMillis = 500, memoryBytes = 8L * 1024 * 1024)) =
    newEngine(host, limits).also { engines += it }

  @AfterTest
  open fun closeEngines() {
    engines.forEach { it.close() }
  }

  // The load keeps its own limit, since the engine creates its runtime under it.
  private val untilTheCallLimit = LensLimits(loadMillis = 1_000, callMillis = 100, memoryBytes = 8L * 1024 * 1024)

  private fun rendering(body: String, limits: LensLimits? = null): LensResult {
    val engine = limits?.let(::engine) ?: engine()
    assertIs<LensResult.Reply>(engine.load("nikol.register({ render() { $body } });"))
    return engine.dispatch("""{"state":{}}""")
  }

  // For a lens that must answer: the short limits above stop a bad lens soon, and a loaded machine can take longer than them for a good one.
  private val roomy = LensLimits(loadMillis = 10_000, callMillis = 10_000, memoryBytes = 8L * 1024 * 1024)

  private fun assertNikolStillRuns() {
    val engine = engine(roomy)
    assertIs<LensResult.Reply>(engine.load("""nikol.register({ render() { return nikol.ui.text("ok"); } });"""))
    assertEquals("""{"tree":{"type":"text","text":"ok"}}""", (engine.dispatch("""{"state":{}}""") as LensResult.Reply).json)
  }

  private fun assertFails(result: LensResult) {
    assertIs<LensResult.Failed>(result, (result as? LensResult.Reply)?.json)
    assertNikolStillRuns()
  }

  @Test
  fun endlessLoop() = assertFails(rendering("while (true) {}", untilTheCallLimit))

  @Test
  fun endlessAllocation() = assertFails(rendering("const all = []; while (true) all.push(new Array(100000).fill(7));"))

  @Test
  fun endlessRecursion() = assertFails(rendering("const deeper = (n) => deeper(n + 1) + 1; return deeper(0);"))

  @Test
  fun recursionThroughAccessors() = assertFails(rendering("const o = { get x() { return this.x; } }; return o.x;"))

  @Test
  fun deeplyNestedJson() = assertFails(rendering("""JSON.parse("[".repeat(1000000)); return null;"""))

  @Test
  fun deeplyNestedJsonOut() = assertFails(rendering("let a = []; for (let i = 0; i < 1000000; i++) a = [a]; return nikol.ui.text(JSON.stringify(a));"))

  @Test
  fun catastrophicRegex() = assertFails(rendering("""/(a+)+$/.test("a".repeat(40) + "b"); return null;""", untilTheCallLimit))

  @Test
  fun hugeString() = assertFails(rendering("""const s = "x".repeat(2 ** 27); return nikol.ui.text(s);"""))

  @Test
  fun aTreeTooDeepForNikol() {
    // Deep enough that the bootstrap's JSON.stringify of the reply goes 20,000 levels down, and small enough to build under the memory limit, which deeplyNestedJsonOut's million levels reach first.
    val result = rendering("let t = nikol.ui.text('x'); for (let i = 0; i < 20000; i++) t = nikol.ui.column([t]); return t;")
    // The engine may answer; the reply must then be refused when nikol reads it, without a crash either way.
    if (result is LensResult.Reply) assertIs<LensTree.Invalid>(lensTree(result.json)) else assertIs<LensResult.Failed>(result)
    assertNikolStillRuns()
  }

  @Test
  fun hostFunctionsCalledWithOddValues() {
    val result = rendering(
      """
      const host = globalThis.nikol_host;
      const odd = [undefined, null, 1, {}, [], () => 1, Symbol("s"), 10n, "x".repeat(10000)];
      for (const name of Object.keys(host)) {
        for (const value of odd) {
          try { host[name](value, value, value); } catch (e) {}
          try { host[name](); } catch (e) {}
        }
      }
      return nikol.ui.text("survived");
      """,
      roomy,
    )
    assertEquals("""{"tree":{"type":"text","text":"survived"}}""", assertIs<LensResult.Reply>(result).json)
  }

  @Test
  fun throwingValuesThatAreNotErrors() {
    for (thrown in listOf("undefined", "null", "42", "{}", "Symbol('s')", "new Proxy({}, { get() { throw 1; } })")) {
      val result = rendering("throw $thrown;")
      assertIs<LensResult.Failed>(result, thrown)
    }
    assertNikolStillRuns()
  }

  // quickjs-kt reports a rejection nobody handled as an error of the call, which is what a lens author should see.
  @Test
  fun anUnhandledRejectionIsAnErrorOfTheCall() {
    val failed = assertIs<LensResult.Failed>(rendering("Promise.reject(new Error('late')); return null;"))
    assertTrue("late" in failed.message, failed.message)
    assertTrue(!failed.stopped)
    assertNikolStillRuns()
  }

  @Test
  fun anEndlessLoopInTheLensOwnCodeAtLoad() {
    val failed = assertIs<LensResult.Failed>(engine().load("while (true) {}"))
    assertTrue(failed.stopped)
    assertNikolStillRuns()
  }
}
