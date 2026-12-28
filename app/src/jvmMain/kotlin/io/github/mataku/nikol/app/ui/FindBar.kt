package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.mac.FindBarFrame
import io.github.mataku.nikol.ui.core.mac.FindBarLook
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import io.github.mataku.nikol.app.chrome.FindBarModel
import io.github.mataku.nikol.app.input.FindKey
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.input.findKey
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.opaque
import kotlinx.coroutines.flow.filterNotNull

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
  val look = remember(theme, type) {
    FindBarLook(
      fill = Color(opaque(theme.chrome)),
      outline = theme.outline?.let { Color(opaque(it)) } ?: foreground.copy(alpha = 0.18f),
      text = text,
      small = type.style(type.type.small, muted),
      muted = muted,
    )
  }
  val keysOfField = Modifier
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
    }
  FindBarFrame(field, model.label, look, onUp = { onCommand(Command.FindNext) }, onDown = { onCommand(Command.FindPrevious) }, onClose = { onCommand(Command.CloseFind) }, keysOfField, modifier)
}
