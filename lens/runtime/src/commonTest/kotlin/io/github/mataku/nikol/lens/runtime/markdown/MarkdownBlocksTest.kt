package io.github.mataku.nikol.lens.runtime.markdown

import io.github.mataku.nikol.lens.runtime.markdown.MarkdownBlock.Code
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownBlock.Heading
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownBlock.ListBlock
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownBlock.Paragraph
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownBlock.Quote
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownBlock.Rule
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownBlock.Table
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration

class MarkdownBlocksTest {
  private fun text(vararg text: String) = Paragraph(text.map { MarkdownSpan(it) })

  @Test
  fun headingsOfBothKinds() {
    assertEquals(
      listOf(Heading(1, listOf(MarkdownSpan("Title"))), Heading(2, listOf(MarkdownSpan("Sub"))), Heading(3, listOf(MarkdownSpan("Third")))),
      markdownBlocks("# Title\n\nSub\n---\n\n### Third ###\n"),
    )
  }

  @Test
  fun aParagraphJoinsItsLinesWithASpaceAndKeepsHardBreaks() {
    assertEquals(listOf(text("one two\nthree")), markdownBlocks("one\n  two  \nthree\n"))
  }

  @Test
  fun inlineStyles() {
    assertEquals(
      listOf(
        Paragraph(
          listOf(
            MarkdownSpan("a "),
            MarkdownSpan("b", bold = true),
            MarkdownSpan(" "),
            MarkdownSpan("c", italic = true),
            MarkdownSpan(" "),
            MarkdownSpan("d", strike = true),
            MarkdownSpan(" "),
            MarkdownSpan("e `f`", code = true),
          ),
        ),
      ),
      markdownBlocks("a **b** *c* ~~d~~ `` e `f` ``"),
    )
  }

  @Test
  fun linksKeepWhereTheyLead() {
    assertEquals(
      listOf(
        Paragraph(
          listOf(
            MarkdownSpan("see "),
            MarkdownSpan("docs", link = "https://example.com/docs"),
            MarkdownSpan(", "),
            MarkdownSpan("ref", link = "https://example.com/ref"),
            MarkdownSpan(" and "),
            MarkdownSpan("https://example.com/auto", link = "https://example.com/auto"),
          ),
        ),
      ),
      markdownBlocks("see [docs](https://example.com/docs), [ref][r] and <https://example.com/auto>\n\n[r]: https://example.com/ref\n"),
    )
  }

  @Test
  fun anImageShowsOnlyItsAltText() {
    assertEquals(listOf(Paragraph(listOf(MarkdownSpan("[image: nikol]", dim = true)))), markdownBlocks("![nikol](docs/images/nikol.png)"))
  }

  @Test
  fun htmlIsShownAsWritten() {
    assertEquals(listOf(text("<div onclick=\"x()\">hi</div>")), markdownBlocks("<div onclick=\"x()\">hi</div>\n"))
    assertEquals(listOf(text("a <b>bold</b> word")), markdownBlocks("a <b>bold</b> word"))
  }

  @Test
  fun backslashEscapesDropTheBackslash() {
    assertEquals(listOf(text("*not emphasis*")), markdownBlocks("\\*not emphasis\\*"))
  }

  @Test
  fun codeBlocks() {
    assertEquals(listOf(Code("kotlin", "val a = 1\n\nval b = 2")), markdownBlocks("```kotlin\nval a = 1\n\nval b = 2\n```\n"))
    assertEquals(listOf(Code(null, "indented\n  more")), markdownBlocks("    indented\n      more\n"))
  }

  @Test
  fun listsWithTheirNumbersAndChecks() {
    assertEquals(
      listOf(
        ListBlock(3, listOf(MarkdownItem(null, listOf(text("three"))), MarkdownItem(null, listOf(text("four"))))),
        ListBlock(null, listOf(MarkdownItem(true, listOf(text("done"))), MarkdownItem(false, listOf(text("todo"))))),
      ),
      markdownBlocks("3. three\n4. four\n\n- [x] done\n- [ ] todo\n"),
    )
  }

