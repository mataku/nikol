package io.github.mataku.nikol.app.bench

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.outputStream
import kotlin.random.Random

private val WORDS = "the quick brown fox jumps over lazy dog while error warning info request response 200 404 /usr/local/bin main thread".split(" ")
private const val JAPANESE = "日本語の文章を端末に大量に出力して表示速度を測定するための漢字とひらがなとカタカナの混ざった行です"
private const val LINES_PER_WRITE = 2_000

/** The sizes in bytes of the files scripts/bench/run.sh cats, by name. */
val BENCH_SIZES = mapOf("ascii" to (100L shl 20), "japanese" to (50L shl 20), "sgr" to (50L shl 20))

private fun Random.word() = WORDS[nextInt(WORDS.size)]

private fun asciiLine(random: Random) = List(random.nextInt(4, 21)) { random.word() }.joinToString(" ") + "\n"

private fun japaneseLine(random: Random): String {
  val start = random.nextInt(0, 11)
  return JAPANESE.substring(start, random.nextInt(20, JAPANESE.length + 1)) + "\n"
}

private fun colorLine(random: Random) = (1..10).joinToString("") { "\u001b[38;5;${random.nextInt(16, 232)}m${random.word()}\u001b[0m " } + "\n"

private val LINES: Map<String, (Random) -> String> = mapOf("ascii" to ::asciiLine, "japanese" to ::japaneseLine, "sgr" to ::colorLine)

/** Writes each file of [sizes] into [directory], of lines of its kind, until it holds at least its size; the same files every time. */
fun writeBenchFiles(directory: Path, sizes: Map<String, Long> = BENCH_SIZES) {
  Files.createDirectories(directory)
  val random = Random(1)
  for ((name, size) in sizes) {
    val line = LINES.getValue(name)
    directory.resolve("$name.txt").outputStream().buffered().use { out ->
      var written = 0L
      while (written < size) {
        val bytes = buildString { repeat(LINES_PER_WRITE) { append(line(random)) } }.toByteArray()
        out.write(bytes)
        written += bytes.size
      }
    }
  }
}

fun main(args: Array<String>) {
  require(args.size == 1) { "usage: writeBenchFiles <directory>" }
  writeBenchFiles(Path.of(args[0]))
}
