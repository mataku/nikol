package io.github.mataku.nikol.app.bench

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BenchCheckTest {
  private fun catRuns(ascii: Double, size: String = BENCH_SIZE) =
    listOf("size $size") + (1..3).flatMap { listOf("ascii $it $ascii", "japanese $it 0.2", "sgr $it 0.3") } + "size-after $size"

  @Test
  fun catTimesUnderTheirLimitsPass() {
    val report = checkBench(mapOf("run" to catRuns(0.4)))
    assertEquals(emptyList(), report.problems)
    assertEquals("cat ascii: median 0.400 s of 3 runs, limit 0.48 s: ok", report.lines.first())
  }

  @Test
  fun theMedianDecidesSoThatOneSlowRunDoesNot() {
    val lines = listOf("size $BENCH_SIZE", "ascii 1 0.4", "ascii 2 9.0", "ascii 3 0.4", "japanese 1 0.2", "sgr 1 0.3")
    assertEquals(emptyList(), checkBench(mapOf("run" to lines)).problems)
  }

  @Test
  fun aCatOverItsLimitFails() {
    assertEquals(listOf("cat ascii: 0.600 s > 0.48 s"), checkBench(mapOf("run" to catRuns(0.6))).problems)
  }

  @Test
  fun aRunAtAnotherSizeOrWithoutAKindFails() {
    val problems = checkBench(mapOf("run" to listOf("size 24 80", "ascii 1 0.1"))).problems
    assertEquals(listOf("measured at [24 80], not 40 122 (rows cols): the limits hold only at 122x40", "japanese: no runs", "sgr: no runs"), problems)
  }

  @Test
  fun keyTimesAreReadFromAProbeResult() {
    val report = checkBench(mapOf("probe" to listOf("key to drawn n=120 p50=2.10ms p95=6.40ms")))
    assertEquals(listOf("key to drawn p95: 6.40 ms > 5.0 ms"), report.problems)
    assertEquals("key to drawn p50: 2.10 ms, limit 3.0 ms: ok", report.lines.first())
  }

  @Test
  fun aProbeWithoutKeysOrAFileOfNeitherKindFails() {
    assertEquals(listOf("key to drawn: no keys were measured"), checkBench(mapOf("probe" to listOf("key to drawn n=0"))).problems)
    assertTrue(checkBench(mapOf("notes.txt" to listOf("hello"))).problems.single().startsWith("notes.txt: neither"))
  }
}
