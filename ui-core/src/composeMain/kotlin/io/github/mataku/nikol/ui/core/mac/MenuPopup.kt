package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.ui.core.Spacing

/** One row of a [MacMenuPopup]; [checked] puts a check before it, as for the choice in use. */
data class MacMenuChoice(val label: String, val checked: Boolean = false)

private val MenuMinWidth = 120.dp
private val MenuMaxWidth = 320.dp
private val CheckSize = 10.dp

/**
 * A menu of [choices] at [offset] from the place it is called in, as wide as its longest label; it closes on a click outside.
 *
 * It does not take the keyboard: beside a terminal, the next keys must still reach the shell.
 */
@Composable
fun MacMenuPopup(choices: List<MacMenuChoice>, offset: IntOffset, tag: String, onDismiss: () -> Unit, onChoose: (index: Int) -> Unit) {
  MacPopup(onDismiss = onDismiss, offset = offset, focusable = false) {
    val colors = LocalMacColors.current
    var lit by remember { mutableIntStateOf(-1) }
    // The room for the check is left only in a menu that has one, so that a menu of plain actions starts at the row's edge.
    val checks = choices.any { it.checked }
    Column(Modifier.width(IntrinsicSize.Max).widthIn(MenuMinWidth, MenuMaxWidth).popupSurface(colors).padding(vertical = Spacing.xs).testTag(tag)) {
      choices.forEachIndexed { index, choice ->
        val color = colors.menuText(lit == index)
        MacMenuRow(lit == index, colors, { over -> if (over) lit = index else if (lit == index) lit = -1 }, { onChoose(index) }, Modifier.testTag("$tag-item-$index")) {
          if (checks) Box(Modifier.size(CheckSize)) { if (choice.checked) Check(color, Modifier.size(CheckSize).testTag("$tag-check-$index")) }
          BasicText(choice.label, style = TextStyle(color = color, fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

@Composable
private fun Check(color: Color, modifier: Modifier) {
  Canvas(modifier) {
    val mark = Path().apply {
      moveTo(size.width * 0.08f, size.height * 0.55f)
      lineTo(size.width * 0.38f, size.height * 0.85f)
      lineTo(size.width * 0.92f, size.height * 0.15f)
    }
    drawPath(mark, color, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
  }
}
