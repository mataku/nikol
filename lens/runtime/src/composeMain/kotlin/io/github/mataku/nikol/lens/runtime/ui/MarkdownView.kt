package io.github.mataku.nikol.lens.runtime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownRow
import io.github.mataku.nikol.lens.runtime.markdown.MarkdownSpan
import io.github.mataku.nikol.lens.runtime.markdown.RowGap
import io.github.mataku.nikol.lens.runtime.markdown.markdownBlocks
import io.github.mataku.nikol.lens.runtime.markdown.markdownRows
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

private val HEADING_SCALES = listOf(1.6f, 1.35f, 1.15f, 1f, 0.95f, 0.9f)
private val LIST_STEP = Spacing.grid(5)
private val QUOTE_STEP = Spacing.l

/** The colors and type a document draws with; a data class, so that a view given an equal one is skipped. */
internal data class MarkdownLook(val body: TextStyle, val fg: Color, val dim: Color, val accent: Color) {
  val faint: Color get() = fg.copy(alpha = 0.06f)
  val line: Color get() = fg.copy(alpha = 0.12f)
  val code: TextStyle get() = body.copy(fontFamily = FontFamily.Monospace, fontSize = body.fontSize * 0.92f)
}

/**
 * A lens's Markdown document, parsed off the UI thread each time its text changes; the last rows stay on screen while the next ones parse,
 * and a parse whose text was replaced stops. Keyed by [LensNode.Markdown.id], so that saving the file keeps the scroll and another file starts at the top.
 */
@Composable
internal fun MarkdownView(node: LensNode.Markdown, look: MarkdownLook, modifier: Modifier) {
  key(node.id) {
    var rows by remember { mutableStateOf<List<MarkdownRow>?>(null) }
    LaunchedEffect(node.text) {
      rows = withContext(Dispatchers.Default) {
        val job = coroutineContext.job
        markdownRows(markdownBlocks(node.text, cancelled = { !job.isActive }))
      }
    }
    DocumentList(rows.orEmpty(), node.cut && rows != null, look, modifier)
  }
}

@Composable
private fun DocumentList(rows: List<MarkdownRow>, cut: Boolean, look: MarkdownLook, modifier: Modifier) {
  LazyColumn(modifier, state = rememberLazyListState(), contentPadding = PaddingValues(vertical = Spacing.s)) {
    items(rows, contentType = { it::class }) { row -> RowView(row, look) }
    if (cut) item { BasicText("The document is longer than Nikol shows, so only its start is here.", Modifier.padding(top = Spacing.m), style = look.body.copy(color = look.dim)) }
  }
}

@Composable
private fun RowView(row: MarkdownRow, look: MarkdownLook) {
  val top = when (row.gap) {
    RowGap.BLOCK -> Spacing.m
    RowGap.ITEM -> Spacing.xs
    RowGap.NONE -> 0.dp
  }
  val shown = if (row.quotes > 0) look.copy(body = look.body.copy(color = look.dim)) else look
  Row(Modifier.fillMaxWidth().padding(top = top).height(IntrinsicSize.Min)) {
    repeat(row.quotes) {
      Box(Modifier.width(3.dp).fillMaxHeight().background(look.line))
      Spacer(Modifier.width(QUOTE_STEP - 3.dp))
    }
    if (row.indent > 0) {
      Spacer(Modifier.width(LIST_STEP * (row.indent - 1)))
      Box(Modifier.width(LIST_STEP)) { (row as? MarkdownRow.Text)?.marker?.let { BasicText(it, style = shown.body.copy(color = look.dim)) } }
    }
    Box(Modifier.weight(1f)) {
      SelectionContainer {
        when (row) {
          is MarkdownRow.Heading -> HeadingView(row, shown)
          is MarkdownRow.Text -> SpansText(row.spans, shown, shown.body)
          is MarkdownRow.Code -> CodeView(row, shown)
          is MarkdownRow.TableRow -> TableRowView(row, shown)
          is MarkdownRow.Rule -> Box(Modifier.fillMaxWidth().padding(vertical = Spacing.xs).height(1.dp).background(look.line))
        }
      }
    }
  }
}

@Composable
private fun HeadingView(row: MarkdownRow.Heading, look: MarkdownLook) {
  val scale = HEADING_SCALES[(row.level - 1).coerceIn(0, HEADING_SCALES.lastIndex)]
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    SpansText(row.spans, look, look.body.copy(fontSize = look.body.fontSize * scale, fontWeight = FontWeight.SemiBold))
    if (row.level <= 2) Box(Modifier.fillMaxWidth().height(1.dp).background(look.line))
  }
}

@Composable
private fun CodeView(row: MarkdownRow.Code, look: MarkdownLook) {
  val corner = Corners.control
  val top = if (row.first) corner else 0.dp
  val bottom = if (row.last) corner else 0.dp
  Column(
    Modifier.fillMaxWidth()
      .background(look.faint, RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
      .padding(start = Spacing.s, end = Spacing.s, top = if (row.first) Spacing.s else 0.dp, bottom = if (row.last) Spacing.s else 0.dp),
    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
  ) {
    row.language?.let { BasicText(it, style = look.code.copy(color = look.dim, fontSize = look.code.fontSize * 0.85f)) }
    Box(Modifier.horizontalScroll(rememberScrollState())) { BasicText(row.text, style = look.code.copy(color = look.fg), softWrap = false) }
  }
}

// Columns share the width evenly rather than fitting their text: measuring every row of a table for its widest cell would lay out the whole table at once.
@Composable
private fun TableRowView(row: MarkdownRow.TableRow, look: MarkdownLook) {
  Column(Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth()) {
      row.cells.forEach { cell ->
        Box(Modifier.weight(1f).padding(horizontal = Spacing.s, vertical = Spacing.xs)) {
          SpansText(cell, look, if (row.header) look.body.copy(fontWeight = FontWeight.SemiBold) else look.body)
        }
      }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(look.line))
  }
}

@Composable
private fun SpansText(spans: List<MarkdownSpan>, look: MarkdownLook, style: TextStyle) {
  val text = remember(spans, look, style) { annotated(spans, look, style) }
  BasicText(text, style = style.copy(lineHeight = style.fontSize * 1.45f))
}

private fun annotated(spans: List<MarkdownSpan>, look: MarkdownLook, style: TextStyle): AnnotatedString = buildAnnotatedString {
  for (span in spans) {
    val decoration = listOfNotNull(TextDecoration.LineThrough.takeIf { span.strike }, TextDecoration.Underline.takeIf { span.link != null })
    val spanStyle = SpanStyle(
      color = when {
        span.link != null -> look.accent
        span.dim -> look.dim
        else -> Color.Unspecified
      },
      fontWeight = if (span.bold) FontWeight.Bold else null,
      fontStyle = if (span.italic) FontStyle.Italic else null,
      fontFamily = if (span.code) FontFamily.Monospace else null,
      fontSize = if (span.code) style.fontSize * 0.92f else TextUnit.Unspecified,
      background = if (span.code) look.faint else Color.Unspecified,
      textDecoration = if (decoration.isEmpty()) null else TextDecoration.combine(decoration),
    )
    val link = span.link?.takeIf { it.startsWith("https://") }
    if (link == null) {
      withStyle(spanStyle) { append(span.text) }
    } else {
      withLink(LinkAnnotation.Clickable(link, TextLinkStyles(spanStyle)) { openLensLink(link) }) { append(span.text) }
    }
  }
}
