package io.github.mataku.nikol.lens.runtime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.diff.DiffDocument
import io.github.mataku.nikol.lens.runtime.diff.DiffRow
import io.github.mataku.nikol.lens.runtime.diff.LineKind
import io.github.mataku.nikol.lens.runtime.diff.diffRows
import io.github.mataku.nikol.ui.core.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The colors and type a diff draws with; a data class, so that a view given an equal one is skipped. */
internal data class DiffLook(val body: TextStyle, val fg: Color, val dim: Color, val added: Color, val removed: Color) {
  // Kept rather than made on each read: every row on screen reads them, and a scroll composes new rows.
  val code: TextStyle = body.copy(fontFamily = FontFamily.Monospace, fontSize = body.fontSize * 0.92f)
  val text: TextStyle = code.copy(color = fg)
  val dimCode: TextStyle = code.copy(color = dim)
  val numbers: TextStyle = dimCode.copy(textAlign = TextAlign.End)
  val sign: TextStyle = dimCode.copy(textAlign = TextAlign.Center)
  val path: TextStyle = body.copy(color = fg, fontWeight = FontWeight.SemiBold)
  val note: TextStyle = body.copy(color = dim)
  val faint: Color = fg.copy(alpha = 0.06f)

  fun fillOf(kind: LineKind): Color = when (kind) {
    LineKind.ADDED -> added.copy(alpha = 0.16f)
    LineKind.REMOVED -> removed.copy(alpha = 0.16f)
    LineKind.CONTEXT -> Color.Transparent
  }
}

/**
 * A lens's diff, read into rows off the UI thread each time its text changes; the last rows stay on screen while the next ones are read.
 * Keyed by [LensNode.Diff.id], so that a save keeps the scroll and another file starts at the top.
 */
@Composable
internal fun DiffView(node: LensNode.Diff, look: DiffLook, modifier: Modifier) {
  key(node.id) {
    var document by remember { mutableStateOf<DiffDocument?>(null) }
    LaunchedEffect(node.text, node.cut) {
      document = withContext(Dispatchers.Default) { diffRows(node.text, node.cut) }
    }
    DiffList(document, node.cut && document != null, look, modifier)
  }
}

@Composable
private fun DiffList(document: DiffDocument?, cut: Boolean, look: DiffLook, modifier: Modifier) {
  val measurer = rememberTextMeasurer()
  val digit = with(LocalDensity.current) { remember(look.code) { measurer.measure("0", look.code).size.width.toDp() } }
  val number = digit * (document?.digits ?: 1) + Spacing.s
  LazyColumn(modifier, state = rememberLazyListState(), contentPadding = PaddingValues(vertical = Spacing.s)) {
    itemsIndexed(document?.rows.orEmpty(), contentType = { _, row -> row::class }) { index, row ->
      when (row) {
        is DiffRow.File -> FileView(row, look, Modifier.padding(top = if (index == 0) Spacing.xs else Spacing.l, bottom = Spacing.xs))
        is DiffRow.Hunk -> BasicText(
          "${row.header} ${row.context}".trimEnd(),
          Modifier.fillMaxWidth().background(look.faint).padding(vertical = Spacing.xs, horizontal = Spacing.s),
          style = look.dimCode,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        is DiffRow.Line -> LineView(row, number, digit, look)
        is DiffRow.Note -> BasicText(row.text, Modifier.padding(start = number * 2 + digit * 2), style = look.dimCode)
      }
    }
    if (cut) item { BasicText("The diff is longer than Nikol shows, so only its start is here.", Modifier.padding(top = Spacing.m), style = look.note) }
  }
}

@Composable
private fun FileView(row: DiffRow.File, look: DiffLook, modifier: Modifier) {
  Row(modifier.fillMaxWidth()) {
    SelectionContainer(Modifier.weight(1f, fill = false)) { BasicText(row.path, style = look.path) }
    row.note?.let { BasicText(it, Modifier.padding(start = Spacing.s), style = look.note, maxLines = 1) }
  }
}

@Composable
private fun LineView(row: DiffRow.Line, number: Dp, digit: Dp, look: DiffLook) {
  Row(Modifier.fillMaxWidth().background(look.fillOf(row.kind))) {
    BasicText(row.old?.toString().orEmpty(), Modifier.width(number).padding(end = Spacing.xs), style = look.numbers)
    BasicText(row.new?.toString().orEmpty(), Modifier.width(number).padding(end = Spacing.xs), style = look.numbers)
    BasicText(
      when (row.kind) {
        LineKind.ADDED -> "+"
        LineKind.REMOVED -> "-"
        LineKind.CONTEXT -> ""
      },
      Modifier.width(digit * 2),
      style = look.sign,
    )
    SelectionContainer(Modifier.weight(1f)) { BasicText(row.text, style = look.text) }
  }
}
