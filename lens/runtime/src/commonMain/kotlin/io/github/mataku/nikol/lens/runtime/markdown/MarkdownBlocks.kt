package io.github.mataku.nikol.lens.runtime.markdown

import io.github.mataku.nikol.lens.core.visibleText
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** A run of text drawn in one style; [link] is where a click on it leads, as the document wrote it. */
data class MarkdownSpan(
  val text: String,
  val bold: Boolean = false,
  val italic: Boolean = false,
  val strike: Boolean = false,
  val code: Boolean = false,
  val dim: Boolean = false,
  val link: String? = null,
)

data class MarkdownItem(val checked: Boolean?, val blocks: List<MarkdownBlock>)

sealed interface MarkdownBlock {
  data class Heading(val level: Int, val spans: List<MarkdownSpan>) : MarkdownBlock

  data class Paragraph(val spans: List<MarkdownSpan>) : MarkdownBlock

  data class Code(val language: String?, val text: String) : MarkdownBlock

  data class Quote(val blocks: List<MarkdownBlock>) : MarkdownBlock

  /** [start] is the number of the first item of an ordered list, and null for a list of bullets. */
  data class ListBlock(val start: Int?, val items: List<MarkdownItem>) : MarkdownBlock

  data class Table(val header: List<List<MarkdownSpan>>, val rows: List<List<List<MarkdownSpan>>>) : MarkdownBlock

  data object Rule : MarkdownBlock
}

/** Quotes and lists nested deeper than this are shown as their text, so that a document of a thousand `>` cannot exhaust the stack that draws it. */
const val MAX_MARKDOWN_DEPTH = 16

/** The blocks of [markdown], GitHub's flavour; HTML is shown as written and images by their alt text, since a document may come from anyone. */
fun markdownBlocks(markdown: String, budget: Duration = PARSE_BUDGET, cancelled: () -> Boolean = { false }): List<MarkdownBlock> {
  val text = boundedNesting(visibleText(markdown))
  val deadline = TimeSource.Monotonic.markNow() + budget
  val stop = { cancelled() || deadline.hasPassedNow() }
  val parser = MarkdownParser(GFMFlavourDescriptor(), false, StopToken(stop))
  // Anything the parser throws shows the text as written: a document may come from anyone, and the view must not fail because of one.
  return try {
    val root = parser.parse(MarkdownElementTypes.MARKDOWN_FILE, text as CharSequence, parseInlines = false)
    BlockReader(text, linkDefinitions(text, root), stop) { node -> parser.parseInline(node.type, text, node.startOffset, node.endOffset) }.blocks(root, 0)
  } catch (e: ParseTimeout) {
    listOf(MarkdownBlock.Code(null, text))
  } catch (e: IllegalStateException) {
    listOf(MarkdownBlock.Code(null, text))
  } catch (e: IndexOutOfBoundsException) {
    listOf(MarkdownBlock.Code(null, text))
  }
}

/**
 * How long a document may take to parse; what is left once it passes is shown without inline styles. Some inputs take time that grows with the square of
 * their length, such as 20,000 image marks (`![`) taking two seconds and 100,000 taking ninety, and bounding each such mark by itself would leave the next one found open.
 * Inlines are parsed one paragraph at a time, so that a paragraph that runs out of time loses only its own styles rather than the whole document's.
 */
val PARSE_BUDGET: Duration = 1.seconds

/** A paragraph, heading or cell longer than this is shown without inline styles, since its parse time grows with the square of its length. */
const val MAX_INLINE_CHARS = 4_096

private class ParseTimeout : RuntimeException("the document took too long to parse")

// Also stops a parse whose text was replaced, as when a file is saved again while the last save still parses.
private class StopToken(private val stop: () -> Boolean) : CancellationToken {
  override fun checkCancelled() {
    if (stop()) throw ParseTimeout()
  }
}

private const val MAX_CONTAINER_MARKS = 32
private const val MAX_INDENT_COLUMNS = 128
private const val TAB_COLUMNS = 4
private const val MAX_ORDINAL_DIGITS = 9

/**
 * [text] with each line's leading container marks (`>` and list markers) and indentation cut to a bound. The parser's time and memory grow with the square of the nesting:
 * 20,000 `>` on one line exhaust the heap, 3,000 nested list items take seconds, and 10,000 `- ` on one line take minutes,
 * checking the parse budget too rarely to stop it, so a hostile file could stop nikol before any depth check on the result runs.
 */