  @Test
  fun nestedListsAndQuotes() {
    assertEquals(
      listOf(
        ListBlock(null, listOf(MarkdownItem(null, listOf(text("a"), ListBlock(null, listOf(MarkdownItem(null, listOf(text("b"))))))))),
        Quote(listOf(text("quoted"), Quote(listOf(text("deeper"))))),
      ),
      markdownBlocks("- a\n  - b\n\n> quoted\n>\n> > deeper\n"),
    )
  }

  @Test
  fun tables() {
    assertEquals(
      listOf(
        Table(
          header = listOf(listOf(MarkdownSpan("Name")), listOf(MarkdownSpan("Value"))),
          rows = listOf(listOf(listOf(MarkdownSpan("a")), listOf(MarkdownSpan("1", code = true)))),
        ),
      ),
      markdownBlocks("| Name | Value |\n|---|---:|\n| a | `1` |\n"),
    )
  }

  @Test
  fun aRule() {
    assertEquals(listOf(text("a"), Rule, text("b")), markdownBlocks("a\n\n---\n\nb\n"))
  }

  @Test
  fun invisibleFormattingIsRemoved() {
    assertEquals(listOf(text("abc")), markdownBlocks("a‮b​c"))
  }

  @Test
  fun deepNestingStopsAtTheLimitAndKeepsTheText() {
    val blocks = markdownBlocks(">".repeat(20_000) + " deep\n")
    var depth = 0
    var block: MarkdownBlock? = blocks.single()
    while (block is Quote) {
      depth++
      block = block.blocks.singleOrNull()
    }
    assertEquals(MAX_MARKDOWN_DEPTH, depth)
    assertTrue((block as Paragraph).spans.single().text.endsWith("deep"))
  }

  @Test
  fun deeplyNestedListsStopAtTheLimit() {
    val text = (0 until 300).joinToString("\n") { "  ".repeat(it) + "- $it" }
    var depth = 0
    var block: MarkdownBlock? = markdownBlocks(text, budget = Duration.INFINITE).single()
    while (block is ListBlock) {
      depth++
      val inner = block.items.single().blocks
      block = inner.filterIsInstance<ListBlock>().singleOrNull() ?: inner.lastOrNull()
    }
    assertEquals(MAX_MARKDOWN_DEPTH, depth)
    assertTrue((block as Paragraph).spans.single().text.trimEnd().endsWith("299"))
  }

  @Test
  fun runsOfInlineMarksAreRead() {
    for (mark in listOf("*", "_", "[", "](", "`", "~~", "<", "![", "\\")) {
      // Up to MAX_INLINE_CHARS, so that the runs go through the inline parse rather than being shown as they are.
      assertTrue(markdownBlocks(mark.repeat(MAX_INLINE_CHARS / mark.length)).isNotEmpty(), mark)
    }
  }

  @Test
  fun aParagraphLongerThanTheInlineLimitIsPlain() {
    val long = "**a** ".repeat(MAX_INLINE_CHARS / 6 + 1).trim()
    assertEquals(listOf(MarkdownSpan(long)), (markdownBlocks(long).single() as Paragraph).spans)
  }

  @Test
  fun aLongLineAndAWideTableAreRead() {
    assertEquals(1, markdownBlocks("a".repeat(512 * 1024)).size)
    val wide = (1..200).joinToString("|", "|", "|") { "c$it" } + "\n" + (1..200).joinToString("|", "|", "|") { "-" } + "\n"
    assertEquals(200, (markdownBlocks(wide).single() as Table).header.size)
  }

  @Test
  fun listMarkersOnOneLineAreBoundLikeQuotes() {
    assertEquals("- ".repeat(32) + "x", boundedNesting("- ".repeat(100) + "x"))
    assertEquals("1. ".repeat(32) + "x", boundedNesting("1. ".repeat(40) + "x"))
    assertEquals("- 2024 was a year", boundedNesting("- 2024 was a year"))
  }
}
