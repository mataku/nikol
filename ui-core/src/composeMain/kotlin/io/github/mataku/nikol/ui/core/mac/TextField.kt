package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.ui.core.Spacing
import kotlinx.coroutines.flow.drop

/** A one-line text field in the settings' style that reports each change; a line break typed or pasted is left out. Without [outlined] it is only its text, for a row of a group that is the field's own ground. */
@Composable
fun MacTextField(value: String, onValueChange: (String) -> Unit, tag: String, modifier: Modifier = Modifier, placeholder: String = "", outlined: Boolean = true) {
  val colors = LocalMacColors.current
  val text = TextStyle(color = colors.text, fontSize = 13.sp)
  val field = remember { TextFieldState(value) }
  val empty by remember { derivedStateOf { field.text.isEmpty() } }
  val change by rememberUpdatedState(onValueChange)
  LaunchedEffect(value) {
    // Replaced only when it differs, since replacing the text moves the cursor to its end.
    if (field.text.toString() != value) field.setTextAndPlaceCursorAtEnd(value)
  }
  LaunchedEffect(field) {
    snapshotFlow { field.text.toString() }.drop(1).collect { change(it) }
  }
  var focused by remember { mutableStateOf(false) }
  Box(modifier.focusRing(focused, colors, if (outlined) 0.dp else Spacing.s, if (outlined) 0.dp else Spacing.xs).then(if (outlined) Modifier.border(0.5.dp, colors.outline, ControlShape).padding(horizontal = Spacing.s, vertical = Spacing.xs) else Modifier)) {
    if (empty) BasicText(placeholder, style = text.copy(color = colors.mutedText))
    BasicTextField(
      field,
      inputTransformation = WithoutLineBreaks,
      lineLimits = TextFieldLineLimits.SingleLine,
      textStyle = text,
      cursorBrush = SolidColor(colors.text),
      modifier = Modifier.fillMaxWidth().testTag(tag).onFocusChanged { focused = it.isFocused }.formField(LocalFormAnswers.current, field, severalLines = false),
    )
  }
}

/** A text field of several lines in the settings' style that reports each change, for text such as a prompt; [outlined] as for [MacTextField]. */
@Composable
fun MacTextArea(value: String, onValueChange: (String) -> Unit, tag: String, modifier: Modifier = Modifier, placeholder: String = "", minLines: Int = 4, maxLines: Int = 12, outlined: Boolean = true) {
  val colors = LocalMacColors.current
  val text = TextStyle(color = colors.text, fontSize = 13.sp)
  val field = remember { TextFieldState(value) }
  val empty by remember { derivedStateOf { field.text.isEmpty() } }
  val change by rememberUpdatedState(onValueChange)
  LaunchedEffect(value) {
    if (field.text.toString() != value) field.setTextAndPlaceCursorAtEnd(value)
  }
  LaunchedEffect(field) {
    snapshotFlow { field.text.toString() }.drop(1).collect { change(it) }
  }
  var focused by remember { mutableStateOf(false) }
  Box(modifier.focusRing(focused, colors, if (outlined) 0.dp else Spacing.s).then(if (outlined) Modifier.border(0.5.dp, colors.outline, ControlShape).padding(horizontal = Spacing.s, vertical = Spacing.xs) else Modifier)) {
    if (empty) BasicText(placeholder, style = text.copy(color = colors.mutedText))
    BasicTextField(
      field,
      lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = minLines, maxHeightInLines = maxLines),
      textStyle = text,
      cursorBrush = SolidColor(colors.text),
      modifier = Modifier.fillMaxWidth().testTag(tag).onFocusChanged { focused = it.isFocused }.formField(LocalFormAnswers.current, field, severalLines = true),
    )
  }
}

private val WithoutLineBreaks = InputTransformation {
  val text = asCharSequence()
  for (i in text.indices.reversed()) if (text[i] == '\n') replace(i, i + 1, "")
}
