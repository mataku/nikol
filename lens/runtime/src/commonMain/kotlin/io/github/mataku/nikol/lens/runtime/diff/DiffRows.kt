package io.github.mataku.nikol.lens.runtime.diff

import io.github.mataku.nikol.lens.core.revealedText

/** The longest part of one line a diff shows; past it, the line says how much is left, so that one minified line does not take a whole screen of wrapped rows to lay out. */
const val MAX_DIFF_LINE = 4_096

private const val TAB_STOP = 4

enum class LineKind { CONTEXT, ADDED, REMOVED }

sealed interface DiffRow {
  /** The start of a file's changes; [note] says what kind of change it is when it is not an edit, such as `new file` or `renamed from a.txt`. */
  data class File(val path: String, val note: String?) : DiffRow

  /** A hunk's `@@ -a,b +c,d @@` and the function or heading git names after it. */
  data class Hunk(val header: String, val context: String) : DiffRow

  /** A line of a hunk with its number in the old file, the new one, or both. */
  data class Line(val kind: LineKind, val old: Int?, val new: Int?, val text: String) : DiffRow

  /** A line that is none of the above, such as `\ No newline at end of file`, shown as it is. */
  data class Note(val text: String) : DiffRow
}

/** The rows of a diff and how many digits its largest line number has, so that every row's numbers line up. */
data class DiffDocument(val rows: List<DiffRow>, val digits: Int)

private val HUNK = Regex("""^(@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@) ?(.*)$""")

/** The rows of [text], the output of `git diff`; [cut] says the text was cut, so that its last line may be partial. */
fun diffRows(text: String, cut: Boolean = false): DiffDocument {
  val lines = text.split('\n').let { if (text.endsWith('\n') || cut) it.dropLast(1) else it }
  return DiffReader().apply { lines.forEach(::read) }.finish()
}

private class DiffReader {
  private val rows = ArrayList<DiffRow>()
  private var largest = 0

  // The file whose header lines are being read, until its first hunk or the next file.
  private var file: FileHeader? = null
  private var old = 0
  private var new = 0
  private var oldLeft = 0
  private var newLeft = 0

  private class FileHeader(val fromDiffLine: String?) {
    var minus: String? = null
    var plus: String? = null
    var renamedTo: String? = null
    var note: String? = null
  }

  fun read(raw: String) {
    val line = raw.removeSuffix("\r")
    if (oldLeft > 0 || newLeft > 0) {
      readHunkLine(line)
      return
    }
    when {
      line.startsWith("diff ") -> {
        flushFile()
        file = FileHeader(samePath(line.removePrefix("diff --git ")))
      }
      line.startsWith("@@") -> startHunk(line)
      file != null && readFileHeader(file!!, line) -> Unit
      else -> rows += DiffRow.Note(content(line))
    }
  }

  private fun readFileHeader(header: FileHeader, line: String): Boolean {
    when {
      line.startsWith("--- ") -> header.minus = line.removePrefix("--- ").removePrefix("a/")
      line.startsWith("+++ ") -> header.plus = line.removePrefix("+++ ").removePrefix("b/")
      line.startsWith("new file mode") -> header.note = "new file"
      line.startsWith("deleted file mode") -> header.note = "deleted"
      line.startsWith("rename from ") -> header.note = "renamed from ${content(line.removePrefix("rename from "))}"
      line.startsWith("copy from ") -> header.note = "copied from ${content(line.removePrefix("copy from "))}"
      line.startsWith("rename to ") -> header.renamedTo = line.removePrefix("rename to ")
      line.startsWith("Binary files ") -> header.note = "binary"
      META.any(line::startsWith) -> Unit
      else -> return false
    }
    return true
  }

  private fun flushFile() {
    val header = file ?: return
    file = null
    val path = header.renamedTo ?: header.plus?.takeIf { it != "/dev/null" } ?: header.minus?.takeIf { it != "/dev/null" } ?: header.fromDiffLine ?: "?"
    rows += DiffRow.File(content(path), header.note)
  }

  private fun startHunk(line: String) {
    val match = HUNK.matchEntire(line)
    val numbers = match?.groupValues?.let { listOf(it[2], it[3].ifEmpty { "1" }, it[4], it[5].ifEmpty { "1" }) }?.map { it.toIntOrNull() }
    if (match == null || numbers == null || numbers.any { it == null }) {
      rows += DiffRow.Note(content(line))
      return
    }
    flushFile()
    val (oldStart, oldCount, newStart, newCount) = numbers.map { it!! }
    old = oldStart
    new = newStart
    oldLeft = oldCount
    newLeft = newCount
    largest = maxOf(largest, oldStart, newStart, oldStart + oldCount - 1, newStart + newCount - 1)
    rows += DiffRow.Hunk(match.groupValues[1], content(match.groupValues[6]))
  }

  private fun readHunkLine(line: String) {
    val sign = line.firstOrNull()
    val rest = if (line.isEmpty()) "" else line.substring(1)
    when (sign) {
      '+' -> {
        rows += DiffRow.Line(LineKind.ADDED, null, new++, content(rest))
        newLeft--
      }
      '-' -> {
        rows += DiffRow.Line(LineKind.REMOVED, old++, null, content(rest))
        oldLeft--
      }
      ' ', null -> {
        rows += DiffRow.Line(LineKind.CONTEXT, old++, new++, content(rest))
        oldLeft--
        newLeft--
      }
      '\\' -> rows += DiffRow.Note(content(line))
      else -> {
        oldLeft = 0
        newLeft = 0
        read(line)
      }
    }
  }

  fun finish(): DiffDocument {
    flushFile()
    return DiffDocument(rows, largest.toString().length)
  }

  // Cut after the markers and tabs are written out, which can make a line several times longer than git printed it.
  private fun content(text: String): String {
    val shown = expandTabs(revealedText(text))
    if (shown.length <= MAX_DIFF_LINE) return shown
    return shown.take(MAX_DIFF_LINE) + " … ${shown.length - MAX_DIFF_LINE} more characters"
  }

  private companion object {
    val META = listOf("index ", "old mode", "new mode", "similarity index", "dissimilarity index", "copy to ")
  }
}

// `a/x b/x` names the file only when both halves agree; a path with " b/" in it would make any other split a guess.
private fun samePath(rest: String): String? {
  if (!rest.startsWith("a/") || (rest.length - 5) % 2 != 0) return null
  val length = (rest.length - 5) / 2
  val first = rest.substring(2, 2 + length)
  return first.takeIf { rest.substring(2 + length) == " b/$first" }
}

private fun expandTabs(text: String): String {
  if ('\t' !in text) return text
  return buildString(text.length + 8) {
    for (char in text) {
      if (char == '\t') repeat(TAB_STOP - length % TAB_STOP) { append(' ') } else append(char)
    }
  }
}
