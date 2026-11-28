package io.github.mataku.nikol.ui.mac

import io.github.mataku.nikol.ui.Spacing
import io.github.mataku.nikol.ui.Corners
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun MacShortcutRecorder(
  label: String,
  recording: Boolean,
  enabled: Boolean,
  onStartRecording: () -> Unit,
  onKey: (KeyEvent) -> Boolean,
  onCancel: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LocalMacColors.current
  val focusRequester = remember { FocusRequester() }
  if (recording) {
    // onFocusChanged reports "not focused" on attach, before the request lands; only a loss after gaining focus cancels.
    var gainedFocus by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Box(
      modifier = modifier
        .widthIn(min = 96.dp)
        .border(2.dp, colors.accent, Corners.controlShape)
        .focusRequester(focusRequester)
        .onFocusChanged {
          if (it.isFocused) {
            gainedFocus = true
          } else if (gainedFocus) {
            onCancel()
          }
        }
        .onPreviewKeyEvent(onKey)
        .semantics(mergeDescendants = true) {}
        .focusable()
        .padding(horizontal = Spacing.s, vertical = Spacing.xs),
      contentAlignment = Alignment.Center,
    ) {
      BasicText(label.ifEmpty { "Type a key" }, style = TextStyle(color = colors.text, fontSize = 13.sp))
    }
  } else {
    Box(
      modifier = modifier
        .widthIn(min = 96.dp)
        .semantics(mergeDescendants = true) {}
        .then(if (enabled) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onStartRecording) else Modifier)
        .padding(horizontal = Spacing.s, vertical = Spacing.xs),
      contentAlignment = Alignment.CenterEnd,
    ) {
      BasicText(label.ifEmpty { "None" }, style = TextStyle(color = colors.mutedText, fontSize = 13.sp))
    }
  }
}
