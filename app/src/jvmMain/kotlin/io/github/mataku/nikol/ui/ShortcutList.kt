package io.github.mataku.nikol.ui

import io.github.mataku.nikol.input.shortcutListCommands
import io.github.mataku.nikol.ui.mac.blocksTaps
import io.github.mataku.nikol.ui.mac.macTap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.input.KeyMap
import io.github.mataku.nikol.input.shortcut
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ShortcutList(keys: KeyMap, theme: Theme, onCommand: (Command) -> Unit) {
  val foreground = Color(opaque(theme.foreground))
  val text = TextStyle(color = foreground, fontSize = 13.sp)
  val focusRequester = remember { FocusRequester() }
  LaunchedEffect(Unit) { focusRequester.requestFocus() }
  Box(
    Modifier
      .fillMaxSize()
      .background(Color.Black.copy(alpha = 0.4f))
      .macTap { onCommand(Command.HideShortcuts) }
      .focusRequester(focusRequester)
      .focusable()
      .onKeyEvent { event ->
        when {
          event.type == KeyEventType.KeyDown && event.key == Key.Escape -> onCommand(Command.HideShortcuts)
          else -> event.awtEventOrNull?.let { shortcut(it, keys) }?.let { shortcutListCommands(it).forEach(onCommand) } ?: return@onKeyEvent false
        }
        true
      },
    contentAlignment = Alignment.Center,
  ) {
    Column(
      Modifier
        .background(Color(opaque(theme.background)))
        .border(1.dp, foreground.copy(alpha = 0.3f))
        .blocksTaps()
        .padding(Spacing.grid(5)),
    ) {
      BasicText("Keyboard Shortcuts", style = text.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(bottom = Spacing.m))
      for (listed in keys.rows.filter { it.keys.isNotEmpty() }) {
        Row(Modifier.padding(vertical = Spacing.xs)) {
          BasicText(listed.label, style = text, modifier = Modifier.width(112.dp))
          BasicText(listed.description, style = text.copy(color = foreground.copy(alpha = 0.8f)))
        }
      }
    }
  }
}
