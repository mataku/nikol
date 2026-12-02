package io.github.mataku.nikol.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.chrome.PaneHeaderModel
import io.github.mataku.nikol.chrome.headerTextWidths
import io.github.mataku.nikol.chrome.middleShortened
import io.github.mataku.nikol.terminal.Theme

internal val PANE_HEADER_HEIGHT = Spacing.grid(6)
private val BRANCH_ICON_SIZE = 12.dp
private val PLACE_MINIMUM = Spacing.grid(20)
private val CLOSE_SIZE = Spacing.l
private val CLOSE_ARM = 3.5.dp

// Taps go through pointerInput rather than clickable: clickable is focusable and could keep the focus away from the terminal.
/** The bar over a pane. A tap on it focuses the pane, and its cross closes the pane. */
@Composable
fun PaneHeader(model: PaneHeaderModel, theme: Theme, dimmed: Boolean, onFocus: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
  val type = LocalInterfaceText.current
  val dimText = Color(opaque(theme.foreground)).copy(alpha = HEADER_TEXT_ALPHA)
  val text = type.style(type.type.small, dimText)
  val dim = remember(theme) { Color(opaque(theme.background)).copy(alpha = UNFOCUSED_PANE_DIM) }
  val divider = Color(opaque(theme.foreground)).copy(alpha = DIVIDER_ALPHA)
  val focus by rememberUpdatedState(onFocus)
  val close by rememberUpdatedState(onClose)
  Row(
    modifier
      .fillMaxWidth()
      .height(PANE_HEADER_HEIGHT)
      .background(Color(opaque(theme.background)))
      .pointerInput(Unit) { detectTapGestures { focus() } }
      .drawWithContent {
        drawContent()
        val line = 1.dp.toPx()
        drawLine(divider, Offset(0f, size.height - line / 2), Offset(size.width, size.height - line / 2), line)
        if (dimmed) drawRect(dim)
      }
      .padding(horizontal = Spacing.s)
      .testTag("pane-header"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.padding(end = Spacing.s).size(AGENT_ICON_SIZE).testTag("pane-header-icon"), contentAlignment = Alignment.Center) {
      if (model.agent != null) {
        AgentIconView(model.agent)
      } else {
        Canvas(Modifier.fillMaxSize()) { drawPrompt(dimText, Offset(size.width / 2, size.height / 2)) }
      }
    }
    PlaceAndBranch(model, text, dimText, Modifier.weight(1f))
    Canvas(
      Modifier
        .padding(start = Spacing.s)
        .size(CLOSE_SIZE)
        .testTag("pane-header-close")
        .pointerInput(Unit) { detectTapGestures { close() } },
    ) {
      val center = Offset(size.width / 2, size.height / 2)
      val arm = CLOSE_ARM.toPx()
      val stroke = 1.3.dp.toPx()
      drawLine(dimText, center - Offset(arm, arm), center + Offset(arm, arm), stroke, StrokeCap.Round)
      drawLine(dimText, center + Offset(-arm, arm), center + Offset(arm, -arm), stroke, StrokeCap.Round)
    }
  }
}

@Composable
private fun PlaceAndBranch(model: PaneHeaderModel, text: TextStyle, iconColor: Color, modifier: Modifier) {
  Layout(
    content = {
      MiddleShortenedText(model.place.orEmpty(), text, Modifier.testTag("pane-header-place"))
      if (model.branch != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.padding(start = Spacing.m, end = Spacing.xs)) { Canvas(Modifier.size(BRANCH_ICON_SIZE)) { drawBranch(iconColor) } }
          BasicText(model.branch, style = text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("pane-header-branch"))
        }
      }
    },
    modifier = modifier.fillMaxHeight(),
  ) { measurables, constraints ->
    val height = constraints.maxHeight
    val placeWants = measurables[0].maxIntrinsicWidth(height)
    val branchWants = measurables.getOrNull(1)?.maxIntrinsicWidth(height) ?: 0
    val (placeWidth, branchWidth) = headerTextWidths(constraints.maxWidth, placeWants, branchWants, PLACE_MINIMUM.roundToPx())
    val place = measurables[0].measure(Constraints(maxWidth = placeWidth, maxHeight = height))
    val branch = measurables.getOrNull(1)?.measure(Constraints(maxWidth = branchWidth, maxHeight = height))
    layout(constraints.maxWidth, height) {
      place.place(0, (height - place.height) / 2)
      branch?.place(place.width, (height - branch.height) / 2)
    }
  }
}

// Not TextOverflow.MiddleEllipsis: Compose Desktop cuts the text at its end with it, which drops the worktree's name, the part that tells panes apart.
/** One line of [text], shortened in its middle by [middleShortened] to the width it is given. */
@Composable
private fun MiddleShortenedText(text: String, style: TextStyle, modifier: Modifier) {
  val measurer = rememberTextMeasurer()
  val shown = remember(text, style) { ShownText() }
  fun measured(value: String) = measurer.measure(value, style, maxLines = 1, softWrap = false)
  Layout(
    modifier.semantics { this.text = AnnotatedString(text) }.drawBehind { shown.layout?.let { drawText(it) } },
    object : MeasurePolicy {
      override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val result = measured(middleShortened(text) { measured(it).size.width <= constraints.maxWidth })
        shown.layout = result
        return layout(result.size.width.coerceAtMost(constraints.maxWidth), result.size.height.coerceAtMost(constraints.maxHeight)) {}
      }

      override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = measured(text).size.width

      override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = 0

      override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int = measured(text).size.height

      override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int = measured(text).size.height
    },
  )
}

// A plain holder, not snapshot state: measure writes it and draw reads it in the same frame, and state written during measure would ask for another pass.
private class ShownText {
  var layout: TextLayoutResult? = null
}

private const val HEADER_TEXT_ALPHA = 0.55f
private const val DIVIDER_ALPHA = 0.12f
