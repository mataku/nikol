package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.Spacing

private val FIND_BAR_WIDTH = 320.dp

/** The colors and type of a find bar: [text] for the query, [small] for the count, [muted] for the count, the placeholder and the buttons. */
data class FindBarLook(val fill: Color, val outline: Color, val text: TextStyle, val small: TextStyle, val muted: Color)

/**
 * What a find bar looks like, over the terminal and over a text field alike: the query's [field], [label] with the count, and buttons that go up and down
 * the matches and close the bar. What is searched, and what the keys in the field do, is its caller's, through [fieldModifier]. Test tags start with [tag].
 */
// Buttons take taps through pointerInput rather than clickable, which is focusable and would take focus away from the field.
@Composable
fun FindBarFrame(
  field: TextFieldState,
  label: String,
  look: FindBarLook,
  onUp: () -> Unit,
  onDown: () -> Unit,
  onClose: () -> Unit,
  fieldModifier: Modifier,
  modifier: Modifier = Modifier,
  tag: String = "find",
) {
  Row(
    modifier
      .testTag("$tag-bar")
      .width(FIND_BAR_WIDTH)
      .shadow(12.dp, Corners.surfaceShape, clip = false)
      .background(look.fill, Corners.surfaceShape)
      .border(0.5.dp, look.outline, Corners.surfaceShape)
      .padding(start = Spacing.m, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
  ) {
    Box(Modifier.weight(1f).padding(vertical = Spacing.xs)) {
      if (field.text.isEmpty()) BasicText("Find", style = look.text.copy(color = look.muted))
      BasicTextField(
        field,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = look.text,
        cursorBrush = SolidColor(look.text.color),
        modifier = Modifier.testTag("$tag-field").then(fieldModifier),
      )
    }
    BasicText(label, style = look.small.copy(color = look.muted), maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.testTag("$tag-count"))
    FindButton("↑", "$tag-up", look, onUp)
    FindButton("↓", "$tag-down", look, onDown)
    FindButton("×", "$tag-close", look, onClose)
  }
}

@Composable
private fun FindButton(label: String, tag: String, look: FindBarLook, onTap: () -> Unit) {
  BasicText(label, style = look.text.copy(color = look.muted), modifier = Modifier.testTag(tag).macTap(onTap).padding(horizontal = Spacing.s, vertical = Spacing.xs))
}
