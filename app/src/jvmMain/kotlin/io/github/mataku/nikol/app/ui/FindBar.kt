package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.macTap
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
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.chrome.FindBarModel
import io.github.mataku.nikol.app.input.FindKey
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.input.findKey
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.opaque
import kotlinx.coroutines.flow.filterNotNull

private val FIND_BAR_WIDTH = 320.dp

// Buttons take taps through pointerInput rather than clickable, which is focusable and would take focus away from the field.
@Composable
fun FindBar(model: FindBarModel, theme: Theme, keys: KeyMap, onCommand: (Command) -> Unit, modifier: Modifier = Modifier) {
  val foreground = Color(opaque(theme.foreground))
  val muted = foreground.copy(alpha = 0.6f)
  val type = LocalInterfaceText.current
  val text = type.style(type.type.body, foreground)
  val field = remember { TextFieldState(model.query) }
  val focusRequester = remember { FocusRequester() }
  LaunchedEffect(model.focusRequest) {
    field.edit { selectAll() }
    focusRequester.requestFocus()
  }
  val query by rememberUpdatedState(model.query)
  val runCommand by rememberUpdatedState(onCommand)
  LaunchedEffect(field) {
    // The query waits for the IME to commit, so that half-typed readings are not searched.
    snapshotFlow { field.text.toString().takeIf { field.composition == null } }
      .filterNotNull()
      .collect { text -> if (text != query) runCommand(Command.SetFindQuery(text)) }
  }
  Row(
    modifier
      .testTag("find-bar")
      .width(FIND_BAR_WIDTH)
      .shadow(12.dp, Corners.surfaceShape, clip = false)
      .background(Color(opaque(theme.chrome)), Corners.surfaceShape)
      .border(0.5.dp, theme.outline?.let { Color(opaque(it)) } ?: foreground.copy(alpha = 0.18f), Corners.surfaceShape)
      .padding(start = Spacing.m, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
  ) {
    Box(Modifier.weight(1f).padding(vertical = Spacing.xs)) {
      if (field.text.isEmpty()) BasicText("Find", style = text.copy(color = muted))
      BasicTextField(
        field,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = text,
        cursorBrush = SolidColor(foreground),
        modifier = Modifier
          .testTag("find-field")
          .focusRequester(focusRequester)
          .onPreviewKeyEvent { event ->
            val chord = event.chord() ?: return@onPreviewKeyEvent false
            when (val routed = findKey(keys, chord, composing = field.composition != null)) {
              is FindKey.Run -> {
                routed.commands.forEach(onCommand)
                true
              }

              FindKey.ToField -> false
            }
          },
      )
    }
    BasicText(model.label, style = type.style(type.type.small, muted), maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.testTag("find-count"))
    FindButton("↑", "find-older", muted) { onCommand(Command.FindNext) }
    FindButton("↓", "find-newer", muted) { onCommand(Command.FindPrevious) }
    FindButton("×", "find-close", muted) { onCommand(Command.CloseFind) }
  }
}

@Composable
private fun FindButton(label: String, tag: String, color: Color, onTap: () -> Unit) {
  val type = LocalInterfaceText.current
  BasicText(
    label,
    style = type.style(type.type.body, color),
    modifier = Modifier
      .testTag(tag)
      .macTap(onTap)
      .padding(horizontal = Spacing.s, vertical = Spacing.xs),
  )
}
