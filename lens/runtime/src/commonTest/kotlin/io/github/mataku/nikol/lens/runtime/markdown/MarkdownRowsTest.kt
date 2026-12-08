package io.github.mataku.nikol.lens.runtime.markdown

import io.github.mataku.nikol.lens.runtime.markdown.MarkdownRow.Code
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownRow.Heading
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownRow.Rule
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownRow.TableRow
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownRow.Text
import kotlin.test.Test
import kotlin.test.assertEquals

class MarkdownRowsTest {
  private fun spans(text: String) = listOf(MarkdownSpan(text))

  private fun rows(markdown: String) = markdownRows(markdownBlocks(markdown))

  @Test
  fun eachListItemIsARowWithItsMarker() {
    assertEquals(
      listOf(
        Text(spans("a"), RowGap.BLOCK, "•", indent = 1),
        Text(spans("b"), RowGap.ITEM, "◦", indent = 2),
        Text(spans("c"), RowGap.ITEM, "•", indent = 1),
        Text(spans("three"), RowGap.BLOCK, "3.", indent = 1),
        Text(spans("done"), RowGap.BLOCK, "☑", indent = 1),
      ),
      rows("- a\n  - b\n- c\n\n3. three\n\n- [x] done\n"),
    )
  }

  @Test
  fun aQuoteMarksTheDepthOfEachRow() {
    assertEquals(
      listOf(Text(spans("one"), RowGap.BLOCK, quotes = 1), Text(spans("two"), RowGap.BLOCK, quotes = 2)),
      rows("> one\n>\n> > two\n"),
    )
  }

  @Test
  fun aTableIsARowPerLineWithEveryColumn() {
    assertEquals(
      listOf(
        TableRow(listOf(spans("a"), spans("b")), header = true, RowGap.BLOCK),
        TableRow(listOf(spans("1"), emptyList()), header = false, RowGap.NONE),
      ),
      rows("| a | b |\n|---|---|\n| 1 |\n"),
    )
  }

  @Test
  fun longCodeIsSplitIntoRows() {
    val code = (1..CODE_LINES_PER_ROW + 1).joinToString("\n") { "line $it" }
    val split = rows("```sh\n$code\n```\n")
    assertEquals(2, split.size)
    assertEquals(Code("sh", code.lines().take(CODE_LINES_PER_ROW).joinToString("\n"), first = true, last = false, RowGap.BLOCK), split[0])
    assertEquals(Code(null, "line ${CODE_LINES_PER_ROW + 1}", first = false, last = true, RowGap.NONE), split[1])
  }

  @Test
  fun anItemThatStartsWithCodeGetsAMarkerRowFirst() {
    assertEquals(
      listOf(Text(emptyList(), RowGap.BLOCK, "•", indent = 1), Code(null, "x", first = true, last = true, RowGap.NONE, indent = 1)),
      rows("- ```\n  x\n  ```\n"),
    )
  }

  @Test
  fun headingsAndRulesKeepTheirGaps() {
    assertEquals(listOf(Heading(1, spans("T"), RowGap.BLOCK), Rule(RowGap.BLOCK), Text(spans("p"), RowGap.BLOCK)), rows("# T\n\n---\n\np\n"))
  }

  @Test
  fun aTableRowKeepsAtMostTheColumnBound() {
    val wide = "|" + " a |".repeat(MAX_TABLE_COLUMNS + 10)
    val table = rows("$wide\n|" + "---|".repeat(MAX_TABLE_COLUMNS + 10) + "\n")
    assertEquals(MAX_TABLE_COLUMNS, (table.single() as TableRow).cells.size)
  }
}
