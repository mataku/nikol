package io.github.mataku.nikol.lens.runtime.diff

import kotlin.test.Test
import kotlin.test.assertEquals

class DiffRowsTest {
  private fun added(new: Int, text: String) = DiffRow.Line(LineKind.ADDED, null, new, text)

  private fun removed(old: Int, text: String) = DiffRow.Line(LineKind.REMOVED, old, null, text)

  private fun context(old: Int, new: Int, text: String) = DiffRow.Line(LineKind.CONTEXT, old, new, text)

  @Test
  fun aChangedFileShowsItsPathTheHunkAndNumberedLines() {
    val text = """
      diff --git a/src/main.go b/src/main.go
      index 1111111..2222222 100644
      --- a/src/main.go
      +++ b/src/main.go
      @@ -10,3 +10,3 @@ func main() {
       a
      -b
      +B
       c
    """.trimIndent()
    assertEquals(
      listOf(
        DiffRow.File("src/main.go", null),
        DiffRow.Hunk("@@ -10,3 +10,3 @@", "func main() {"),
        context(10, 10, "a"),
        removed(11, "b"),
        added(11, "B"),
        context(12, 12, "c"),
      ),
      diffRows(text).rows,
    )
  }

  @Test
  fun theWidestLineNumberSetsTheGutter() {
    assertEquals(4, diffRows("@@ -998,2 +1000,2 @@\n a\n b\n").digits)
    assertEquals(1, diffRows("").digits)
  }

  @Test
  fun aNewDeletedRenamedOrBinaryFileSaysSo() {
    val text = """
      diff --git a/new.txt b/new.txt
      new file mode 100644
      index 0000000..1111111
      --- /dev/null
      +++ b/new.txt
      @@ -0,0 +1 @@
      +x
      diff --git a/gone.txt b/gone.txt
      deleted file mode 100644
      --- a/gone.txt
      +++ /dev/null
      @@ -1 +0,0 @@
      -y
      diff --git a/old.txt b/moved.txt
      similarity index 100%
      rename from old.txt
      rename to moved.txt
      diff --git a/logo.png b/logo.png
      Binary files a/logo.png and b/logo.png differ
    """.trimIndent()
    assertEquals(
      listOf(
        DiffRow.File("new.txt", "new file"),
        DiffRow.Hunk("@@ -0,0 +1 @@", ""),
        added(1, "x"),
        DiffRow.File("gone.txt", "deleted"),
        DiffRow.Hunk("@@ -1 +0,0 @@", ""),
        removed(1, "y"),
        DiffRow.File("moved.txt", "renamed from old.txt"),
        DiffRow.File("logo.png", "binary"),
      ),
      diffRows(text).rows,
    )
  }

  @Test
  fun linesThatLookLikeHeadersInsideAHunkAreItsContent() {
    val text = "@@ -1,2 +1,2 @@\n--- a/x\n+++ b/x\n"
    assertEquals(listOf(DiffRow.Hunk("@@ -1,2 +1,2 @@", ""), removed(1, "-- a/x"), added(1, "++ b/x")), diffRows(text).rows)
  }

  @Test
  fun noNewlineAtEndAndUnknownLinesShowAsNotes() {
    val text = "@@ -1 +1 @@\n-a\n\\ No newline at end of file\n+a\nwhatever this is\n"
    assertEquals(
      listOf(DiffRow.Hunk("@@ -1 +1 @@", ""), removed(1, "a"), DiffRow.Note("\\ No newline at end of file"), added(1, "a"), DiffRow.Note("whatever this is")),
      diffRows(text).rows,
    )
  }

  @Test
  fun anEmptyLineInAHunkIsAnEmptyContextLine() {
    assertEquals(listOf(DiffRow.Hunk("@@ -1,2 +1,2 @@", ""), context(1, 1, ""), context(2, 2, "a")), diffRows("@@ -1,2 +1,2 @@\n\n a\n").rows)
  }

  @Test
  fun aHunkHeaderWithNumbersTooLargeIsANote() {
    assertEquals(listOf(DiffRow.Note("@@ -99999999999,1 +1 @@"), DiffRow.Note(" a")), diffRows("@@ -99999999999,1 +1 @@\n a\n").rows)
  }

  @Test
  fun tabsExpandToStopsOfFourAndCarriageReturnsAtTheEndGo() {
    assertEquals(listOf(DiffRow.Hunk("@@ -0,0 +1 @@", ""), added(1, "    a   b")), diffRows("@@ -0,0 +1 @@\n+\ta\tb\r\n").rows)
  }

  @Test
  fun hiddenCharactersShowAsTheirCodePoints() {
    val line = diffRows("@@ -0,0 +1 @@\n+if ‮admin\u001B\n").rows[1] as DiffRow.Line
    assertEquals("if ⟨U+202E⟩admin⟨U+001B⟩", line.text)
  }

  @Test
  fun aVeryLongLineIsShortenedAndSaysHowMuchIsLeft() {
    val line = diffRows("@@ -0,0 +1 @@\n+${"x".repeat(MAX_DIFF_LINE + 10)}\n").rows[1] as DiffRow.Line
    assertEquals("x".repeat(MAX_DIFF_LINE) + " … 10 more characters", line.text)
  }

  @Test
  fun aRenamedFilesOldNameShowsItsHiddenCharactersToo() {
    val text = "diff --git a/a b/b\nsimilarity index 100%\nrename from evil‮txt.exe\nrename to b\n"
    assertEquals(listOf(DiffRow.File("b", "renamed from evil⟨U+202E⟩txt.exe")), diffRows(text).rows)
  }

  @Test
  fun aLineOfControlCharactersIsCutAfterTheyAreWrittenOut() {
    val line = diffRows("@@ -0,0 +1 @@\n+${"\u0001".repeat(MAX_DIFF_LINE)}\n").rows[1] as DiffRow.Line
    assertEquals(MAX_DIFF_LINE, line.text.substringBefore(" … ").length)
    assertEquals(" … ${MAX_DIFF_LINE * 8 - MAX_DIFF_LINE} more characters", line.text.substring(MAX_DIFF_LINE))
  }

  @Test
  fun aCutDiffLosesItsLastPartialLine() {
    assertEquals(listOf(DiffRow.Hunk("@@ -0,0 +1,2 @@", ""), added(1, "a")), diffRows("@@ -0,0 +1,2 @@\n+a\n+b", cut = true).rows)
  }
}
