package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.ui.core.Spacing

private val SegmentedHeight = 24.dp
private val SegmentInset = 2.dp
// Not Corners.control: a segment sits SegmentInset inside the control, so its corner is the control's 6dp less that inset, to stay concentric.
@Suppress("SpacingLiteral")
private val SegmentShape = RoundedCornerShape(4.dp)

@Composable
fun MacSegmentedControl(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, style: TextStyle, modifier: Modifier = Modifier) {
  val colors = LocalMacColors.current
  Row(
    modifier.height(SegmentedHeight).background(colors.trackFill(), ControlShape).padding(SegmentInset),
    horizontalArrangement = Arrangement.spacedBy(SegmentInset),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    labels.forEachIndexed { index, label ->
      val raised = index == selected
      Box(
        Modifier
          .weight(1f, fill = false)
          .fillMaxHeight()
          .then(if (raised) Modifier.buttonSurface(colors, colors.buttonFill(pressed = false), SegmentShape) else Modifier)
          .focusProperties { canFocus = false }
          .macClickable { if (!raised) onSelect(index) }
          .padding(horizontal = Spacing.s)
          .testTag("segment-$index"),
        contentAlignment = Alignment.Center,
      ) {
        BasicText(label, style = style.copy(color = if (raised) colors.text else colors.mutedText), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}