internal fun boundedNesting(text: String): String {
  val lines = text.lines()
  if (lines.none { boundedLine(it) != null }) return text
  return lines.joinToString("\n") { line -> boundedLine(line) ?: line }
}

// The length of the list marker at [at], with the space after it, or 0 when there is none there.
private fun listMarkerAt(line: String, at: Int): Int {
  val char = line[at]
  val end = if (char == '-' || char == '*' || char == '+') {
    at + 1
  } else {
    var digits = at
    while (digits < line.length && digits - at < MAX_ORDINAL_DIGITS && line[digits].isAsciiDigit()) digits++
    if (digits == at || digits >= line.length || (line[digits] != '.' && line[digits] != ')')) return 0
    digits + 1
  }
  return if (end < line.length && (line[end] == ' ' || line[end] == '\t')) end + 1 - at else 0
}

private fun Char.isAsciiDigit() = this in '0'..'9'

/** [line] with its leading marks and indentation past the bounds left out, or null when it is within them. */
private fun boundedLine(line: String): String? {
  var marks = 0
  var columns = 0
  var cut = false
  val kept = StringBuilder()
  var index = 0
  while (index < line.length) {
    val char = line[index]
    val marker = listMarkerAt(line, index)
    when {
      char == '>' || marker > 0 -> {
        val length = if (marker > 0) marker else 1
        if (++marks <= MAX_CONTAINER_MARKS) kept.append(line, index, index + length) else cut = true
        index += length
      }
      char == ' ' || char == '\t' -> {
        columns += if (char == ' ') 1 else TAB_COLUMNS
        if (columns <= MAX_INDENT_COLUMNS) kept.append(char) else cut = true
        index++
      }
      else -> break
    }
  }
  return if (cut) kept.append(line, index, line.length).toString() else null
}

private val HEADINGS = mapOf(
  MarkdownElementTypes.ATX_1 to 1,
  MarkdownElementTypes.ATX_2 to 2,
  MarkdownElementTypes.ATX_3 to 3,
  MarkdownElementTypes.ATX_4 to 4,
  MarkdownElementTypes.ATX_5 to 5,
  MarkdownElementTypes.ATX_6 to 6,
  MarkdownElementTypes.SETEXT_1 to 1,
  MarkdownElementTypes.SETEXT_2 to 2,
)

private val LINKS = setOf(MarkdownElementTypes.INLINE_LINK, MarkdownElementTypes.FULL_REFERENCE_LINK, MarkdownElementTypes.SHORT_REFERENCE_LINK)

private fun ASTNode.text(source: String): String = source.substring(startOffset, endOffset)

private fun ASTNode.child(type: IElementType): ASTNode? = children.firstOrNull { it.type == type }

private fun labelKey(label: String): String = label.trim().removePrefix("[").removeSuffix("]").trim().lowercase().replace(Regex("\\s+"), " ")

// Walked without recursion: definitions sit at the top level or inside quotes and lists, which can be nested deeper than the stack allows.
private fun linkDefinitions(source: String, root: ASTNode): Map<String, String> {
  val found = HashMap<String, String>()
  val pending = ArrayDeque(listOf(root))
  while (pending.isNotEmpty()) {
    val node = pending.removeLast()
    if (node.type == MarkdownElementTypes.LINK_DEFINITION) {
      val label = node.child(MarkdownElementTypes.LINK_LABEL)?.text(source)
      val destination = node.child(MarkdownElementTypes.LINK_DESTINATION)?.text(source)
      if (label != null && destination != null && labelKey(label) !in found) found[labelKey(label)] = destination(destination)
    } else if (node.type != MarkdownElementTypes.PARAGRAPH) {
      pending.addAll(node.children)
    }
  }
  return found
}

private fun destination(text: String): String = text.trim().removePrefix("<").removeSuffix(">")

