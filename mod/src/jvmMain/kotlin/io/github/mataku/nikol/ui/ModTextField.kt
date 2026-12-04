package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.mod.TextFieldKey
import io.github.mataku.nikol.mod.textFieldKey

/** The most characters a field sends back; more would only be cut by the mod or the command it runs. */
private const val MAX_SUBMITTED = 1_000

@Composable
internal fun TextFieldView(node: ModNode.TextField, host: ModTextFieldHost, style: TextStyle, modifier: Modifier) {
  val field = remember { TextFieldState(node.value, TextRange(0, node.value.length)) }
  val focusRequester = remember { FocusRequester() }
  val current by rememberUpdatedState(host)
  var focused by remember { mutableStateOf(false) }
  // Only the first end counts: leaving the composition takes the focus away, which would otherwise submit after Escape.
  var ended by remember { mutableStateOf(false) }
  fun end(submit: Boolean, byUser: Boolean = true) {
    if (ended) return
    ended = true
    if (submit) current.submit(node.id, field.text.toString().take(MAX_SUBMITTED), byUser) else current.cancel(node.id)
    current.focused(false)
  }
  LaunchedEffect(Unit) {
    current.focused(true)
    focusRequester.requestFocus()
  }
  // A field that never had the focus, such as one scrolled out of the list, gets no focus change, and the terminal would stay without the focus.
  DisposableEffect(Unit) { onDispose { end(submit = true, byUser = false) } }
  BasicTextField(
    field,
    lineLimits = TextFieldLineLimits.SingleLine,
    textStyle = style,
    cursorBrush = SolidColor(style.color),
    modifier = modifier
      .fillMaxWidth()
      .testTag("mod-text-field")
      .focusRequester(focusRequester)
      .onFocusChanged {
        if (focused && !it.isFocused) end(submit = true)
        focused = it.isFocused
      }
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val name = when (event.key) {
          Key.Enter, Key.NumPadEnter -> "enter"
          Key.Escape -> "escape"
          else -> return@onPreviewKeyEvent false
        }
        val modified = event.isMetaPressed || event.isAltPressed || event.isCtrlPressed || event.isShiftPressed
        when (textFieldKey(name, modified, composing = field.composition != null)) {
          TextFieldKey.SUBMIT -> end(submit = true)
          TextFieldKey.CANCEL -> end(submit = false)
          TextFieldKey.TO_FIELD -> return@onPreviewKeyEvent false
        }
        true
      },
  )
}
