package io.github.mataku.nikol.lens.runtime.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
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
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.TextFieldKey
import io.github.mataku.nikol.lens.runtime.textFieldKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

/** The most characters a field sends back; more would only be cut by the lens or the command it runs. */
private const val MAX_SUBMITTED = 1_000

@Composable
internal fun TextFieldView(node: LensNode.TextField, host: LensTextFieldHost, style: TextStyle, placeholderColor: Color, modifier: Modifier) {
  val searching = host.change != null
  val field = remember { TextFieldState(node.value, TextRange(if (searching) node.value.length else 0, node.value.length)) }
  val focusRequester = remember { FocusRequester() }
  val current by rememberUpdatedState(host)
  val empty by remember { derivedStateOf { field.text.isEmpty() } }
  var focused by remember { mutableStateOf(false) }
  // Only the first end counts: leaving the composition takes the focus away, which would otherwise submit after Escape.
  var ended by remember { mutableStateOf(false) }
  fun end(submit: Boolean, byUser: Boolean = true) {
    if (searching || ended) return
    ended = true
    if (submit) current.submit(node.id, field.text.toString().take(MAX_SUBMITTED), byUser) else current.cancel(node.id)
    current.focused(node.id, false)
  }
  LaunchedEffect(Unit) {
    current.focused(node.id, true)
    focusRequester.requestFocus()
  }
  if (searching) {
    SearchFieldEffects(node.id, field, current)
  } else {
    // A field that never had the focus, such as one scrolled out of the list, gets no focus change, and the terminal would stay without the focus.
    DisposableEffect(Unit) { onDispose { end(submit = true, byUser = false) } }
  }
  Box(modifier.fillMaxWidth()) {
    if (empty) Placeholder(node.placeholder, style, placeholderColor)
    BasicTextField(
      field,
      inputTransformation = OneShortLine,
      lineLimits = TextFieldLineLimits.SingleLine,
      textStyle = style,
      cursorBrush = SolidColor(style.color),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("lens-text-field")
        .focusRequester(focusRequester)
        .onFocusChanged {
          if (focused && !it.isFocused) end(submit = true)
          if (searching && focused != it.isFocused) current.focused(node.id, it.isFocused)
          focused = it.isFocused
        }
        .onPreviewKeyEvent { event ->
          if (searching) return@onPreviewKeyEvent false
          when (renameKey(event, composing = field.composition != null)) {
            TextFieldKey.SUBMIT -> end(submit = true)
            TextFieldKey.CANCEL -> end(submit = false)
            TextFieldKey.TO_FIELD, null -> return@onPreviewKeyEvent false
          }
          true
        },
    )
  }
}

@Composable
private fun Placeholder(text: String, style: TextStyle, color: Color) {
  if (text.isNotEmpty()) BasicText(text, style = style.copy(color = color), maxLines = 1)
}

/** Reports a popup's search field's text to [host] as the IME commits it, and that the field has gone. */
@Composable
private fun SearchFieldEffects(id: String, field: TextFieldState, host: LensTextFieldHost) {
  val current by rememberUpdatedState(host)
  // The text is sent only once the IME has committed it, since a search on the reading being composed would match what the user does not mean.
  LaunchedEffect(field) {
    snapshotFlow { (field.composition == null) to field.text.toString() }
      .distinctUntilChanged()
      .drop(1)
      .collect { (committed, text) ->
        current.composing(!committed)
        if (committed) current.change?.invoke(id, text.take(MAX_SUBMITTED))
      }
  }
  DisposableEffect(Unit) {
    onDispose {
      current.composing(false)
      current.focused(id, false)
    }
  }
}

/** What Return or Escape does in the sidebar's rename field, or null for another key. */
private fun renameKey(event: KeyEvent, composing: Boolean): TextFieldKey? {
  if (event.type != KeyEventType.KeyDown) return null
  val name = when (event.key) {
    Key.Enter, Key.NumPadEnter -> "enter"
    Key.Escape -> "escape"
    else -> return null
  }
  val modified = event.isMetaPressed || event.isAltPressed || event.isCtrlPressed || event.isShiftPressed
  return textFieldKey(name, modified, composing)
}

// A paste of megabytes would be laid out and copied on every edit after it, though the lens gets only the first MAX_SUBMITTED characters.
// The text is replaced once rather than per line break, since each edit of the buffer is merged with the ones before it.
private val OneShortLine = InputTransformation {
  val text = asCharSequence()
  if (text.length <= MAX_SUBMITTED && text.none { it == '\n' || it == '\r' }) return@InputTransformation
  replace(0, length, text.filterNot { it == '\n' || it == '\r' }.take(MAX_SUBMITTED).toString())
}