private class BlockReader(
  private val source: String,
  private val definitions: Map<String, String>,
  private val stop: () -> Boolean,
  private val inlines: (ASTNode) -> ASTNode,
) {
  fun blocks(node: ASTNode, depth: Int): List<MarkdownBlock> = node.children.mapNotNull { block(it, depth) }

  private fun block(node: ASTNode, depth: Int): MarkdownBlock? {
    HEADINGS[node.type]?.let { level ->
      val content = node.child(MarkdownTokenTypes.ATX_CONTENT) ?: node.child(MarkdownTokenTypes.SETEXT_CONTENT)
      return MarkdownBlock.Heading(level, content?.let { spans(it) }.orEmpty())
    }
    return when (node.type) {
      MarkdownElementTypes.PARAGRAPH -> MarkdownBlock.Paragraph(spans(node))
      MarkdownElementTypes.CODE_FENCE -> fence(node)
      MarkdownElementTypes.CODE_BLOCK -> MarkdownBlock.Code(null, codeBlock(node))
      MarkdownElementTypes.BLOCK_QUOTE ->
        if (depth >= MAX_MARKDOWN_DEPTH) MarkdownBlock.Paragraph(listOf(MarkdownSpan(node.text(source)))) else MarkdownBlock.Quote(blocks(node, depth + 1))
      MarkdownElementTypes.UNORDERED_LIST, MarkdownElementTypes.ORDERED_LIST -> list(node, depth)
      GFMElementTypes.TABLE -> table(node)
      MarkdownTokenTypes.HORIZONTAL_RULE -> MarkdownBlock.Rule
      MarkdownElementTypes.HTML_BLOCK -> MarkdownBlock.Paragraph(listOf(MarkdownSpan(node.text(source).trimEnd())))
      else -> null
    }
  }

  private fun fence(node: ASTNode): MarkdownBlock.Code {
    val language = node.child(MarkdownTokenTypes.FENCE_LANG)?.text(source)?.trim()?.ifEmpty { null }
    val content = node.children.filter { it.type == MarkdownTokenTypes.CODE_FENCE_CONTENT || it.type == MarkdownTokenTypes.EOL }
      .dropWhile { it.type == MarkdownTokenTypes.EOL }
      .dropLastWhile { it.type == MarkdownTokenTypes.EOL }
    return MarkdownBlock.Code(language, content.joinToString("") { it.text(source) })
  }

  private fun codeBlock(node: ASTNode): String =
    node.children.joinToString("") { if (it.type == MarkdownTokenTypes.CODE_LINE) it.text(source).removePrefix("    ") else it.text(source) }.trimEnd('\n')

  private fun list(node: ASTNode, depth: Int): MarkdownBlock {
    if (depth >= MAX_MARKDOWN_DEPTH) return MarkdownBlock.Paragraph(listOf(MarkdownSpan(node.text(source))))
    val items = node.children.filter { it.type == MarkdownElementTypes.LIST_ITEM }
    val start = if (node.type == MarkdownElementTypes.ORDERED_LIST) {
      items.firstOrNull()?.child(MarkdownTokenTypes.LIST_NUMBER)?.text(source)?.trim()?.trimEnd('.', ')')?.toIntOrNull() ?: 1
    } else {
      null
    }
    return MarkdownBlock.ListBlock(start, items.map { item(it, depth) })
  }

  private fun item(node: ASTNode, depth: Int): MarkdownItem {
    val box = node.child(GFMTokenTypes.CHECK_BOX)?.text(source)
    val checked = box?.let { it.contains('x') || it.contains('X') }
    return MarkdownItem(checked, blocks(node, depth + 1))
  }

  private fun table(node: ASTNode): MarkdownBlock.Table {
    fun cells(row: ASTNode) = row.children.filter { it.type == GFMTokenTypes.CELL }.map { spans(it) }
    val header = node.child(GFMElementTypes.HEADER)?.let(::cells).orEmpty()
    val rows = node.children.filter { it.type == GFMElementTypes.ROW }.map(::cells)
    return MarkdownBlock.Table(header, rows)
  }

  fun spans(node: ASTNode): List<MarkdownSpan> {
    val plain = { listOf(MarkdownSpan(node.text(source).lines().joinToString(" ") { it.trim() }.trim())) }
    if (node.endOffset - node.startOffset > MAX_INLINE_CHARS || stop()) return plain()
    return try {
      InlineReader(source, definitions).read(inlines(node))
    } catch (e: ParseTimeout) {
      plain()
    }
  }
}

private class InlineReader(private val source: String, private val definitions: Map<String, String>) {
  private val spans = mutableListOf<MarkdownSpan>()

  fun read(node: ASTNode): List<MarkdownSpan> {
    node.children.forEach { visit(it, MarkdownSpan("")) }
    return trimmed()
  }

