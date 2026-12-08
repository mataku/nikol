package io.github.mataku.nikol.lens.runtime.markdown

/** The space above a row: a new block, the next item of a list, or none inside a table or a code block. */
enum class RowGap { BLOCK, ITEM, NONE }

/**
 * One row of a document as the view lists it. A list item, a table row and a run of code lines are rows of their own,
 * so that a list of thousands of items is drawn only where it is on screen rather than all at once.
 * [indent] is the depth of lists the row sits in and [quotes] the depth of quotes.
 */
sealed interface MarkdownRow {
  val gap: RowGap
  val indent: Int
  val quotes: Int

  data class Heading(val level: Int, val spans: List<MarkdownSpan>, override val gap: RowGap, override val indent: Int = 0, override val quotes: Int = 0) : MarkdownRow

  /** [marker] is the bullet, number or check box of the list item the row starts. */
  data class Text(val spans: List<MarkdownSpan>, override val gap: RowGap, val marker: String? = null, override val indent: Int = 0, override val quotes: Int = 0) : MarkdownRow

  /** Up to [CODE_LINES_PER_ROW] lines of a code block; [first] carries the language and [last] closes the box. */
  data class Code(
    val language: String?,
    val text: String,
    val first: Boolean,
    val last: Boolean,
    override val gap: RowGap,
    override val indent: Int = 0,
    override val quotes: Int = 0,
  ) : MarkdownRow

  /** One row of a table, with a cell for every column of the table, empty where the row has fewer. */
  data class TableRow(val cells: List<List<MarkdownSpan>>, val header: Boolean, override val gap: RowGap, override val indent: Int = 0, override val quotes: Int = 0) : MarkdownRow

  data class Rule(override val gap: RowGap, override val indent: Int = 0, override val quotes: Int = 0) : MarkdownRow
}

const val CODE_LINES_PER_ROW = 50

/** Cells past this many in a table row are left out: a row lays out all its cells at once, and a hostile table could have thousands. */
const val MAX_TABLE_COLUMNS = 64

/** The rows of [blocks], in order. */
fun markdownRows(blocks: List<MarkdownBlock>): List<MarkdownRow> = RowBuilder().apply { blocks.forEach { add(it, RowGap.BLOCK, Place()) } }.rows

private data class Place(val indent: Int = 0, val quotes: Int = 0, val marker: String? = null)

private class RowBuilder {
  val rows = mutableListOf<MarkdownRow>()

  // The gap and marker go to the first row a block adds; the rest of the block follows it closely.
  fun add(block: MarkdownBlock, gap: RowGap, place: Place) {
    val (indent, quotes, marker) = place
    val after = if (marker != null) RowGap.NONE else gap
    when (block) {
      is MarkdownBlock.Paragraph -> rows += MarkdownRow.Text(block.spans, gap, marker, indent, quotes)
      is MarkdownBlock.Heading -> {
        markerRow(gap, place)
        rows += MarkdownRow.Heading(block.level, block.spans, after, indent, quotes)
      }
      is MarkdownBlock.Code -> {
        markerRow(gap, place)
        code(block, after, place)
      }
      is MarkdownBlock.Quote -> block.blocks.forEachIndexed { index, inner ->
        add(inner, if (index == 0) gap else RowGap.BLOCK, Place(indent, quotes + 1, marker.takeIf { index == 0 }))
      }
      is MarkdownBlock.ListBlock -> list(block, gap, place)
      is MarkdownBlock.Table -> {
        markerRow(gap, place)
        table(block, after, place)
      }
      MarkdownBlock.Rule -> {
        markerRow(gap, place)
        rows += MarkdownRow.Rule(after, indent, quotes)
      }
    }
  }

  private fun code(block: MarkdownBlock.Code, gap: RowGap, place: Place) {
    val chunks = block.text.lines().chunked(CODE_LINES_PER_ROW)
    chunks.forEachIndexed { index, lines ->
      val first = index == 0
      rows += MarkdownRow.Code(block.language.takeIf { first }, lines.joinToString("\n"), first, index == chunks.lastIndex, if (first) gap else RowGap.NONE, place.indent, place.quotes)
    }
  }

  private fun list(block: MarkdownBlock.ListBlock, gap: RowGap, place: Place) {
    block.items.forEachIndexed { index, item ->
      val itemMarker = when {
        item.checked == true -> "☑"
        item.checked == false -> "☐"
        block.start != null -> "${block.start + index}."
        else -> if (place.indent % 2 == 0) "•" else "◦"
      }
      val itemGap = if (index == 0) gap else RowGap.ITEM
      val inner = Place(place.indent + 1, place.quotes)
      if (item.blocks.isEmpty()) rows += MarkdownRow.Text(emptyList(), itemGap, itemMarker, inner.indent, inner.quotes)
      item.blocks.forEachIndexed { at, child ->
        add(child, if (at == 0) itemGap else RowGap.ITEM, inner.copy(marker = itemMarker.takeIf { at == 0 }))
      }
    }
  }

  private fun table(block: MarkdownBlock.Table, gap: RowGap, place: Place) {
    val columns = maxOf(block.header.size, block.rows.maxOfOrNull { it.size } ?: 0).coerceAtMost(MAX_TABLE_COLUMNS)
    fun padded(cells: List<List<MarkdownSpan>>) = cells.take(columns) + List((columns - cells.size).coerceAtLeast(0)) { emptyList() }
    rows += MarkdownRow.TableRow(padded(block.header), header = true, gap, place.indent, place.quotes)
    block.rows.forEach { rows += MarkdownRow.TableRow(padded(it), header = false, RowGap.NONE, place.indent, place.quotes) }
  }

  // A list item that starts with something other than a paragraph gets a row of its own for the marker, which the block then follows.
  private fun markerRow(gap: RowGap, place: Place) {
    if (place.marker != null) rows += MarkdownRow.Text(emptyList(), gap, place.marker, place.indent, place.quotes)
  }
}
