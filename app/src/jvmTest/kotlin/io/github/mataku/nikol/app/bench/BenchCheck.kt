package io.github.mataku.nikol.app.bench

import java.nio.file.Path
import kotlin.io.path.readLines
import kotlin.system.exitProcess

/** Seconds for one cat of each generated file, at [BENCH_SIZES]. */
val CAT_LIMITS = mapOf("ascii" to 0.48, "japanese" to 0.25, "sgr" to 0.37)

/** rows cols, as stty size prints them. */
const val BENCH_SIZE = "40 122"

/** Milliseconds from a key to the frame that shows it. */
val KEY_LIMITS = mapOf("p50" to 3.0, "p95" to 5.0)

/** What [checkBench] says of each measure, and the problems that fail it. */
class BenchReport(val lines: List<String>, val problems: List<String>)

private fun median(values: List<Double>): Double = values.sorted().let { if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

private fun checkCat(lines: List<String>, said: MutableList<String>, problems: MutableList<String>) {
  val sizes = lines.filter { it.startsWith("size ") || it.startsWith("size-after ") }.map { it.substringAfter(' ') }
  if (sizes.any { it != BENCH_SIZE }) problems += "measured at $sizes, not $BENCH_SIZE (rows cols): the limits hold only at 122x40"
  val times = lines.map { it.split(Regex("\\s+")) }.filter { it.size == 3 && it[0] in CAT_LIMITS }.groupBy({ it[0] }, { it[2].toDouble() })
  for ((name, limit) in CAT_LIMITS) {
    val runs = times[name]
    if (runs == null) {
      problems += "$name: no runs"
      continue
    }
    // The median, so that one run slowed by something else on the machine does not decide.
    val middle = median(runs)
    said += "cat $name: median ${"%.3f".format(middle)} s of ${runs.size} runs, limit $limit s: ${if (middle <= limit) "ok" else "OVER"}"
    if (middle > limit) problems += "cat $name: ${"%.3f".format(middle)} s > $limit s"
  }
}

private fun checkProbe(lines: List<String>, said: MutableList<String>, problems: MutableList<String>) {
  val line = lines.firstOrNull { it.startsWith("key to drawn ") }
  if (line == null || "n=0" in line) {
    problems += "key to drawn: no keys were measured"
    return
  }
  for ((key, limit) in KEY_LIMITS) {
    val value = Regex("\\b$key=([0-9.]+)ms").find(line)?.groupValues?.get(1)?.toDouble()
    if (value == null) {
      problems += "key to drawn: no $key"
      continue
    }
    said += "key to drawn $key: ${"%.2f".format(value)} ms, limit $limit ms: ${if (value <= limit) "ok" else "OVER"}"
    if (value > limit) problems += "key to drawn $key: ${"%.2f".format(value)} ms > $limit ms"
  }
}

/** Checks result files, by name, against the limits above; a file is what scripts/bench/run.sh writes or what NIKOL_PROBE names, told apart by its lines. */
fun checkBench(results: Map<String, List<String>>): BenchReport {
  val said = mutableListOf<String>()
  val problems = mutableListOf<String>()
  for ((name, lines) in results) {
    when {
      lines.any { it.startsWith("key to drawn ") } -> checkProbe(lines, said, problems)
      lines.any { it.startsWith("size ") } -> checkCat(lines, said, problems)
      else -> problems += "$name: neither a run.sh result nor a NIKOL_PROBE result"
    }
  }
  return BenchReport(said, problems)
}

fun main(args: Array<String>) {
  if (args.isEmpty()) {
    System.err.println("usage: checkBench <result file>...")
    exitProcess(2)
  }
  val report = checkBench(args.associateWith { Path.of(it).readLines() })
  report.lines.forEach(::println)
  report.problems.forEach { System.err.println("FAIL $it") }
  exitProcess(if (report.problems.isEmpty()) 0 else 1)
}