  private fun visit(node: ASTNode, style: MarkdownSpan) {
    when (node.type) {
      MarkdownElementTypes.EMPH -> delimited(node, MarkdownTokenTypes.EMPH, style.copy(italic = true))
      MarkdownElementTypes.STRONG -> delimited(node, MarkdownTokenTypes.EMPH, style.copy(bold = true))
      GFMElementTypes.STRIKETHROUGH -> delimited(node, GFMTokenTypes.TILDE, style.copy(strike = true))
      MarkdownElementTypes.CODE_SPAN -> codeSpan(node, style)
      in LINKS -> link(node, style)
      MarkdownElementTypes.AUTOLINK -> node.text(source).removePrefix("<").removeSuffix(">").let { add(it, style.copy(link = it)) }
      GFMTokenTypes.GFM_AUTOLINK -> node.text(source).let { add(it, style.copy(link = it)) }
      MarkdownElementTypes.IMAGE -> image(node, style)
      MarkdownTokenTypes.HARD_LINE_BREAK -> add("\n", style)
      MarkdownTokenTypes.EOL, MarkdownTokenTypes.WHITE_SPACE -> if (spans.lastOrNull()?.text?.lastOrNull()?.isWhitespace() != true) add(" ", style)
      MarkdownTokenTypes.ESCAPED_BACKTICKS -> add(node.text(source).replace("\\`", "`"), style)
      else -> if (node.children.isEmpty()) add(unescaped(node.text(source)), style) else node.children.forEach { visit(it, style) }
    }
  }

  private fun delimited(node: ASTNode, delimiter: IElementType, style: MarkdownSpan) {
    val inside = node.children.dropWhile { it.type == delimiter }.dropLastWhile { it.type == delimiter }
    inside.forEach { visit(it, style) }
  }

  private fun codeSpan(node: ASTNode, style: MarkdownSpan) {
    val inside = node.children.dropWhile { it.type == MarkdownTokenTypes.BACKTICK }.dropLastWhile { it.type == MarkdownTokenTypes.BACKTICK }
    val text = inside.joinToString("") { if (it.type == MarkdownTokenTypes.EOL) " " else it.text(source) }
    val trimmed = if (text.length >= 2 && text.startsWith(' ') && text.endsWith(' ') && text.isNotBlank()) text.substring(1, text.length - 1) else text
    add(trimmed, style.copy(code = true))
  }

  private fun link(node: ASTNode, style: MarkdownSpan) {
    val label = node.child(MarkdownElementTypes.LINK_TEXT) ?: node.child(MarkdownElementTypes.LINK_LABEL)
    val target = when (node.type) {
      MarkdownElementTypes.INLINE_LINK -> node.child(MarkdownElementTypes.LINK_DESTINATION)?.text(source)?.let(::destination)
      MarkdownElementTypes.FULL_REFERENCE_LINK -> node.child(MarkdownElementTypes.LINK_LABEL)?.let { definitions[labelKey(it.text(source))] }
      else -> label?.let { definitions[labelKey(it.text(source))] }
    }
    val inside = label?.children?.drop(1)?.dropLast(1).orEmpty()
    inside.forEach { visit(it, style.copy(link = target ?: style.link)) }
  }

  private fun image(node: ASTNode, style: MarkdownSpan) {
    val alt = node.children.firstOrNull { it.type in LINKS }?.child(MarkdownElementTypes.LINK_TEXT)?.text(source)?.removePrefix("[")?.removeSuffix("]")
    add("[image: ${alt.orEmpty().ifBlank { "no description" }}]", style.copy(dim = true, link = null))
  }

  private fun add(text: String, style: MarkdownSpan) {
    if (text.isEmpty()) return
    val last = spans.lastOrNull()
    if (last != null && last.copy(text = "") == style.copy(text = "")) spans[spans.lastIndex] = last.copy(text = last.text + text) else spans += style.copy(text = text)
  }

  private fun trimmed(): List<MarkdownSpan> {
    if (spans.isEmpty()) return spans
    spans[0] = spans[0].copy(text = spans[0].text.trimStart())
    spans[spans.lastIndex] = spans.last().copy(text = spans.last().text.trimEnd())
    return spans.filter { it.text.isNotEmpty() }
  }
}

private val ESCAPE = Regex("""\\([!-/:-@\[-`{-~])""")

private fun unescaped(text: String): String = if ('\\' in text) ESCAPE.replace(text) { it.groupValues[1] } else text
